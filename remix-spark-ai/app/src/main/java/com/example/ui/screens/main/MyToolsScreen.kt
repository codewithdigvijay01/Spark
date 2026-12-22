package com.example.ui.screens.main

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.local.ProjectChatLinkEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.local.ProjectMemoryEntity
import com.example.data.memory.SparkMemory
import com.example.data.projects.ProjectChatSummary
import com.example.data.projects.ProjectFileUploadResult
import com.example.data.projects.ProjectsWorkspaceEngine
import com.example.data.security.SparkSecurityLockManager
import com.example.ui.screens.customize.SparkSecurityUnlockDialog
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import androidx.compose.runtime.saveable.rememberSaveable
import com.example.ui.theme.LocalSparkTokens

// Adaptive Pure Light (#FFFFFF) & OLED Dark (#000000) Design Tokens
private val IosPureWhite: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF000000) else Color(0xFFFFFFFF)
private val IosSecondarySurface: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF141417) else Color(0xFFF5F5F7)
private val IosElevatedSurface: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF1B1B20) else Color(0xFFF8F9FB)
private val IosPrimaryText: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFFF4F4F6) else Color(0xFF111111)
private val IosSecondaryText: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFFA1A1AA) else Color(0xFF6E6E73)
private val IosMutedText: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF71717A) else Color(0xFF8E8E93)
private val IosSubtleBorder: Color
    @Composable get() = if (LocalSparkTokens.current.isDark) Color(0xFF26262C) else Color(0xFFE5E5EA)
private val IosDestructiveRed = Color(0xFFFF3B30)
private val IosBadgeGreen = Color(0xFF34C759)

private enum class MyToolsNavDestination {
    MY_TOOLS_ROOT,
    PROJECTS_MAIN,
    PROJECT_HOME
}

private enum class ProjectWorkspaceTab(val label: String) {
    OVERVIEW("Overview"),
    CHATS("Chats"),
    FILES("Files"),
    INSTRUCTIONS("Instructions"),
    ACTIVITY("Activity")
}

private enum class ProjectsFilterMode {
    YOURS,
    ARCHIVED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyToolsScreen(
    onBack: () -> Unit,
    initialProjectId: String? = null,
    initialSubModal: String? = null, // "instructions" | "files" | null
    onStartNewProjectChat: (ProjectEntity) -> Unit = {},
    onOpenExistingProjectChat: (ProjectEntity, String) -> Unit = { _, _ -> },
    onExitToMainChat: () -> Unit = onBack,
    isEmbeddedTab: Boolean = false,
    onOpenSidebar: () -> Unit = {},
    onScrollDirectionChanged: (Boolean) -> Unit = {},
    bottomNavClearanceDp: androidx.compose.ui.unit.Dp = 0.dp
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val lockedChatIds by SparkSecurityLockManager.lockedChatIds.collectAsState()
    var pendingSecurityTitle by remember { mutableStateOf("") }
    var pendingSecuritySubtitle by remember { mutableStateOf("") }
    var pendingSecurityAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(context) {
        SparkSecurityLockManager.ensureLoaded(context)
    }

    val activeProjects by ProjectsWorkspaceEngine.observeActiveProjects(context).collectAsState(initial = emptyList())
    val archivedProjects by ProjectsWorkspaceEngine.observeArchivedProjects(context).collectAsState(initial = emptyList())
    val allProjectsState = ProjectsWorkspaceEngine.observeAllProjects(context).collectAsState(initial = null)
    val allProjects = allProjectsState.value ?: emptyList()
    val hasLoadedProjects = allProjectsState.value != null
    val allProjectChatLinks by ProjectsWorkspaceEngine.observeProjectChatLinks(context).collectAsState(initial = emptyList())

    var currentDestinationName by rememberSaveable(initialProjectId) {
        mutableStateOf(
            if (!initialProjectId.isNullOrBlank()) MyToolsNavDestination.PROJECT_HOME.name
            else MyToolsNavDestination.PROJECTS_MAIN.name
        )
    }
    val currentDestination = runCatching { MyToolsNavDestination.valueOf(currentDestinationName) }
        .getOrDefault(MyToolsNavDestination.PROJECTS_MAIN)
    fun navigateTo(dest: MyToolsNavDestination) {
        currentDestinationName = dest.name
    }

    var selectedProjectId by rememberSaveable(initialProjectId) { mutableStateOf(initialProjectId) }

    val selectedProject: ProjectEntity? = remember(allProjects, selectedProjectId) {
        allProjects.firstOrNull { it.id == selectedProjectId }
    }

    var myToolsSearchQuery by remember { mutableStateOf("") }
    var projectsSearchQuery by remember { mutableStateOf("") }
    var projectsFilterMode by remember { mutableStateOf(ProjectsFilterMode.YOURS) }
    var showFilterMenu by remember { mutableStateOf(false) }

    // Modals & Bottom Sheets
    var showCreateProjectModal by remember { mutableStateOf(false) }
    var projectToRename by remember { mutableStateOf<ProjectEntity?>(null) }
    var projectToEditDescription by remember { mutableStateOf<ProjectEntity?>(null) }
    var projectToDeleteConfirm by remember { mutableStateOf<ProjectEntity?>(null) }

    // Project Home sub-modals
    var showInstructionsEditorModal by remember(initialSubModal) {
        mutableStateOf(initialSubModal == "instructions")
    }
    var showContextFilesModal by remember(initialSubModal) {
        mutableStateOf(initialSubModal == "files")
    }
    var previewingProjectFile by remember { mutableStateOf<ProjectFileEntity?>(null) }
    var showAccountMemoryModal by remember { mutableStateOf(false) }
    var showAccountMemoryInfoDialog by remember { mutableStateOf(false) }
    var showAddOrEditProjectMemoryModal by remember { mutableStateOf(false) }
    var editingProjectMemoryItem by remember { mutableStateOf<ProjectMemoryEntity?>(null) }
    var showClearProjectMemoryConfirm by remember { mutableStateOf(false) }
    var isUploadingFile by remember { mutableStateOf(false) }

    // Document Picker for Project Context Files
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val projId = selectedProjectId ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            isUploadingFile = true
            var uploadedCount = 0
            var firstError: String? = null
            for (uri in uris) {
                when (val res = ProjectsWorkspaceEngine.uploadAndExtractProjectFile(context, projId, uri)) {
                    is ProjectFileUploadResult.Success -> uploadedCount++
                    is ProjectFileUploadResult.Error -> if (firstError == null) firstError = res.message
                }
            }
            isUploadingFile = false
            if (uploadedCount > 0) {
                Toast.makeText(
                    context,
                    if (uploadedCount == 1) "File added to Project Context" else "$uploadedCount files added to Project Context",
                    Toast.LENGTH_SHORT
                ).show()
            }
            if (firstError != null) {
                Toast.makeText(context, firstError, Toast.LENGTH_LONG).show()
            }
        }
    }

    val hasActiveSubModal = pendingSecurityAction != null ||
        showClearProjectMemoryConfirm ||
        showAddOrEditProjectMemoryModal ||
        showAccountMemoryModal ||
        showAccountMemoryInfoDialog ||
        previewingProjectFile != null ||
        showContextFilesModal ||
        showInstructionsEditorModal ||
        projectToDeleteConfirm != null ||
        projectToEditDescription != null ||
        projectToRename != null ||
        showCreateProjectModal ||
        currentDestination != MyToolsNavDestination.PROJECTS_MAIN

    // Predictable, trap-free system back navigation: dismiss active modals first, then pop stack cleanly.
    BackHandler(enabled = !isEmbeddedTab || hasActiveSubModal) {
        when {
            pendingSecurityAction != null -> pendingSecurityAction = null
            showClearProjectMemoryConfirm -> showClearProjectMemoryConfirm = false
            showAddOrEditProjectMemoryModal -> {
                showAddOrEditProjectMemoryModal = false
                editingProjectMemoryItem = null
            }
            showAccountMemoryModal -> showAccountMemoryModal = false
            showAccountMemoryInfoDialog -> showAccountMemoryInfoDialog = false
            previewingProjectFile != null -> previewingProjectFile = null
            showContextFilesModal -> showContextFilesModal = false
            showInstructionsEditorModal -> showInstructionsEditorModal = false
            projectToDeleteConfirm != null -> projectToDeleteConfirm = null
            projectToEditDescription != null -> projectToEditDescription = null
            projectToRename != null -> projectToRename = null
            showCreateProjectModal -> showCreateProjectModal = false
            currentDestination == MyToolsNavDestination.PROJECT_HOME -> {
                navigateTo(MyToolsNavDestination.PROJECTS_MAIN)
            }
            currentDestination == MyToolsNavDestination.PROJECTS_MAIN -> {
                onExitToMainChat()
            }
            else -> {
                onExitToMainChat()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IosPureWhite)
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        AnimatedContent(
            targetState = currentDestination,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "my_tools_projects_nav"
        ) { destination ->
            when (destination) {
                MyToolsNavDestination.MY_TOOLS_ROOT -> {
                    MyToolsRootView(
                        searchQuery = myToolsSearchQuery,
                        onSearchQueryChange = { myToolsSearchQuery = it },
                        activeProjects = activeProjects,
                        allChatLinks = allProjectChatLinks,
                        onBack = onExitToMainChat,
                        onOpenProjectsMain = {
                            navigateTo(MyToolsNavDestination.PROJECTS_MAIN)
                        },
                        onOpenProjectHome = { proj ->
                            selectedProjectId = proj.id
                            navigateTo(MyToolsNavDestination.PROJECT_HOME)
                        },
                        onCreateProjectClick = {
                            showCreateProjectModal = true
                        },
                        onRenameProject = { projectToRename = it },
                        onEditDescription = { projectToEditDescription = it },
                        onManageProject = { proj ->
                            selectedProjectId = proj.id
                            navigateTo(MyToolsNavDestination.PROJECT_HOME)
                        },
                        onToggleArchive = { proj ->
                            scope.launch {
                                ProjectsWorkspaceEngine.setProjectArchived(context, proj.id, !proj.isArchived)
                            }
                        },
                        onDeleteProject = { projectToDeleteConfirm = it }
                    )
                }

                MyToolsNavDestination.PROJECTS_MAIN -> {
                    ProjectsMainView(
                        searchQuery = projectsSearchQuery,
                        onSearchQueryChange = { projectsSearchQuery = it },
                        filterMode = projectsFilterMode,
                        onFilterModeChange = {
                            projectsFilterMode = it
                            showFilterMenu = false
                        },
                        showFilterMenu = showFilterMenu,
                        onToggleFilterMenu = { showFilterMenu = !showFilterMenu },
                        onDismissFilterMenu = { showFilterMenu = false },
                        activeProjects = activeProjects,
                        archivedProjects = archivedProjects,
                        allChatLinks = allProjectChatLinks,
                        onBack = onExitToMainChat,
                        onOpenProjectHome = { proj ->
                            selectedProjectId = proj.id
                            navigateTo(MyToolsNavDestination.PROJECT_HOME)
                        },
                        onCreateProjectClick = {
                            showCreateProjectModal = true
                        },
                        onRenameProject = { projectToRename = it },
                        onEditDescription = { projectToEditDescription = it },
                        onManageProject = { proj ->
                            selectedProjectId = proj.id
                            navigateTo(MyToolsNavDestination.PROJECT_HOME)
                        },
                        onToggleArchive = { proj ->
                            scope.launch {
                                val nextArchived = !proj.isArchived
                                ProjectsWorkspaceEngine.setProjectArchived(context, proj.id, nextArchived)
                                Toast.makeText(
                                    context,
                                    if (nextArchived) "Project archived" else "Project restored",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onDeleteProject = { projectToDeleteConfirm = it },
                        isEmbeddedTab = isEmbeddedTab,
                        onOpenSidebar = onOpenSidebar,
                        onScrollDirectionChanged = onScrollDirectionChanged,
                        bottomNavClearanceDp = bottomNavClearanceDp
                    )
                }

                MyToolsNavDestination.PROJECT_HOME -> {
                    val proj = selectedProject
                    if (proj == null) {
                        if (!hasLoadedProjects) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(IosPureWhite),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = IosPrimaryText, strokeWidth = 2.dp)
                            }
                        } else {
                            LaunchedEffect(selectedProjectId, hasLoadedProjects) {
                                navigateTo(MyToolsNavDestination.PROJECTS_MAIN)
                            }
                        }
                    } else {
                        ProjectHomeView(
                            project = proj,
                            allSwitchableProjects = activeProjects,
                            isUploadingFile = isUploadingFile,
                            lockedChatIds = lockedChatIds,
                            onBackToProjects = {
                                navigateTo(MyToolsNavDestination.PROJECTS_MAIN)
                            },
                            onExitToMainChat = onExitToMainChat,
                            onSwitchProject = { targetProject ->
                                selectedProjectId = targetProject.id
                            },
                            onProjectTitleClick = {
                                navigateTo(MyToolsNavDestination.PROJECTS_MAIN)
                            },
                            onAddFilesClick = {
                                filePickerLauncher.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "text/*",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "application/json",
                                        "image/*"
                                    )
                                )
                            },
                            onOpenContextFilesSheet = {
                                showContextFilesModal = true
                            },
                            onPreviewFile = { file ->
                                previewingProjectFile = file
                            },
                            onDeleteFile = { file ->
                                scope.launch {
                                    ProjectsWorkspaceEngine.deleteProjectFile(context, proj.id, file.id)
                                }
                            },
                            onOpenCustomInstructionsEditor = {
                                showInstructionsEditorModal = true
                            },
                            onToggleUseAccountMemory = { enabled ->
                                scope.launch {
                                    ProjectsWorkspaceEngine.updateProjectUseAccountMemory(context, proj.id, enabled)
                                }
                            },
                            onShowAccountMemoryInfo = {
                                showAccountMemoryInfoDialog = true
                            },
                            onViewAccountMemory = {
                                showAccountMemoryModal = true
                            },
                            onAddProjectMemoryClick = {
                                editingProjectMemoryItem = null
                                showAddOrEditProjectMemoryModal = true
                            },
                            onEditProjectMemoryClick = { mem ->
                                editingProjectMemoryItem = mem
                                showAddOrEditProjectMemoryModal = true
                            },
                            onDeleteProjectMemoryClick = { mem ->
                                scope.launch {
                                    ProjectsWorkspaceEngine.deleteProjectMemoryItem(context, proj.id, mem.id)
                                }
                            },
                            onClearProjectMemoryClick = {
                                showClearProjectMemoryConfirm = true
                            },
                            onStartNewChat = {
                                onStartNewProjectChat(proj)
                            },
                            onOpenProjectChat = { chatId ->
                                if (SparkSecurityLockManager.requiresUnlockToOpen(context, chatId)) {
                                    pendingSecurityTitle = "Unlock project chat"
                                    pendingSecuritySubtitle = "Verify with fingerprint, screen lock, or Spark password to open this chat."
                                    pendingSecurityAction = {
                                        SparkSecurityLockManager.markChatTemporarilyUnlocked(chatId)
                                        onOpenExistingProjectChat(proj, chatId)
                                    }
                                } else {
                                    onOpenExistingProjectChat(proj, chatId)
                                }
                            },
                            onToggleLockProjectChat = { chatId ->
                                if (lockedChatIds.contains(chatId)) {
                                    pendingSecurityTitle = "Unlock chat"
                                    pendingSecuritySubtitle = "Verify your identity to remove chat lock."
                                    pendingSecurityAction = {
                                        SparkSecurityLockManager.setChatLocked(context, chatId, false)
                                        Toast.makeText(context, "Chat unlocked", Toast.LENGTH_SHORT).show()
                                    }
                                } else if (!SparkSecurityLockManager.canUseBiometricOrDeviceLock(context) &&
                                    !SparkSecurityLockManager.hasSparkPassword.value
                                ) {
                                    pendingSecurityTitle = "Set Spark lock password"
                                    pendingSecuritySubtitle = "Create a Spark lock password to lock this project chat."
                                    pendingSecurityAction = {
                                        SparkSecurityLockManager.setChatLocked(context, chatId, true)
                                        Toast.makeText(context, "Chat locked", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    SparkSecurityLockManager.setChatLocked(context, chatId, true)
                                    Toast.makeText(context, "Chat locked", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onArchiveProjectChat = { chatId ->
                                scope.launch {
                                    ProjectsWorkspaceEngine.archiveProjectChat(context, proj.id, chatId)
                                }
                            },
                            onDeleteProjectChat = { chatId ->
                                scope.launch {
                                    ProjectsWorkspaceEngine.deleteProjectChat(context, proj.id, chatId)
                                }
                            },
                            onRenameProject = { projectToRename = proj },
                            onEditDescription = { projectToEditDescription = proj },
                            onExportProject = {
                                scope.launch {
                                    val markdown = ProjectsWorkspaceEngine.exportProjectWorkspaceMarkdown(context, proj.id)
                                    if (markdown.isNotBlank()) {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/markdown"
                                            putExtra(Intent.EXTRA_SUBJECT, "${proj.name} — Spark AI Project")
                                            putExtra(Intent.EXTRA_TEXT, markdown)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Export Project Workspace"))
                                    }
                                }
                            },
                            onDeleteProject = { projectToDeleteConfirm = proj }
                        )
                    }
                }
            }
        }

        // 1. CREATE A PROJECT MODAL
        if (showCreateProjectModal) {
            CreateProjectModalSheet(
                onDismiss = { showCreateProjectModal = false },
                onProjectCreated = { createdProject ->
                    showCreateProjectModal = false
                    selectedProjectId = createdProject.id
                    navigateTo(MyToolsNavDestination.PROJECT_HOME)
                }
            )
        }

        // 2. RENAME PROJECT DIALOG
        projectToRename?.let { target ->
            RenameProjectDialog(
                project = target,
                onDismiss = { projectToRename = null },
                onConfirm = { newName ->
                    scope.launch {
                        ProjectsWorkspaceEngine.renameProject(context, target.id, newName)
                        projectToRename = null
                    }
                }
            )
        }

        // 3. EDIT DESCRIPTION DIALOG
        projectToEditDescription?.let { target ->
            EditProjectDescriptionDialog(
                project = target,
                onDismiss = { projectToEditDescription = null },
                onConfirm = { newDesc ->
                    scope.launch {
                        ProjectsWorkspaceEngine.updateProjectDescription(context, target.id, newDesc)
                        projectToEditDescription = null
                    }
                }
            )
        }

        // 4. DELETE PROJECT CONFIRMATION DIALOG
        projectToDeleteConfirm?.let { target ->
            DeleteProjectConfirmDialog(
                project = target,
                onDismiss = { projectToDeleteConfirm = null },
                onConfirmDelete = {
                    scope.launch {
                        val deletingId = target.id
                        ProjectsWorkspaceEngine.deleteProjectCompletely(context, deletingId)
                        projectToDeleteConfirm = null
                        if (selectedProjectId == deletingId) {
                            selectedProjectId = null
                            navigateTo(MyToolsNavDestination.PROJECTS_MAIN)
                        }
                        Toast.makeText(context, "Project deleted", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        // 5. CUSTOM INSTRUCTIONS EDITOR MODAL
        if (showInstructionsEditorModal && selectedProject != null) {
            CustomInstructionsEditorModal(
                project = selectedProject,
                onDismiss = { showInstructionsEditorModal = false },
                onSave = { updatedInstructions ->
                    scope.launch {
                        ProjectsWorkspaceEngine.updateProjectInstructions(
                            context = context,
                            projectId = selectedProject.id,
                            instructions = updatedInstructions
                        )
                        showInstructionsEditorModal = false
                        Toast.makeText(context, "Custom instructions saved", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        // 6. CONTEXT FILES MANAGER MODAL
        if (showContextFilesModal && selectedProject != null) {
            ContextFilesManagerModal(
                project = selectedProject,
                isUploading = isUploadingFile,
                onDismiss = { showContextFilesModal = false },
                onAddFiles = {
                    filePickerLauncher.launch(
                        arrayOf(
                            "application/pdf",
                            "text/*",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                            "application/json",
                            "image/*"
                        )
                    )
                },
                onPreviewFile = { previewingProjectFile = it },
                onDeleteFile = { file ->
                    scope.launch {
                        ProjectsWorkspaceEngine.deleteProjectFile(context, selectedProject.id, file.id)
                    }
                }
            )
        }

        // 7. FILE CONTENT PREVIEW DIALOG
        previewingProjectFile?.let { file ->
            ProjectFilePreviewModal(
                file = file,
                onDismiss = { previewingProjectFile = null },
                onDeleteFile = {
                    val projId = file.projectId
                    scope.launch {
                        ProjectsWorkspaceEngine.deleteProjectFile(context, projId, file.id)
                        previewingProjectFile = null
                    }
                }
            )
        }

        // 8. ACCOUNT MEMORY INFO DIALOG
        if (showAccountMemoryInfoDialog) {
            AlertDialog(
                onDismissRequest = { showAccountMemoryInfoDialog = false },
                containerColor = IosPureWhite,
                titleContentColor = IosPrimaryText,
                textContentColor = IosSecondaryText,
                shape = RoundedCornerShape(20.dp),
                title = {
                    Text(
                        text = "Use Account Memory",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Text(
                        text = "When enabled, Spark may use relevant information from your account memory to assist with this project.",
                        fontSize = 15.sp,
                        lineHeight = 22.sp
                    )
                },
                confirmButton = {
                    TextButton(onClick = { showAccountMemoryInfoDialog = false }) {
                        Text("Got it", color = IosPrimaryText, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }

        // 9. VIEW ACCOUNT MEMORY MODAL
        if (showAccountMemoryModal) {
            AccountMemoryViewerModal(
                onDismiss = { showAccountMemoryModal = false }
            )
        }

        // 10. ADD / EDIT PROJECT MEMORY MODAL
        if (showAddOrEditProjectMemoryModal && selectedProject != null) {
            ProjectMemoryEditorModal(
                initialMemory = editingProjectMemoryItem,
                onDismiss = {
                    showAddOrEditProjectMemoryModal = false
                    editingProjectMemoryItem = null
                },
                onSave = { title, content, category ->
                    scope.launch {
                        val existing = editingProjectMemoryItem
                        if (existing != null) {
                            ProjectsWorkspaceEngine.updateProjectMemoryItem(
                                context = context,
                                projectId = selectedProject.id,
                                memoryId = existing.id,
                                newTitle = title,
                                newContent = content,
                                newCategory = category
                            )
                        } else {
                            ProjectsWorkspaceEngine.addProjectMemory(
                                context = context,
                                projectId = selectedProject.id,
                                title = title,
                                content = content,
                                category = category,
                                isAutoExtracted = false
                            )
                        }
                        showAddOrEditProjectMemoryModal = false
                        editingProjectMemoryItem = null
                    }
                }
            )
        }

        // 11. CLEAR PROJECT MEMORY CONFIRMATION DIALOG
        if (showClearProjectMemoryConfirm && selectedProject != null) {
            AlertDialog(
                onDismissRequest = { showClearProjectMemoryConfirm = false },
                containerColor = IosPureWhite,
                titleContentColor = IosPrimaryText,
                textContentColor = IosSecondaryText,
                shape = RoundedCornerShape(20.dp),
                title = {
                    Text(
                        text = "Clear Project Memory?",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                },
                text = {
                    Text(
                        text = "This will permanently remove all saved memory items for \"${selectedProject.name}\". Your global Account Memory will not be affected.",
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                },
                dismissButton = {
                    TextButton(onClick = { showClearProjectMemoryConfirm = false }) {
                        Text("Cancel", color = IosSecondaryText)
                    }
                },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                scope.launch {
                                    ProjectsWorkspaceEngine.clearAllProjectMemory(context, selectedProject.id)
                                    showClearProjectMemoryConfirm = false
                                    Toast.makeText(context, "Project memory cleared", Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Text("Clear Memory", color = IosDestructiveRed, fontWeight = FontWeight.SemiBold)
                        }
                    }
                )
            }

        val activeSecurityAction = pendingSecurityAction
        if (activeSecurityAction != null) {
            SparkSecurityUnlockDialog(
                title = pendingSecurityTitle,
                subtitle = pendingSecuritySubtitle,
                onAuthenticated = {
                    val action = pendingSecurityAction
                    pendingSecurityAction = null
                    action?.invoke()
                },
                onDismiss = { pendingSecurityAction = null }
            )
        }
    }
}

// ============================================================================
// 1. MY TOOLS — NEW MINIMAL iOS 18 LIGHT SCREEN
// ============================================================================

@Composable
private fun MyToolsRootView(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    activeProjects: List<ProjectEntity>,
    allChatLinks: List<ProjectChatLinkEntity>,
    onBack: () -> Unit,
    onOpenProjectsMain: () -> Unit,
    onOpenProjectHome: (ProjectEntity) -> Unit,
    onCreateProjectClick: () -> Unit,
    onRenameProject: (ProjectEntity) -> Unit,
    onEditDescription: (ProjectEntity) -> Unit,
    onManageProject: (ProjectEntity) -> Unit,
    onToggleArchive: (ProjectEntity) -> Unit,
    onDeleteProject: (ProjectEntity) -> Unit
) {
    val filteredProjects = remember(activeProjects, allChatLinks, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty() || "projects".contains(q) || "workspaces".contains(q)) {
            activeProjects
        } else {
            val matchingProjectIdsFromChats = allChatLinks
                .filter { it.title.lowercase(Locale.ROOT).contains(q) }
                .map { it.projectId }
                .toSet()
            activeProjects.filter { proj ->
                proj.name.lowercase(Locale.ROOT).contains(q) ||
                    proj.description.lowercase(Locale.ROOT).contains(q) ||
                    proj.id in matchingProjectIdsFromChats
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IosPureWhite)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top bar with subtle Back button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(IosSecondarySurface)
                            .testTag("my_tools_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = IosPrimaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Large bold black heading: My Tools
            item {
                Text(
                    text = "My Tools",
                    color = IosPrimaryText,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.6).sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            // Search field: "Search your tools..."
            item {
                IosSearchField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = "Search your tools...",
                    testTag = "my_tools_search_input"
                )
            }

            // Main section: Projects
            item {
                Surface(
                    onClick = onOpenProjectsMain,
                    shape = RoundedCornerShape(20.dp),
                    color = IosSecondarySurface,
                    border = BorderStroke(1.dp, IosSubtleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("my_tools_projects_entry_card")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(IosPureWhite)
                                    .border(1.dp, IosSubtleBorder, RoundedCornerShape(13.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FolderOpen,
                                    contentDescription = "Projects",
                                    tint = IosPrimaryText,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Projects",
                                        color = IosPrimaryText,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (activeProjects.isNotEmpty()) {
                                        Surface(
                                            shape = CircleShape,
                                            color = IosPureWhite,
                                            border = BorderStroke(1.dp, IosSubtleBorder)
                                        ) {
                                            Text(
                                                text = activeProjects.size.toString(),
                                                color = IosPrimaryText,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Your dedicated AI workspaces.",
                                    color = IosSecondaryText,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        Text(
                            text = "Open",
                            color = IosPrimaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(IosPureWhite)
                                .border(1.dp, IosSubtleBorder, RoundedCornerShape(999.dp))
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Projects List or Clean Empty State
            if (filteredProjects.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp, bottom = 32.dp, start = 24.dp, end = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(IosSecondarySurface)
                                .border(1.dp, IosSubtleBorder, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                tint = IosPrimaryText,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "No projects yet",
                            color = IosPrimaryText,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Create a dedicated workspace for your ideas, files and ongoing work.",
                            color = IosSecondaryText,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "YOUR WORKSPACES",
                            color = IosMutedText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.6.sp
                        )
                        Text(
                            text = "See all",
                            color = IosPrimaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onOpenProjectsMain)
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                items(filteredProjects, key = { it.id }) { project ->
                    ProjectWorkspaceCardItem(
                        project = project,
                        onClick = { onOpenProjectHome(project) },
                        onRename = { onRenameProject(project) },
                        onEditDescription = { onEditDescription(project) },
                        onManage = { onManageProject(project) },
                        onToggleArchive = { onToggleArchive(project) },
                        onDelete = { onDeleteProject(project) }
                    )
                }
            }
        }

        // Floating pill-shaped button at bottom-right: + New Project
        FloatingNewPillButton(
            label = "+ New Project",
            onClick = onCreateProjectClick,
            testTag = "my_tools_new_project_fab",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 24.dp)
        )
    }
}

// ============================================================================
// 2. PROJECTS MAIN SCREEN
// ============================================================================

@Composable
private fun ProjectsMainView(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    filterMode: ProjectsFilterMode,
    onFilterModeChange: (ProjectsFilterMode) -> Unit,
    showFilterMenu: Boolean,
    onToggleFilterMenu: () -> Unit,
    onDismissFilterMenu: () -> Unit,
    activeProjects: List<ProjectEntity>,
    archivedProjects: List<ProjectEntity>,
    allChatLinks: List<ProjectChatLinkEntity>,
    onBack: () -> Unit,
    onOpenProjectHome: (ProjectEntity) -> Unit,
    onCreateProjectClick: () -> Unit,
    onRenameProject: (ProjectEntity) -> Unit,
    onEditDescription: (ProjectEntity) -> Unit,
    onManageProject: (ProjectEntity) -> Unit,
    onToggleArchive: (ProjectEntity) -> Unit,
    onDeleteProject: (ProjectEntity) -> Unit,
    isEmbeddedTab: Boolean = false,
    onOpenSidebar: () -> Unit = {},
    onScrollDirectionChanged: (Boolean) -> Unit = {},
    bottomNavClearanceDp: androidx.compose.ui.unit.Dp = 0.dp
) {
    val baseList = if (filterMode == ProjectsFilterMode.YOURS) activeProjects else archivedProjects
    val displayedProjects = remember(baseList, allChatLinks, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) {
            baseList
        } else {
            val matchingIdsFromChats = allChatLinks
                .filter { it.title.lowercase(Locale.ROOT).contains(q) }
                .map { it.projectId }
                .toSet()
            baseList.filter { proj ->
                proj.name.lowercase(Locale.ROOT).contains(q) ||
                    proj.description.lowercase(Locale.ROOT).contains(q) ||
                    proj.id in matchingIdsFromChats
            }
        }
    }
    val projectsListState = androidx.compose.foundation.lazy.rememberLazyListState()
    var lastReportedScrollIndex by remember { mutableIntStateOf(0) }
    var lastReportedScrollOffset by remember { mutableIntStateOf(0) }
    LaunchedEffect(projectsListState) {
        snapshotFlow {
            projectsListState.firstVisibleItemIndex to projectsListState.firstVisibleItemScrollOffset
        }.collect { (idx, off) ->
            val delta = (idx - lastReportedScrollIndex) * 400 + (off - lastReportedScrollOffset)
            if (delta > 28) {
                onScrollDirectionChanged(true)
            } else if (delta < -22 || (idx == 0 && off < 12)) {
                onScrollDirectionChanged(false)
            }
            lastReportedScrollIndex = idx
            lastReportedScrollOffset = off
        }
    }

    val sparkTokens = com.example.ui.theme.LocalSparkTokens.current
    val sparkAccent = com.example.ui.theme.LocalSparkAccent.current
    val sparkTypo = com.example.ui.theme.LocalSparkTypography.current
    val pageBg = if (sparkTokens.isDark) Color(0xFF000000) else IosPureWhite
    val surfaceColor = if (sparkTokens.isDark) Color(0xFF141417) else IosSecondarySurface
    val primaryTextColor = if (sparkTokens.isDark) Color(0xFFF5F5F7) else IosPrimaryText
    val secondaryTextColor = if (sparkTokens.isDark) Color(0xFF9A9AA3) else IosSecondaryText
    val borderColor = if (sparkTokens.isDark) Color(0xFF26262E) else IosSubtleBorder
    val accentFill = sparkAccent.fillColor(sparkTokens.isDark)
    val onAccentFill = sparkAccent.onFillColor(sparkTokens.isDark)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
            .testTag("projects_workspace_root")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Header: Sidebar or Back (left), Projects heading, compact Create + Filter (right)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                IconButton(
                    onClick = if (isEmbeddedTab) onOpenSidebar else onBack,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(surfaceColor)
                        .testTag(if (isEmbeddedTab) "projects_tab_sidebar_button" else "projects_main_back_button")
                ) {
                    if (isEmbeddedTab) {
                        Column(
                            modifier = Modifier
                                .size(20.dp)
                                .semantics {
                                    contentDescription = "Open navigation menu"
                                },
                            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(1.8.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(primaryTextColor)
                            )
                            Box(
                                modifier = Modifier
                                    .width(12.dp)
                                    .height(1.8.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(primaryTextColor)
                            )
                        }
                    } else {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = primaryTextColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Projects",
                        style = sparkTypo.sectionHeading,
                        color = primaryTextColor
                    )
                    if (filterMode == ProjectsFilterMode.ARCHIVED) {
                        Text(
                            text = "Archived",
                            style = sparkTypo.uiLabel,
                            color = secondaryTextColor
                        )
                    }
                }

                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .background(accentFill)
                            .clickable(onClick = onCreateProjectClick)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("projects_header_create_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Create Project",
                            tint = onAccentFill,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "New",
                            style = sparkTypo.uiLabel,
                            color = onAccentFill
                        )
                    }
                    Box {
                    IconButton(
                        onClick = onToggleFilterMenu,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(surfaceColor)
                            .testTag("projects_filter_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FilterList,
                            contentDescription = "Filter Projects",
                            tint = primaryTextColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Compact Filter Popover with "Yours" and "Archived"
                    DropdownMenu(
                        expanded = showFilterMenu,
                        onDismissRequest = onDismissFilterMenu,
                        modifier = Modifier
                            .width(200.dp)
                            .background(IosPureWhite)
                            .border(1.dp, IosSubtleBorder, RoundedCornerShape(16.dp))
                    ) {
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.AccountCircle,
                                            contentDescription = null,
                                            tint = IosPrimaryText,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Text(
                                            text = "Yours",
                                            color = IosPrimaryText,
                                            fontSize = 14.sp,
                                            fontWeight = if (filterMode == ProjectsFilterMode.YOURS) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                    if (filterMode == ProjectsFilterMode.YOURS) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = IosPrimaryText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            onClick = { onFilterModeChange(ProjectsFilterMode.YOURS) }
                        )

                        HorizontalDivider(color = IosSubtleBorder, thickness = 0.5.dp)

                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Archive,
                                            contentDescription = null,
                                            tint = IosPrimaryText,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Text(
                                            text = "Archived",
                                            color = IosPrimaryText,
                                            fontSize = 14.sp,
                                            fontWeight = if (filterMode == ProjectsFilterMode.ARCHIVED) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    }
                                    if (filterMode == ProjectsFilterMode.ARCHIVED) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = IosPrimaryText,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            onClick = { onFilterModeChange(ProjectsFilterMode.ARCHIVED) }
                        )
                    }
                    }
                }
            }

            // Search bar: "Search projects..."
            Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                IosSearchField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = "Search projects...",
                    testTag = "projects_search_input"
                )
            }

            // Quick section switcher: Recent / Archived
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val recentSelected = filterMode == ProjectsFilterMode.YOURS
                val archivedSelected = filterMode == ProjectsFilterMode.ARCHIVED
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (recentSelected) accentFill else surfaceColor)
                        .border(1.dp, if (recentSelected) accentFill else borderColor, RoundedCornerShape(100.dp))
                        .clickable { onFilterModeChange(ProjectsFilterMode.YOURS) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("projects_filter_chip_recent")
                ) {
                    Text(
                        text = if (activeProjects.isNotEmpty()) "Recent · ${activeProjects.size}" else "Recent",
                        style = sparkTypo.uiLabel,
                        color = if (recentSelected) onAccentFill else primaryTextColor
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (archivedSelected) accentFill else surfaceColor)
                        .border(1.dp, if (archivedSelected) accentFill else borderColor, RoundedCornerShape(100.dp))
                        .clickable { onFilterModeChange(ProjectsFilterMode.ARCHIVED) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                        .testTag("projects_filter_chip_archived")
                ) {
                    Text(
                        text = if (archivedProjects.isNotEmpty()) "Archived · ${archivedProjects.size}" else "Archived",
                        style = sparkTypo.uiLabel,
                        color = if (archivedSelected) onAccentFill else primaryTextColor
                    )
                }
            }

            if (displayedProjects.isEmpty()) {
                // Clean Empty State
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.offset(y = (-28).dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(IosSecondarySurface)
                                .border(1.dp, IosSubtleBorder, RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (filterMode == ProjectsFilterMode.ARCHIVED) Icons.Outlined.Archive else Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = IosPrimaryText,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = if (filterMode == ProjectsFilterMode.ARCHIVED) {
                                "No archived projects"
                            } else {
                                "Your workspace starts here."
                            },
                            color = IosPrimaryText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (filterMode == ProjectsFilterMode.ARCHIVED) {
                                "Projects you archive will appear here for safe keeping."
                            } else {
                                "Create a project to keep your conversations, files and instructions organized in one place."
                            },
                            color = IosSecondaryText,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = projectsListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 12.dp,
                        bottom = 110.dp + bottomNavClearanceDp
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(displayedProjects, key = { it.id }) { project ->
                        ProjectWorkspaceCardItem(
                            project = project,
                            onClick = { onOpenProjectHome(project) },
                            onRename = { onRenameProject(project) },
                            onEditDescription = { onEditDescription(project) },
                            onManage = { onManageProject(project) },
                            onToggleArchive = { onToggleArchive(project) },
                            onDelete = { onDeleteProject(project) }
                        )
                    }
                }
            }
        }

        // Bottom-right floating action button: + New Project
        FloatingNewPillButton(
            label = "+ New Project",
            onClick = onCreateProjectClick,
            testTag = "projects_main_new_project_fab",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 24.dp + bottomNavClearanceDp)
        )
    }
}

@Composable
private fun ProjectWorkspaceCardItem(
    project: ProjectEntity,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onEditDescription: () -> Unit,
    onManage: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM d, yyyy", Locale.US) }
    val createdText = remember(project.createdAt) { dateFormat.format(Date(project.createdAt)) }
    val activeText = remember(project.lastActivityAt) { dateFormat.format(Date(project.lastActivityAt)) }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = IosPureWhite,
        border = BorderStroke(1.dp, IosSubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 2.dp,
                shape = RoundedCornerShape(20.dp),
                ambientColor = Color.Black.copy(alpha = 0.04f),
                spotColor = Color.Black.copy(alpha = 0.04f)
            )
            .testTag("project_card_${project.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(IosSecondarySurface)
                            .border(1.dp, IosSubtleBorder, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            tint = IosPrimaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = project.name,
                            color = IosPrimaryText,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (project.description.isNotBlank()) {
                            Text(
                                text = project.description,
                                color = IosSecondaryText,
                                fontSize = 13.5.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 18.sp
                            )
                        } else {
                            Text(
                                text = "Dedicated AI workspace",
                                color = IosMutedText,
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .testTag("project_card_menu_${project.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreHoriz,
                            contentDescription = "Project options",
                            tint = IosSecondaryText,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        modifier = Modifier
                            .background(IosPureWhite)
                            .border(1.dp, IosSubtleBorder, RoundedCornerShape(14.dp))
                    ) {
                        DropdownMenuItem(
                            text = { Text("Rename", color = IosPrimaryText, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Outlined.Edit, contentDescription = null, tint = IosPrimaryText, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit description", color = IosPrimaryText, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Outlined.Description, contentDescription = null, tint = IosPrimaryText, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onEditDescription()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Manage project", color = IosPrimaryText, fontSize = 14.sp) },
                            leadingIcon = {
                                Icon(Icons.Outlined.Tune, contentDescription = null, tint = IosPrimaryText, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onManage()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (project.isArchived) "Restore" else "Archive",
                                    color = IosPrimaryText,
                                    fontSize = 14.sp
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (project.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                    contentDescription = null,
                                    tint = IosPrimaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleArchive()
                            }
                        )
                        HorizontalDivider(color = IosSubtleBorder, thickness = 0.5.dp)
                        DropdownMenuItem(
                            text = { Text("Delete", color = IosDestructiveRed, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                            leadingIcon = {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = IosDestructiveRed, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }

            HorizontalDivider(color = IosSubtleBorder.copy(alpha = 0.6f), thickness = 0.5.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = IosSecondarySurface
                    ) {
                        Text(
                            text = "${project.chatCount} ${if (project.chatCount == 1) "chat" else "chats"}",
                            color = IosPrimaryText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                    if (project.instructions.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = IosSecondarySurface
                        ) {
                            Text(
                                text = "Custom instructions",
                                color = IosSecondaryText,
                                fontSize = 11.5.sp,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Text(
                    text = "Created $createdText • Active $activeText",
                    color = IosMutedText,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ============================================================================
// 3. CREATE A PROJECT — PREMIUM MODAL
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateProjectModalSheet(
    onDismiss: () -> Unit,
    onProjectCreated: (ProjectEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var projectName by remember { mutableStateOf("") }
    var projectGoals by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = IosPureWhite,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFFD1D1D6)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Top bar: Close button (left) + Create a Project (centred)
            Box(modifier = Modifier.fillMaxWidth()) {
                IconButton(
                    onClick = { if (!isSubmitting) onDismiss() },
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(IosSecondarySurface)
                        .testTag("create_project_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close",
                        tint = IosPrimaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = "Create a Project",
                    color = IosPrimaryText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Field 1: What are you working on?
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "What are you working on?",
                    color = IosPrimaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = projectName,
                    onValueChange = {
                        projectName = it
                        errorMessage = null
                    },
                    placeholder = {
                        Text("Give your project a name", color = IosMutedText, fontSize = 15.sp)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = IosSecondarySurface,
                        unfocusedContainerColor = IosSecondarySurface,
                        focusedBorderColor = IosPrimaryText,
                        unfocusedBorderColor = IosSubtleBorder,
                        focusedTextColor = IosPrimaryText,
                        unfocusedTextColor = IosPrimaryText,
                        cursorColor = IosPrimaryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_project_name_input")
                )
            }

            // Field 2: What are you trying to achieve?
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "What are you trying to achieve?",
                    color = IosPrimaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = projectGoals,
                    onValueChange = { projectGoals = it },
                    placeholder = {
                        Text(
                            "Describe your goals, plans or what you want to accomplish...",
                            color = IosMutedText,
                            fontSize = 15.sp
                        )
                    },
                    minLines = 4,
                    maxLines = 7,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = IosSecondarySurface,
                        unfocusedContainerColor = IosSecondarySurface,
                        focusedBorderColor = IosPrimaryText,
                        unfocusedBorderColor = IosSubtleBorder,
                        focusedTextColor = IosPrimaryText,
                        unfocusedTextColor = IosPrimaryText,
                        cursorColor = IosPrimaryText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("create_project_description_input")
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage!!,
                    color = IosDestructiveRed,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Bottom action: Create Project button
            Button(
                onClick = {
                    val trimmedName = projectName.trim()
                    if (trimmedName.isBlank()) {
                        errorMessage = "Please enter a name for your project."
                        return@Button
                    }
                    if (isSubmitting) return@Button
                    isSubmitting = true
                    scope.launch {
                        val result = ProjectsWorkspaceEngine.createProject(
                            context = context,
                            name = trimmedName,
                            description = projectGoals.trim()
                        )
                        isSubmitting = false
                        result.onSuccess { created ->
                            onProjectCreated(created)
                        }.onFailure { err ->
                            errorMessage = err.localizedMessage ?: "Could not create project."
                        }
                    }
                },
                enabled = !isSubmitting && projectName.trim().isNotEmpty(),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = IosPrimaryText,
                    contentColor = IosPureWhite,
                    disabledContainerColor = Color(0xFFD1D1D6),
                    disabledContentColor = IosPureWhite
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("create_project_submit_button")
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        color = IosPureWhite,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Text(
                        text = "Create Project",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

// ============================================================================
// 4. PROJECT HOME — DEDICATED WORKSPACE
// ============================================================================

@Composable
private fun ProjectHomeView(
    project: ProjectEntity,
    allSwitchableProjects: List<ProjectEntity> = emptyList(),
    isUploadingFile: Boolean,
    lockedChatIds: Set<String> = emptySet(),
    onBackToProjects: () -> Unit,
    onExitToMainChat: () -> Unit = {},
    onSwitchProject: (ProjectEntity) -> Unit = {},
    onProjectTitleClick: () -> Unit,
    onAddFilesClick: () -> Unit,
    onOpenContextFilesSheet: () -> Unit,
    onPreviewFile: (ProjectFileEntity) -> Unit,
    onDeleteFile: (ProjectFileEntity) -> Unit,
    onOpenCustomInstructionsEditor: () -> Unit,
    onToggleUseAccountMemory: (Boolean) -> Unit,
    onShowAccountMemoryInfo: () -> Unit,
    onViewAccountMemory: () -> Unit,
    onAddProjectMemoryClick: () -> Unit,
    onEditProjectMemoryClick: (ProjectMemoryEntity) -> Unit,
    onDeleteProjectMemoryClick: (ProjectMemoryEntity) -> Unit,
    onClearProjectMemoryClick: () -> Unit,
    onStartNewChat: () -> Unit,
    onOpenProjectChat: (String) -> Unit,
    onToggleLockProjectChat: (String) -> Unit = {},
    onArchiveProjectChat: (String) -> Unit,
    onDeleteProjectChat: (String) -> Unit,
    onRenameProject: () -> Unit,
    onEditDescription: () -> Unit,
    onExportProject: () -> Unit,
    onDeleteProject: () -> Unit
) {
    val context = LocalContext.current
    val projectFiles by ProjectsWorkspaceEngine.observeProjectFiles(context, project.id).collectAsState(initial = emptyList())
    val projectMemories by ProjectsWorkspaceEngine.observeProjectMemories(context, project.id).collectAsState(initial = emptyList())
    val projectChats by ProjectsWorkspaceEngine.observeProjectChats(context, project.id).collectAsState(initial = emptyList())

    var isProjectMemoryExpanded by remember { mutableStateOf(false) }
    var showProjectOverflowMenu by remember { mutableStateOf(false) }
    var showProjectSwitcher by remember { mutableStateOf(false) }
    var activeTabName by rememberSaveable(project.id) { mutableStateOf(ProjectWorkspaceTab.OVERVIEW.name) }
    val activeTab = runCatching { ProjectWorkspaceTab.valueOf(activeTabName) }.getOrDefault(ProjectWorkspaceTab.OVERVIEW)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(IosPureWhite)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 115.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header: Back to Projects, Quick Project Switcher, Overflow Menu + Direct Close to Main Chat
            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        IconButton(
                            onClick = onBackToProjects,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(IosSecondarySurface)
                                .testTag("project_home_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Projects",
                                tint = IosPrimaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Quick Project Switcher on Project Title
                        Box(modifier = Modifier.align(Alignment.Center)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .widthIn(max = 205.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (allSwitchableProjects.size > 1) {
                                            showProjectSwitcher = true
                                        } else {
                                            onProjectTitleClick()
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                    .testTag("project_home_title_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.FolderOpen,
                                    contentDescription = null,
                                    tint = IosPrimaryText,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = project.name,
                                    color = IosPrimaryText,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Switch project",
                                    tint = IosSecondaryText,
                                    modifier = Modifier.size(17.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showProjectSwitcher,
                                onDismissRequest = { showProjectSwitcher = false },
                                modifier = Modifier
                                    .background(IosPureWhite)
                                    .border(1.dp, IosSubtleBorder, RoundedCornerShape(14.dp))
                            ) {
                                allSwitchableProjects.forEach { switchCandidate ->
                                    val isCurrent = switchCandidate.id == project.id
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = switchCandidate.name,
                                                color = IosPrimaryText,
                                                fontSize = 14.sp,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isCurrent) Icons.Default.Check else Icons.Outlined.FolderOpen,
                                                contentDescription = null,
                                                tint = if (isCurrent) IosPrimaryText else IosSecondaryText,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        },
                                        onClick = {
                                            showProjectSwitcher = false
                                            if (!isCurrent) onSwitchProject(switchCandidate)
                                        }
                                    )
                                }
                                HorizontalDivider(color = IosSubtleBorder, thickness = 0.5.dp)
                                DropdownMenuItem(
                                    text = { Text("All Projects", color = IosPrimaryText, fontSize = 14.sp) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.GridView, null, tint = IosSecondaryText, modifier = Modifier.size(17.dp))
                                    },
                                    onClick = {
                                        showProjectSwitcher = false
                                        onBackToProjects()
                                    }
                                )
                            }
                        }

                        // Right side: 3-dot options + immediate Close/Exit to Main Chat
                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box {
                                IconButton(
                                    onClick = { showProjectOverflowMenu = true },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(IosSecondarySurface)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.MoreVert,
                                        contentDescription = "Project menu",
                                        tint = IosPrimaryText,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                DropdownMenu(
                                    expanded = showProjectOverflowMenu,
                                    onDismissRequest = { showProjectOverflowMenu = false },
                                    modifier = Modifier
                                        .background(IosPureWhite)
                                        .border(1.dp, IosSubtleBorder, RoundedCornerShape(14.dp))
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Exit to Main Chat", color = IosPrimaryText, fontSize = 14.sp, fontWeight = FontWeight.Medium) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Chat, null, tint = IosPrimaryText, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            showProjectOverflowMenu = false
                                            onExitToMainChat()
                                        }
                                    )
                                    HorizontalDivider(color = IosSubtleBorder, thickness = 0.5.dp)
                                    DropdownMenuItem(
                                        text = { Text("Rename project", color = IosPrimaryText, fontSize = 14.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = IosPrimaryText, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            showProjectOverflowMenu = false
                                            onRenameProject()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Edit description", color = IosPrimaryText, fontSize = 14.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.Description, null, tint = IosPrimaryText, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            showProjectOverflowMenu = false
                                            onEditDescription()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export project", color = IosPrimaryText, fontSize = 14.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.Share, null, tint = IosPrimaryText, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            showProjectOverflowMenu = false
                                            onExportProject()
                                        }
                                    )
                                    HorizontalDivider(color = IosSubtleBorder, thickness = 0.5.dp)
                                    DropdownMenuItem(
                                        text = { Text("Delete project", color = IosDestructiveRed, fontSize = 14.sp) },
                                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = IosDestructiveRed, modifier = Modifier.size(18.dp)) },
                                        onClick = {
                                            showProjectOverflowMenu = false
                                            onDeleteProject()
                                        }
                                    )
                                }
                            }

                            IconButton(
                                onClick = onExitToMainChat,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(IosSecondarySurface)
                                    .testTag("project_home_exit_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Exit Project to Main Chat",
                                    tint = IosPrimaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    if (project.description.isNotBlank()) {
                        Text(
                            text = project.description,
                            color = IosSecondaryText,
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                    }

                    // Project Workspace 2.0 Segmented Tabs
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(ProjectWorkspaceTab.entries) { tab ->
                            val selected = activeTab == tab
                            val countSuffix = when (tab) {
                                ProjectWorkspaceTab.CHATS -> if (projectChats.isNotEmpty()) " (${projectChats.size})" else ""
                                ProjectWorkspaceTab.FILES -> if (projectFiles.isNotEmpty()) " (${projectFiles.size})" else ""
                                else -> ""
                            }
                            Surface(
                                onClick = { activeTabName = tab.name },
                                shape = RoundedCornerShape(999.dp),
                                color = if (selected) IosPrimaryText else IosSecondarySurface,
                                border = if (selected) null else BorderStroke(1.dp, IosSubtleBorder),
                                modifier = Modifier.testTag("project_workspace_tab_${tab.name.lowercase(Locale.ROOT)}")
                            ) {
                                Text(
                                    text = "${tab.label}$countSuffix",
                                    color = if (selected) IosPureWhite else IosSecondaryText,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Two equally sized responsive Workspace Cards: CARD 1 (CONTEXT) & CARD 2 (CUSTOM INSTRUCTIONS)
            if (activeTab == ProjectWorkspaceTab.OVERVIEW) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // CARD 1 — CONTEXT
                    Surface(
                        onClick = onOpenContextFilesSheet,
                        shape = RoundedCornerShape(20.dp),
                        color = IosSecondarySurface,
                        border = BorderStroke(1.dp, IosSubtleBorder),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("project_card_context")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(IosPureWhite)
                                            .border(1.dp, IosSubtleBorder, RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                                            contentDescription = "Context",
                                            tint = IosPrimaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (projectFiles.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = IosPureWhite,
                                            border = BorderStroke(1.dp, IosSubtleBorder)
                                        ) {
                                            Text(
                                                text = "${projectFiles.size}",
                                                color = IosPrimaryText,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "Context",
                                    color = IosPrimaryText,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )

                                Text(
                                    text = "Add files to give Spark more context.",
                                    color = IosSecondaryText,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Surface(
                                onClick = onAddFilesClick,
                                shape = RoundedCornerShape(12.dp),
                                color = IosPureWhite,
                                border = BorderStroke(1.dp, IosSubtleBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("project_add_files_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 9.dp, horizontal = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isUploadingFile) {
                                        CircularProgressIndicator(
                                            color = IosPrimaryText,
                                            strokeWidth = 1.8.dp,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Uploading...",
                                            color = IosPrimaryText,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    } else {
                                        Text(
                                            text = "+ Add Files",
                                            color = IosPrimaryText,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // CARD 2 — CUSTOM INSTRUCTIONS
                    Surface(
                        onClick = onOpenCustomInstructionsEditor,
                        shape = RoundedCornerShape(20.dp),
                        color = IosSecondarySurface,
                        border = BorderStroke(1.dp, IosSubtleBorder),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .testTag("project_card_custom_instructions")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(IosPureWhite)
                                            .border(1.dp, IosSubtleBorder, RoundedCornerShape(10.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Tune,
                                            contentDescription = "Custom Instructions",
                                            tint = IosPrimaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (project.instructions.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = IosPureWhite,
                                            border = BorderStroke(1.dp, IosSubtleBorder)
                                        ) {
                                            Text(
                                                text = "Active",
                                                color = IosBadgeGreen,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = "Custom Instructions",
                                    color = IosPrimaryText,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )

                                Text(
                                    text = if (project.instructions.isNotBlank()) {
                                        project.instructions
                                    } else {
                                        "Tell Spark how to work in this project."
                                    },
                                    color = IosSecondaryText,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Surface(
                                onClick = onOpenCustomInstructionsEditor,
                                shape = RoundedCornerShape(12.dp),
                                color = IosPureWhite,
                                border = BorderStroke(1.dp, IosSubtleBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(vertical = 9.dp, horizontal = 10.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (project.instructions.isBlank()) "Configure" else "Edit Instructions",
                                        color = IosPrimaryText,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
            } // end OVERVIEW two-card header

            // INSTRUCTIONS TAB — Dedicated Custom Instructions Detail Card
            if (activeTab == ProjectWorkspaceTab.INSTRUCTIONS) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = IosSecondarySurface,
                        border = BorderStroke(1.dp, IosSubtleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Custom Project Instructions",
                                    color = IosPrimaryText,
                                    fontSize = 15.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                TextButton(onClick = onOpenCustomInstructionsEditor) {
                                    Text(
                                        text = if (project.instructions.isBlank()) "Add" else "Edit",
                                        color = IosPrimaryText,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            Text(
                                text = project.instructions.ifBlank {
                                    "No custom instructions configured yet. Add role, formatting, or domain guidance for every chat in this project."
                                },
                                color = if (project.instructions.isBlank()) IosMutedText else IosSecondaryText,
                                fontSize = 13.5.sp,
                                lineHeight = 20.sp
                            )
                        }
                    }
                }
            }

            // Inline uploaded files strip (OVERVIEW shows top 3, FILES shows all + upload CTA)
            if ((activeTab == ProjectWorkspaceTab.OVERVIEW && projectFiles.isNotEmpty()) || activeTab == ProjectWorkspaceTab.FILES) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "UPLOADED CONTEXT FILES (${projectFiles.size})",
                                color = IosMutedText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp
                            )
                            Text(
                                text = if (activeTab == ProjectWorkspaceTab.FILES) "+ Add Files" else "Manage",
                                color = IosPrimaryText,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = if (activeTab == ProjectWorkspaceTab.FILES) onAddFilesClick else onOpenContextFilesSheet)
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }

                        if (projectFiles.isEmpty()) {
                            Surface(
                                onClick = onAddFilesClick,
                                shape = RoundedCornerShape(16.dp),
                                color = IosSecondarySurface,
                                border = BorderStroke(1.dp, IosSubtleBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.UploadFile,
                                        contentDescription = null,
                                        tint = IosSecondaryText,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Text(
                                        text = "No project files uploaded yet",
                                        color = IosPrimaryText,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Tap to attach PDF, text, Word, JSON, or image context files.",
                                        color = IosSecondaryText,
                                        fontSize = 12.5.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            val displayedFiles = if (activeTab == ProjectWorkspaceTab.FILES) projectFiles else projectFiles.take(3)
                            displayedFiles.forEach { file ->
                                Surface(
                                    onClick = { onPreviewFile(file) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = IosSecondarySurface,
                                    border = BorderStroke(1.dp, IosSubtleBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                                                contentDescription = null,
                                                tint = IosPrimaryText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column {
                                                Text(
                                                    text = file.fileName,
                                                    color = IosPrimaryText,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${file.fileName.substringAfterLast('.', "txt").uppercase(Locale.ROOT)} • ${ProjectsWorkspaceEngine.formatFileSize(file.fileSize)}",
                                                    color = IosMutedText,
                                                    fontSize = 11.5.sp
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { onDeleteFile(file) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Remove file",
                                                tint = IosSecondaryText,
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

            // Expandable PROJECT MEMORY section (shown on OVERVIEW and INSTRUCTIONS tabs)
            if (activeTab == ProjectWorkspaceTab.OVERVIEW || activeTab == ProjectWorkspaceTab.INSTRUCTIONS) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = IosSecondarySurface,
                    border = BorderStroke(1.dp, IosSubtleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("project_memory_expandable_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { isProjectMemoryExpanded = !isProjectMemoryExpanded },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(IosPureWhite)
                                        .border(1.dp, IosSubtleBorder, RoundedCornerShape(11.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Memory,
                                        contentDescription = "Project Memory",
                                        tint = IosPrimaryText,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Project Memory",
                                            color = IosPrimaryText,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (projectMemories.isNotEmpty()) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = IosPureWhite,
                                                border = BorderStroke(1.dp, IosSubtleBorder)
                                            ) {
                                                Text(
                                                    text = "${projectMemories.size}",
                                                    color = IosPrimaryText,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "Spark remembers important context from your project.",
                                        color = IosSecondaryText,
                                        fontSize = 12.5.sp
                                    )
                                }
                            }

                            Icon(
                                imageVector = if (isProjectMemoryExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = if (isProjectMemoryExpanded) "Collapse" else "Expand",
                                tint = IosSecondaryText
                            )
                        }

                        AnimatedVisibility(
                            visible = isProjectMemoryExpanded,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                HorizontalDivider(color = IosSubtleBorder, thickness = 0.5.dp)

                                // Use Account Memory toggle + info icon + View Account Memory button
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = IosPureWhite,
                                    border = BorderStroke(1.dp, IosSubtleBorder),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Text(
                                                    text = "Use Account Memory",
                                                    color = IosPrimaryText,
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                IconButton(
                                                    onClick = onShowAccountMemoryInfo,
                                                    modifier = Modifier.size(24.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Outlined.Info,
                                                        contentDescription = "Account Memory Info",
                                                        tint = IosSecondaryText,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }

                                            Switch(
                                                checked = project.useAccountMemory,
                                                onCheckedChange = onToggleUseAccountMemory,
                                                colors = SwitchDefaults.colors(
                                                    checkedThumbColor = IosPureWhite,
                                                    checkedTrackColor = IosPrimaryText,
                                                    uncheckedThumbColor = IosPureWhite,
                                                    uncheckedTrackColor = Color(0xFFD1D1D6)
                                                ),
                                                modifier = Modifier.testTag("use_account_memory_switch")
                                            )
                                        }

                                        Text(
                                            text = "When enabled, Spark may use relevant information from your account memory to assist with this project.",
                                            color = IosSecondaryText,
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            TextButton(
                                                onClick = onViewAccountMemory,
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = "View Account Memory",
                                                    color = IosPrimaryText,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }

                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                TextButton(
                                                    onClick = onAddProjectMemoryClick,
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                                ) {
                                                    Text(
                                                        text = "+ Add Memory",
                                                        color = IosPrimaryText,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                                if (projectMemories.isNotEmpty()) {
                                                    TextButton(
                                                        onClick = onClearProjectMemoryClick,
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = "Clear All",
                                                            color = IosDestructiveRed,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.Medium
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Saved Project Memory Items
                                if (projectMemories.isEmpty()) {
                                    Text(
                                        text = "No project-specific memories saved yet. Spark automatically remembers key project goals and decisions as you chat, or you can add items manually.",
                                        color = IosMutedText,
                                        fontSize = 12.5.sp,
                                        lineHeight = 18.sp,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                                    )
                                } else {
                                    projectMemories.forEach { mem ->
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = IosPureWhite,
                                            border = BorderStroke(1.dp, IosSubtleBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(12.dp),
                                                verticalAlignment = Alignment.Top,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Surface(
                                                            shape = RoundedCornerShape(6.dp),
                                                            color = IosSecondarySurface
                                                        ) {
                                                            Text(
                                                                text = mem.memoryCategory,
                                                                color = IosSecondaryText,
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                            )
                                                        }
                                                    }
                                                    Text(
                                                        text = mem.memoryContent,
                                                        color = IosPrimaryText,
                                                        fontSize = 13.sp,
                                                        lineHeight = 18.sp
                                                    )
                                                }

                                                Row {
                                                    IconButton(
                                                        onClick = { onEditProjectMemoryClick(mem) },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Edit,
                                                            contentDescription = "Edit memory",
                                                            tint = IosSecondaryText,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                    }
                                                    IconButton(
                                                        onClick = { onDeleteProjectMemoryClick(mem) },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.DeleteOutline,
                                                            contentDescription = "Remove memory",
                                                            tint = IosDestructiveRed,
                                                            modifier = Modifier.size(15.dp)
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
            } // end PROJECT MEMORY section

            // ACTIVITY TAB — Live Project Workspace Activity Timeline
            if (activeTab == ProjectWorkspaceTab.ACTIVITY) {
                item {
                    val fmt = remember { SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.US) }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "PROJECT ACTIVITY",
                            color = IosMutedText,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.5.sp
                        )
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = IosSecondarySurface,
                            border = BorderStroke(1.dp, IosSubtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Outlined.History, null, tint = IosPrimaryText, modifier = Modifier.size(18.dp))
                                    Column {
                                        Text("Workspace summary", color = IosPrimaryText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "${projectChats.size} chats • ${projectFiles.size} context files • ${projectMemories.size} memories",
                                            color = IosSecondaryText,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }
                                HorizontalDivider(color = IosSubtleBorder, thickness = 0.5.dp)
                                Text(
                                    text = "Last updated: ${fmt.format(Date(project.updatedAt))}",
                                    color = IosSecondaryText,
                                    fontSize = 12.5.sp
                                )
                                Text(
                                    text = "Created: ${fmt.format(Date(project.createdAt))}",
                                    color = IosMutedText,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        projectChats.take(5).forEach { recentChat ->
                            Surface(
                                onClick = { onOpenProjectChat(recentChat.chatId) },
                                shape = RoundedCornerShape(14.dp),
                                color = IosSecondarySurface,
                                border = BorderStroke(1.dp, IosSubtleBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Chat updated: ${recentChat.title}",
                                            color = IosPrimaryText,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = fmt.format(Date(recentChat.updatedAt)),
                                            color = IosMutedText,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // PROJECT CHAT EXPERIENCE (shown on OVERVIEW and CHATS tabs)
            if (activeTab == ProjectWorkspaceTab.OVERVIEW || activeTab == ProjectWorkspaceTab.CHATS) {
            if (projectChats.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 42.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(IosSecondarySurface)
                                .border(1.dp, IosSubtleBorder, RoundedCornerShape(18.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = IosPrimaryText,
                                modifier = Modifier.size(26.dp)
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = "How can I help with ${project.name}?",
                            color = IosPrimaryText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "Your project conversations will appear here.",
                            color = IosSecondaryText,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = IosPrimaryText,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "How can I help with ${project.name}?",
                                color = IosPrimaryText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PROJECT CONVERSATIONS (${projectChats.size})",
                                color = IosMutedText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }

                items(projectChats, key = { it.chatId }) { chatSummary ->
                    ProjectConversationItemCard(
                        chat = chatSummary,
                        isLocked = lockedChatIds.contains(chatSummary.chatId),
                        onClick = { onOpenProjectChat(chatSummary.chatId) },
                        onToggleLock = { onToggleLockProjectChat(chatSummary.chatId) },
                        onArchive = { onArchiveProjectChat(chatSummary.chatId) },
                        onDelete = { onDeleteProjectChat(chatSummary.chatId) }
                    )
                }
            }
            } // end PROJECT CHAT EXPERIENCE
        }

        // Floating pill at bottom-right: + New Chat
        FloatingNewPillButton(
            label = "+ New Chat",
            onClick = onStartNewChat,
            testTag = "project_home_new_chat_fab",
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 24.dp)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectConversationItemCard(
    chat: ProjectChatSummary,
    isLocked: Boolean = false,
    onClick: () -> Unit,
    onToggleLock: () -> Unit = {},
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("MMM d • h:mm a", Locale.US) }
    val timeStr = remember(chat.updatedAt) { dateFormat.format(Date(chat.updatedAt)) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = IosPureWhite,
        border = BorderStroke(1.dp, IosSubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { menuExpanded = true }
            )
            .testTag("project_chat_item_${chat.chatId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(IosSecondarySurface),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isLocked) Icons.Outlined.Lock else Icons.AutoMirrored.Outlined.Chat,
                        contentDescription = if (isLocked) "Locked chat" else null,
                        tint = IosPrimaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = chat.title,
                            color = IosPrimaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isLocked) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = "Locked",
                                tint = IosSecondaryText,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isLocked) "Locked chat" else chat.previewSnippet,
                        color = IosSecondaryText,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = timeStr,
                        color = IosMutedText,
                        fontSize = 11.sp
                    )
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreHoriz,
                        contentDescription = "Conversation options",
                        tint = IosSecondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }

                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    modifier = Modifier
                        .background(IosPureWhite)
                        .border(1.dp, IosSubtleBorder, RoundedCornerShape(14.dp))
                ) {
                    DropdownMenuItem(
                        text = { Text(if (isLocked) "Unlock chat" else "Lock chat", color = IosPrimaryText, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isLocked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = IosPrimaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onToggleLock()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Archive chat", color = IosPrimaryText, fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Outlined.Archive, null, tint = IosPrimaryText, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuExpanded = false
                            onArchive()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete chat", color = IosDestructiveRed, fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = IosDestructiveRed, modifier = Modifier.size(18.dp)) },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

// ============================================================================
// MODALS & DIALOGS (CUSTOM INSTRUCTIONS, CONTEXT FILES, MEMORY, RENAME, DELETE)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomInstructionsEditorModal(
    project: ProjectEntity,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var instructionsText by remember(project.instructions) { mutableStateOf(project.instructions) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = IosPureWhite,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFFD1D1D6)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Custom Instructions",
                    color = IosPrimaryText,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(IosSecondarySurface)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = IosPrimaryText, modifier = Modifier.size(17.dp))
                }
            }

            Text(
                text = "Tell Spark how to behave, what role to take, or what formatting and domain rules to follow inside \"${project.name}\".",
                color = IosSecondaryText,
                fontSize = 13.5.sp,
                lineHeight = 19.sp
            )

            OutlinedTextField(
                value = instructionsText,
                onValueChange = { instructionsText = it },
                placeholder = {
                    Text(
                        text = "How should Spark behave in this project?",
                        color = IosMutedText,
                        fontSize = 15.sp
                    )
                },
                minLines = 6,
                maxLines = 12,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = IosSecondarySurface,
                    unfocusedContainerColor = IosSecondarySurface,
                    focusedBorderColor = IosPrimaryText,
                    unfocusedBorderColor = IosSubtleBorder,
                    focusedTextColor = IosPrimaryText,
                    unfocusedTextColor = IosPrimaryText,
                    cursorColor = IosPrimaryText
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("custom_instructions_editor_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, IosSubtleBorder),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = IosPrimaryText),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Text("Cancel", fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = { onSave(instructionsText) },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IosPrimaryText,
                        contentColor = IosPureWhite
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("custom_instructions_save_button")
                ) {
                    Text("Save", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContextFilesManagerModal(
    project: ProjectEntity,
    isUploading: Boolean,
    onDismiss: () -> Unit,
    onAddFiles: () -> Unit,
    onPreviewFile: (ProjectFileEntity) -> Unit,
    onDeleteFile: (ProjectFileEntity) -> Unit
) {
    val context = LocalContext.current
    val files by ProjectsWorkspaceEngine.observeProjectFiles(context, project.id).collectAsState(initial = emptyList())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = IosPureWhite,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFFD1D1D6)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Project Context Files",
                        color = IosPrimaryText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Supported: PDF, TXT, DOCX, MD, CSV, Images",
                        color = IosSecondaryText,
                        fontSize = 12.5.sp
                    )
                }

                Button(
                    onClick = onAddFiles,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = IosPrimaryText,
                        contentColor = IosPureWhite
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isUploading) "Uploading..." else "+ Add Files", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (files.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.InsertDriveFile,
                            contentDescription = null,
                            tint = IosMutedText,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "No context files uploaded yet",
                            color = IosPrimaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Upload documents, notes, spreadsheets or images so Spark can reference them across every conversation in this project.",
                            color = IosSecondaryText,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(files, key = { it.id }) { file ->
                        Surface(
                            onClick = { onPreviewFile(file) },
                            shape = RoundedCornerShape(16.dp),
                            color = IosSecondarySurface,
                            border = BorderStroke(1.dp, IosSubtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = file.fileName,
                                        color = IosPrimaryText,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${file.fileName.substringAfterLast('.', "txt").uppercase(Locale.ROOT)} • ${ProjectsWorkspaceEngine.formatFileSize(file.fileSize)} • Tap to preview extracted content",
                                        color = IosSecondaryText,
                                        fontSize = 12.sp
                                    )
                                }

                                IconButton(onClick = { onDeleteFile(file) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Remove file",
                                        tint = IosDestructiveRed,
                                        modifier = Modifier.size(19.dp)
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

@Composable
private fun ProjectFilePreviewModal(
    file: ProjectFileEntity,
    onDismiss: () -> Unit,
    onDeleteFile: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = IosPureWhite,
            border = BorderStroke(1.dp, IosSubtleBorder),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = file.fileName,
                            color = IosPrimaryText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${file.fileName.substringAfterLast('.', "txt").uppercase(Locale.ROOT)} • ${ProjectsWorkspaceEngine.formatFileSize(file.fileSize)}",
                            color = IosSecondaryText,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = IosPrimaryText)
                    }
                }

                HorizontalDivider(color = IosSubtleBorder, thickness = 0.5.dp)

                Text(
                    text = "AI-READABLE EXTRACTED CONTEXT",
                    color = IosMutedText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.5.sp
                )

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = IosSecondarySurface,
                    border = BorderStroke(1.dp, IosSubtleBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 320.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    ) {
                        Text(
                            text = file.extractedText.ifBlank { "No text content extracted." },
                            color = IosPrimaryText,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(onClick = onDeleteFile) {
                        Text("Remove File", color = IosDestructiveRed, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = IosPrimaryText, contentColor = IosPureWhite)
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AccountMemoryViewerModal(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var accountMemories by remember { mutableStateOf<List<SparkMemory>>(emptyList()) }
    LaunchedEffect(Unit) {
        accountMemories = ProjectsWorkspaceEngine.getPermittedAccountMemories(context)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = IosPureWhite,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFFD1D1D6)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Account Memory",
                        color = IosPrimaryText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Permitted global memories available when 'Use Account Memory' is enabled.",
                        color = IosSecondaryText,
                        fontSize = 12.5.sp
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = IosPrimaryText)
                }
            }

            if (accountMemories.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No global account memories saved yet.",
                        color = IosMutedText,
                        fontSize = 14.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(accountMemories, key = { it.id }) { record ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = IosSecondarySurface,
                            border = BorderStroke(1.dp, IosSubtleBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = record.category,
                                    color = IosMutedText,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = record.content,
                                    color = IosPrimaryText,
                                    fontSize = 13.5.sp,
                                    lineHeight = 18.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectMemoryEditorModal(
    initialMemory: ProjectMemoryEntity?,
    onDismiss: () -> Unit,
    onSave: (title: String, content: String, category: String) -> Unit
) {
    var title by remember(initialMemory) { mutableStateOf("") }
    var content by remember(initialMemory) { mutableStateOf(initialMemory?.memoryContent.orEmpty()) }
    var category by remember(initialMemory) { mutableStateOf(initialMemory?.memoryCategory ?: "Decision") }
    val categories = listOf("Decision", "Goal", "Preference", "Technical")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = IosPureWhite,
        scrimColor = Color.Black.copy(alpha = 0.32f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color(0xFFD1D1D6)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = if (initialMemory == null) "Add Project Memory" else "Edit Project Memory",
                color = IosPrimaryText,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                categories.forEach { cat ->
                    val selected = category == cat
                    Surface(
                        onClick = { category = cat },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) IosPrimaryText else IosSecondarySurface,
                        border = BorderStroke(1.dp, if (selected) IosPrimaryText else IosSubtleBorder)
                    ) {
                        Text(
                            text = cat.replace("_", " "),
                            color = if (selected) IosPureWhite else IosPrimaryText,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                placeholder = { Text("Memory title (e.g., Target Audience, Tech Stack)", color = IosMutedText) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = IosSecondarySurface,
                    unfocusedContainerColor = IosSecondarySurface,
                    focusedBorderColor = IosPrimaryText,
                    unfocusedBorderColor = IosSubtleBorder,
                    focusedTextColor = IosPrimaryText,
                    unfocusedTextColor = IosPrimaryText
                ),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = content,
                onValueChange = { content = it },
                placeholder = { Text("What should Spark remember for this project?", color = IosMutedText) },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = IosSecondarySurface,
                    unfocusedContainerColor = IosSecondarySurface,
                    focusedBorderColor = IosPrimaryText,
                    unfocusedBorderColor = IosSubtleBorder,
                    focusedTextColor = IosPrimaryText,
                    unfocusedTextColor = IosPrimaryText
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, IosSubtleBorder),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Cancel", color = IosPrimaryText)
                }
                Button(
                    onClick = { if (content.isNotBlank()) onSave(title, content, category) },
                    enabled = content.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IosPrimaryText, contentColor = IosPureWhite),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("Save", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun RenameProjectDialog(
    project: ProjectEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(project.name) { mutableStateOf(project.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IosPureWhite,
        titleContentColor = IosPrimaryText,
        shape = RoundedCornerShape(20.dp),
        title = { Text("Rename Project", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = IosSecondarySurface,
                    unfocusedContainerColor = IosSecondarySurface,
                    focusedBorderColor = IosPrimaryText,
                    unfocusedBorderColor = IosSubtleBorder,
                    focusedTextColor = IosPrimaryText,
                    unfocusedTextColor = IosPrimaryText
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = IosSecondaryText) }
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.trim().isNotEmpty()) onConfirm(name.trim()) },
                enabled = name.trim().isNotEmpty()
            ) {
                Text("Save", color = IosPrimaryText, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun EditProjectDescriptionDialog(
    project: ProjectEntity,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var description by remember(project.description) { mutableStateOf(project.description) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IosPureWhite,
        titleContentColor = IosPrimaryText,
        shape = RoundedCornerShape(20.dp),
        title = { Text("Edit Project Description", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                minLines = 3,
                maxLines = 6,
                placeholder = { Text("Describe your goals, plans or what you want to accomplish...", color = IosMutedText) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = IosSecondarySurface,
                    unfocusedContainerColor = IosSecondarySurface,
                    focusedBorderColor = IosPrimaryText,
                    unfocusedBorderColor = IosSubtleBorder,
                    focusedTextColor = IosPrimaryText,
                    unfocusedTextColor = IosPrimaryText
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = IosSecondaryText) }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(description.trim()) }) {
                Text("Save", color = IosPrimaryText, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

@Composable
private fun DeleteProjectConfirmDialog(
    project: ProjectEntity,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IosPureWhite,
        titleContentColor = IosPrimaryText,
        textContentColor = IosSecondaryText,
        shape = RoundedCornerShape(20.dp),
        title = { Text("Delete \"${project.name}\"?", fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "This will permanently delete this project along with its conversations, uploaded context files, and project memory. This action cannot be undone.",
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = IosSecondaryText) }
        },
        confirmButton = {
            TextButton(onClick = onConfirmDelete) {
                Text("Delete Project", color = IosDestructiveRed, fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

// ============================================================================
// SHARED MINIMAL iOS 18 COMPONENTS
// ============================================================================

@Composable
private fun IosSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = IosSecondarySurface,
        border = BorderStroke(1.dp, IosSubtleBorder),
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = "Search",
                tint = IosMutedText,
                modifier = Modifier.size(19.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = IosMutedText,
                        fontSize = 15.sp
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = IosPrimaryText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal
                    ),
                    cursorBrush = SolidColor(IosPrimaryText),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(testTag)
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Clear search",
                        tint = IosMutedText,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingNewPillButton(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = IosPrimaryText,
        shadowElevation = 6.dp,
        modifier = modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                color = IosPureWhite,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.2).sp
            )
        }
    }
}
