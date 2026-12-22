package com.example.ui.screens.projects

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.local.ProjectEntity
import com.example.data.projects.ProjectsWorkspaceEngine
import com.example.data.projects.SparkProjectIconCatalog
import com.example.data.projects.SparkProjectSortOrder
import com.example.data.projects.SparkProjectStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SparkProjectWorkspaceSection(val key: String, val label: String) {
    CHATS("chats", "Chats"),
    KNOWLEDGE("knowledge", "Sources");

    fun routeId(projectId: String): String = "project_workspace/$projectId/$key"

    companion object {
        fun fromKey(key: String?): SparkProjectWorkspaceSection =
            entries.firstOrNull { it.key == key } ?: CHATS
    }
}

sealed class SparkProjectsRoute {
    data object Home : SparkProjectsRoute()
    data object Create : SparkProjectsRoute()
    data class Edit(val projectId: String, val returnToWorkspace: Boolean) : SparkProjectsRoute()
    data class Workspace(
        val projectId: String,
        val section: SparkProjectWorkspaceSection = SparkProjectWorkspaceSection.CHATS
    ) : SparkProjectsRoute()
    data class Settings(val projectId: String) : SparkProjectsRoute()

    val isSubScreen: Boolean
        get() = this !is Home

    fun serialize(): String = when (this) {
        Home -> "home"
        Create -> "create"
        is Edit -> "edit|$projectId|$returnToWorkspace"
        is Workspace -> "workspace|$projectId|${section.key}"
        is Settings -> "settings|$projectId"
    }

    companion object {
        fun deserialize(raw: String?): SparkProjectsRoute {
            if (raw.isNullOrBlank()) return Home
            val parts = raw.split("|")
            return when (parts.firstOrNull()) {
                "create" -> Create
                "edit" -> {
                    val id = parts.getOrNull(1).orEmpty()
                    if (id.isBlank()) Home
                    else Edit(id, parts.getOrNull(2)?.toBooleanStrictOrNull() ?: false)
                }
                "workspace" -> {
                    val id = parts.getOrNull(1).orEmpty()
                    if (id.isBlank()) Home
                    else Workspace(id, SparkProjectWorkspaceSection.fromKey(parts.getOrNull(2)))
                }
                "settings" -> {
                    val id = parts.getOrNull(1).orEmpty()
                    if (id.isBlank()) Home else Settings(id)
                }
                else -> Home
            }
        }
    }
}

@Immutable
object SparkProjectIconHelper {
    fun resolveVector(iconId: String?): ImageVector = SparkProjectIconCatalog.resolve(iconId).icon
}

object SparkProjectTimestampFormatter {
    fun formatRelative(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return "Just now"
        val diff = (nowMs - timestampMs).coerceAtLeast(0L)
        val minutes = diff / 60_000L
        val hours = diff / 3_600_000L
        val days = diff / 86_400_000L
        return when {
            minutes < 1L -> "Just now"
            minutes < 60L -> "${minutes}m ago"
            hours < 24L -> "${hours}h ago"
            days == 1L -> "Yesterday"
            days < 7L -> "${days}d ago"
            else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMs))
        }
    }
}

@Stable
class SparkProjectsNavigationController(
    initialRoute: SparkProjectsRoute = SparkProjectsRoute.Home,
    initialShowArchived: Boolean = false,
    initialSortOrder: SparkProjectSortOrder = SparkProjectSortOrder.RECENTLY_UPDATED,
    initialSearchOpen: Boolean = false,
    initialSearchQuery: String = "",
    private val scope: CoroutineScope
) {
    var currentRoute: SparkProjectsRoute by mutableStateOf(initialRoute)
        private set

    var showArchived: Boolean by mutableStateOf(initialShowArchived)
        private set

    var sortOrder: SparkProjectSortOrder by mutableStateOf(initialSortOrder)
        private set

    var isSearchOpen: Boolean by mutableStateOf(initialSearchOpen)
        private set

    var searchQuery: String by mutableStateOf(initialSearchQuery)
        private set

    var searchResults: List<ProjectEntity>? by mutableStateOf(null)
        private set

    var isSearching: Boolean by mutableStateOf(false)
        private set

    var isMutationInFlight: Boolean by mutableStateOf(false)
        private set

    var statusBannerMessage: String? by mutableStateOf(null)
        private set

    private var searchJob: Job? = null

    fun openHome() {
        currentRoute = SparkProjectsRoute.Home
    }

    fun openCreate() {
        currentRoute = SparkProjectsRoute.Create
    }

    fun openEdit(projectId: String, returnToWorkspace: Boolean) {
        if (projectId.isBlank()) return
        currentRoute = SparkProjectsRoute.Edit(projectId, returnToWorkspace)
    }

    fun openWorkspace(
        projectId: String,
        section: SparkProjectWorkspaceSection = SparkProjectWorkspaceSection.CHATS
    ) {
        if (projectId.isBlank()) {
            currentRoute = SparkProjectsRoute.Home
            return
        }
        currentRoute = SparkProjectsRoute.Workspace(projectId, section)
    }

    fun switchWorkspaceSection(section: SparkProjectWorkspaceSection) {
        val active = currentRoute as? SparkProjectsRoute.Workspace ?: return
        if (active.section != section) {
            currentRoute = active.copy(section = section)
        }
    }

    fun openSettings(projectId: String) {
        if (projectId.isBlank()) return
        currentRoute = SparkProjectsRoute.Settings(projectId)
    }

    /**
     * Pops one logical destination level.
     * Returns true if handled internally, or false if already at Projects Home.
     */
    fun navigateBack(): Boolean {
        return when (val route = currentRoute) {
            SparkProjectsRoute.Home -> {
                if (isSearchOpen) {
                    closeSearch()
                    true
                } else {
                    false
                }
            }
            SparkProjectsRoute.Create -> {
                currentRoute = SparkProjectsRoute.Home
                true
            }
            is SparkProjectsRoute.Edit -> {
                currentRoute = if (route.returnToWorkspace) {
                    SparkProjectsRoute.Workspace(route.projectId)
                } else {
                    SparkProjectsRoute.Home
                }
                true
            }
            is SparkProjectsRoute.Settings -> {
                currentRoute = SparkProjectsRoute.Workspace(route.projectId)
                true
            }
            is SparkProjectsRoute.Workspace -> {
                currentRoute = SparkProjectsRoute.Home
                true
            }
        }
    }

    fun setShowArchivedFilter(archived: Boolean, context: Context) {
        if (showArchived == archived) return
        showArchived = archived
        if (searchQuery.isNotBlank()) {
            triggerDebouncedSearch(context, searchQuery, immediate = true)
        }
    }

    fun setSortOrderSelection(order: SparkProjectSortOrder, context: Context) {
        if (sortOrder == order) return
        sortOrder = order
        if (searchQuery.isNotBlank()) {
            triggerDebouncedSearch(context, searchQuery, immediate = true)
        }
    }

    fun openSearch() {
        isSearchOpen = true
    }

    fun closeSearch() {
        searchJob?.cancel()
        searchJob = null
        isSearchOpen = false
        searchQuery = ""
        searchResults = null
        isSearching = false
    }

    fun onSearchQueryChanged(newQuery: String, context: Context) {
        searchQuery = newQuery
        if (newQuery.isBlank()) {
            searchJob?.cancel()
            searchJob = null
            searchResults = null
            isSearching = false
            return
        }
        triggerDebouncedSearch(context, newQuery, immediate = false)
    }

    private fun triggerDebouncedSearch(context: Context, query: String, immediate: Boolean) {
        searchJob?.cancel()
        val capturedArchived = showArchived
        val capturedSort = sortOrder
        val capturedQuery = query
        searchJob = scope.launch {
            isSearching = true
            if (!immediate) {
                delay(180L)
            }
            val results = ProjectsWorkspaceEngine.searchProjects(
                context = context,
                query = capturedQuery,
                archived = capturedArchived,
                sortOrder = capturedSort
            )
            // Drop stale results if query/filter changed while searching
            if (searchQuery == capturedQuery && showArchived == capturedArchived && sortOrder == capturedSort) {
                searchResults = results
                isSearching = false
            }
        }
    }

    fun refreshSearchIfActive(context: Context) {
        if (searchQuery.isNotBlank()) {
            triggerDebouncedSearch(context, searchQuery, immediate = true)
        }
    }

    fun showMessage(message: String) {
        statusBannerMessage = message
    }

    fun clearMessage() {
        statusBannerMessage = null
    }

    fun createProject(
        context: Context,
        name: String,
        description: String,
        iconName: String,
        onSuccess: (ProjectEntity) -> Unit,
        onError: (String) -> Unit
    ) {
        if (isMutationInFlight) return
        isMutationInFlight = true
        scope.launch {
            try {
                val result = ProjectsWorkspaceEngine.createProject(
                    context = context,
                    name = name,
                    description = description,
                    iconName = iconName
                )
                result.fold(
                    onSuccess = { created ->
                        refreshSearchIfActive(context)
                        onSuccess(created)
                    },
                    onFailure = { err ->
                        onError(err.message ?: "Unable to create project. Please try again.")
                    }
                )
            } finally {
                isMutationInFlight = false
            }
        }
    }

    fun updateProject(
        context: Context,
        projectId: String,
        name: String,
        description: String,
        iconName: String,
        status: SparkProjectStatus?,
        onSuccess: (ProjectEntity) -> Unit,
        onError: (String) -> Unit
    ) {
        if (isMutationInFlight) return
        isMutationInFlight = true
        scope.launch {
            try {
                val result = ProjectsWorkspaceEngine.updateProjectDetails(
                    context = context,
                    projectId = projectId,
                    name = name,
                    description = description,
                    iconName = iconName,
                    status = status
                )
                result.fold(
                    onSuccess = { updated ->
                        refreshSearchIfActive(context)
                        onSuccess(updated)
                    },
                    onFailure = { err ->
                        onError(err.message ?: "Unable to save project changes.")
                    }
                )
            } finally {
                isMutationInFlight = false
            }
        }
    }

    fun togglePinToHome(context: Context, project: ProjectEntity) {
        if (isMutationInFlight) return
        isMutationInFlight = true
        val targetPinned = !project.isPinnedToHome
        scope.launch {
            try {
                val result = ProjectsWorkspaceEngine.setProjectPinnedToHome(
                    context = context,
                    projectId = project.id,
                    pinned = targetPinned
                )
                result.fold(
                    onSuccess = {
                        refreshSearchIfActive(context)
                        showMessage(if (targetPinned) "Added to Home" else "Removed from Home")
                    },
                    onFailure = { err ->
                        showMessage(err.message ?: "Could not update Home shortcut")
                    }
                )
            } finally {
                isMutationInFlight = false
            }
        }
    }

    fun toggleArchive(context: Context, project: ProjectEntity) {
        if (isMutationInFlight) return
        isMutationInFlight = true
        val targetArchived = !project.isArchived
        scope.launch {
            try {
                val ok = ProjectsWorkspaceEngine.setProjectArchived(
                    context = context,
                    projectId = project.id,
                    archived = targetArchived
                )
                if (ok) {
                    refreshSearchIfActive(context)
                    showMessage(if (targetArchived) "Project archived" else "Project restored")
                } else {
                    showMessage("Could not update archive status")
                }
            } finally {
                isMutationInFlight = false
            }
        }
    }

    fun updateStatus(context: Context, projectId: String, status: SparkProjectStatus) {
        if (isMutationInFlight) return
        isMutationInFlight = true
        scope.launch {
            try {
                val result = ProjectsWorkspaceEngine.updateProjectStatus(
                    context = context,
                    projectId = projectId,
                    status = status
                )
                result.fold(
                    onSuccess = {
                        refreshSearchIfActive(context)
                        showMessage("Status set to ${status.displayLabel}")
                    },
                    onFailure = { err ->
                        showMessage(err.message ?: "Could not update status")
                    }
                )
            } finally {
                isMutationInFlight = false
            }
        }
    }

    fun deleteProject(
        context: Context,
        projectId: String,
        onDeleted: () -> Unit = {}
    ) {
        if (isMutationInFlight) return
        isMutationInFlight = true
        scope.launch {
            try {
                val ok = ProjectsWorkspaceEngine.deleteProjectCompletely(context, projectId)
                if (ok) {
                    refreshSearchIfActive(context)
                    if (currentRoute !is SparkProjectsRoute.Home) {
                        currentRoute = SparkProjectsRoute.Home
                    }
                    showMessage("Project deleted")
                    onDeleted()
                } else {
                    showMessage("Could not delete project")
                }
            } finally {
                isMutationInFlight = false
            }
        }
    }

    companion object {
        fun saver(scope: CoroutineScope): Saver<SparkProjectsNavigationController, List<Any>> =
            Saver(
                save = { controller ->
                    listOf(
                        controller.currentRoute.serialize(),
                        controller.showArchived,
                        controller.sortOrder.name,
                        controller.isSearchOpen,
                        controller.searchQuery
                    )
                },
                restore = { saved ->
                    val route = SparkProjectsRoute.deserialize(saved.getOrNull(0) as? String)
                    val archived = saved.getOrNull(1) as? Boolean ?: false
                    val sortName = saved.getOrNull(2) as? String
                    val sort = SparkProjectSortOrder.entries.firstOrNull { it.name == sortName }
                        ?: SparkProjectSortOrder.RECENTLY_UPDATED
                    val searchOpen = saved.getOrNull(3) as? Boolean ?: false
                    val query = saved.getOrNull(4) as? String ?: ""
                    SparkProjectsNavigationController(
                        initialRoute = route,
                        initialShowArchived = archived,
                        initialSortOrder = sort,
                        initialSearchOpen = searchOpen,
                        initialSearchQuery = query,
                        scope = scope
                    )
                }
            )
    }
}

@Composable
fun rememberSparkProjectsNavigationController(
    initialRoute: SparkProjectsRoute = SparkProjectsRoute.Home
): SparkProjectsNavigationController {
    val scope = rememberCoroutineScope()
    val saver = remember(scope) { SparkProjectsNavigationController.saver(scope) }
    return rememberSaveable(saver = saver) {
        SparkProjectsNavigationController(
            initialRoute = initialRoute,
            scope = scope
        )
    }
}
