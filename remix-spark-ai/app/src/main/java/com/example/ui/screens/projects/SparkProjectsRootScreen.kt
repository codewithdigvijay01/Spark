package com.example.ui.screens.projects

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectEntity
import com.example.data.projects.ProjectsWorkspaceEngine
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.theme.InterFont
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf

@Composable
fun SparkProjectsRootScreen(
    bottomNavClearanceDp: Dp = 80.dp,
    cache: ProjectHomeCache = remember { ProjectHomeCache() },
    requestedProjectId: String? = null,
    requestedProjectNonce: Int = 0,
    onRequestedProjectConsumed: () -> Unit = {},
    onOpenSidebar: (() -> Unit)? = null,
    onSubScreenVisibilityChanged: (Boolean) -> Unit = {},
    onStartNewProjectChat: (ProjectEntity) -> Unit,
    onOpenExistingProjectChat: (ProjectEntity, String) -> Unit
) {
    val context = LocalContext.current
    val isDark = com.example.ui.theme.LocalSparkTokens.current.isDark
    val palette = remember(isDark) { SparkChatSurfacePalette.forTheme(isDark) }
    val controller = rememberSparkProjectsNavigationController()

    // Handle external requests to open a specific project (e.g., from Home pinned shortcut or Sidebar)
    LaunchedEffect(requestedProjectId, requestedProjectNonce) {
        val targetId = requestedProjectId
        if (!targetId.isNullOrBlank()) {
            controller.openWorkspace(targetId)
            onRequestedProjectConsumed()
        }
    }

    // Inform MainScreen when Projects is in a full-area sub-screen so Phase 1 bottom nav adapts cleanly
    val isSubScreen = controller.currentRoute.isSubScreen
    LaunchedEffect(isSubScreen) {
        onSubScreenVisibilityChanged(isSubScreen)
    }

    // Intercept system back cleanly when inside Projects sub-screens or open search
    BackHandler(enabled = controller.currentRoute.isSubScreen || controller.isSearchOpen) {
        controller.navigateBack()
    }

    // Auto-dismiss transient status toast
    val statusMsg = controller.statusBannerMessage
    LaunchedEffect(statusMsg) {
        if (statusMsg != null) {
            delay(2200L)
            controller.clearMessage()
        }
    }

    var retry by remember { mutableStateOf(0) }
    val home = projectHomeSnapshot(context, cache, controller.sortOrder, retry)
    val activeProjects = home?.active.orEmpty()
    val archivedProjects = home?.archived.orEmpty()
    val pinnedProjects = home?.pinned.orEmpty()
    val owner = ProjectsWorkspaceEngine.currentUserId()

    // Active project observation for Workspace / Edit / Settings
    val activeProjectId: String? = when (val r = controller.currentRoute) {
        is SparkProjectsRoute.Workspace -> r.projectId
        is SparkProjectsRoute.Edit -> r.projectId
        is SparkProjectsRoute.Settings -> r.projectId
        else -> null
    }

    val known = if (activeProjectId == null) null else activeProjects.firstOrNull { it.id == activeProjectId }
        ?: archivedProjects.firstOrNull { it.id == activeProjectId }
    var activeProject by remember(owner, activeProjectId) { mutableStateOf(known) }
    var isProjectLookupCompleted by remember(owner, activeProjectId) { mutableStateOf(known != null) }
    var lookupError by remember(owner, activeProjectId) { mutableStateOf(false) }
    LaunchedEffect(owner, activeProjectId, retry) {
        if (activeProjectId != null) {
            lookupError = false
            try {
                ProjectsWorkspaceEngine.observeProjectById(context, activeProjectId).collect {
                    activeProject = it
                    isProjectLookupCompleted = true
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { lookupError = true }
        }
    }

    val activeChatsFlow = remember(context, activeProjectId, owner, retry) {
        if (activeProjectId.isNullOrBlank()) flowOf(emptyList())
        else ProjectsWorkspaceEngine.observeProjectChats(context, activeProjectId)
    }
    val activeFilesFlow = remember(context, activeProjectId, owner, retry) {
        if (activeProjectId.isNullOrBlank()) flowOf(emptyList())
        else ProjectsWorkspaceEngine.observeProjectFiles(context, activeProjectId)
    }
    val activeProjectChats by activeChatsFlow.collectAsState(initial = emptyList())
    val activeProjectFiles by activeFilesFlow.collectAsState(initial = emptyList())

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvasBackground)
    ) {
        if (activeProjectId != null && (lookupError || activeProject == null && !isProjectLookupCompleted)) {
            ProjectLoading(lookupError, { retry++ }, Modifier.padding(top = 58.dp))
        } else when (val route = controller.currentRoute) {
            SparkProjectsRoute.Home -> {
                SparkProjectsHomeScreen(
                    loading = home == null,
                    failed = home?.failed == true,
                    onRetry = { retry++ },
                    activeProjects = activeProjects,
                    archivedProjects = archivedProjects,
                    pinnedProjects = pinnedProjects,
                    showArchived = controller.showArchived,
                    sortOrder = controller.sortOrder,
                    isSearchOpen = controller.isSearchOpen,
                    searchQuery = controller.searchQuery,
                    searchResults = controller.searchResults,
                    isSearching = controller.isSearching,
                    bottomNavClearanceDp = bottomNavClearanceDp,
                    onOpenSidebar = onOpenSidebar,
                    onCreateProjectClick = { controller.openCreate() },
                    onOpenProject = { project -> controller.openWorkspace(project.id) },
                    onEditProject = { project -> controller.openEdit(project.id, returnToWorkspace = false) },
                    onTogglePinToHome = { project -> controller.togglePinToHome(context, project) },
                    onToggleArchive = { project -> controller.toggleArchive(context, project) },
                    onDeleteProject = { project -> controller.deleteProject(context, project.id) },
                    onToggleSearch = { controller.openSearch() },
                    onCloseSearch = { controller.closeSearch() },
                    onSearchQueryChange = { q -> controller.onSearchQueryChanged(q, context) },
                    onSelectArchivedFilter = { archived -> controller.setShowArchivedFilter(archived, context) },
                    onSelectSortOrder = { order -> controller.setSortOrderSelection(order, context) }
                )
            }

            SparkProjectsRoute.Create -> {
                SparkProjectFormScreen(
                    existingProject = null,
                    isSubmitting = controller.isMutationInFlight,
                    onBack = { controller.navigateBack() },
                    onSubmit = { name, description, iconId, _, onError ->
                        controller.createProject(
                            context = context,
                            name = name,
                            description = description,
                            iconName = iconId,
                            onSuccess = { created ->
                                // Navigate ONLY after real persistence succeeds
                                controller.openWorkspace(created.id)
                            },
                            onError = onError
                        )
                    }
                )
            }

            is SparkProjectsRoute.Edit -> {
                val target = activeProject
                if (target == null && isProjectLookupCompleted) {
                    SparkProjectUnavailableScreen(
                        palette = palette,
                        onBackToProjects = { controller.openHome() }
                    )
                } else if (target != null) {
                    SparkProjectFormScreen(
                        existingProject = target,
                        isSubmitting = controller.isMutationInFlight,
                        onBack = { controller.navigateBack() },
                        onSubmit = { name, description, iconId, status, onError ->
                            controller.updateProject(
                                context = context,
                                projectId = target.id,
                                name = name,
                                description = description,
                                iconName = iconId,
                                status = status,
                                onSuccess = { updated ->
                                    controller.showMessage("Project updated")
                                    if (route.returnToWorkspace) {
                                        controller.openWorkspace(updated.id)
                                    } else {
                                        controller.openHome()
                                    }
                                },
                                onError = onError
                            )
                        }
                    )
                }
            }

            is SparkProjectsRoute.Workspace -> {
                SparkProjectWorkspaceScreen(
                    project = activeProject,
                    isProjectLoaded = isProjectLookupCompleted,
                    selectedSection = route.section,
                    projectChats = activeProjectChats,
                    projectFiles = activeProjectFiles,
                    onBack = { controller.openHome() },
                    onSelectSection = { section -> controller.switchWorkspaceSection(section) },
                    onStartNewProjectChat = onStartNewProjectChat,
                    onOpenExistingProjectChat = onOpenExistingProjectChat,
                    onOpenSettings = { project -> controller.openSettings(project.id) },
                    onEditProject = { project -> controller.openEdit(project.id, returnToWorkspace = true) },
                    onTogglePinToHome = { project -> controller.togglePinToHome(context, project) },
                    onToggleArchive = { project -> controller.toggleArchive(context, project) },
                    onDeleteProject = { project -> controller.deleteProject(context, project.id) }
                )
            }

            is SparkProjectsRoute.Settings -> {
                SparkProjectSettingsScreen(
                    project = activeProject,
                    isProjectLoaded = isProjectLookupCompleted,
                    onBack = { controller.navigateBack() },
                    onEditDetails = { project -> controller.openEdit(project.id, returnToWorkspace = true) },
                    onUpdateStatus = { project, status ->
                        controller.updateStatus(context, project.id, status)
                    },
                    onTogglePinToHome = { project -> controller.togglePinToHome(context, project) },
                    onToggleArchive = { project -> controller.toggleArchive(context, project) },
                    onDeleteProject = { project -> controller.deleteProject(context, project.id) }
                )
            }
        }

        // Restrained feedback pill
        AnimatedVisibility(
            visible = statusMsg != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (isSubScreen) 20.dp else bottomNavClearanceDp + 14.dp)
        ) {
            if (statusMsg != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.sendButtonBg)
                        .border(0.5.dp, palette.hairlineBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("projects_status_toast")
                ) {
                    Text(
                        text = statusMsg,
                        fontFamily = InterFont,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = palette.sendButtonContent
                    )
                }
            }
        }
    }
}
