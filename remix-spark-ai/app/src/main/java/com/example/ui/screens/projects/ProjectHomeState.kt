package com.example.ui.screens.projects

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.data.local.ProjectEntity
import com.example.data.projects.ProjectsWorkspaceEngine
import com.example.data.projects.SparkProjectSortOrder
import com.example.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine

/** Owned by the main shell, cleared on account changes. Room stays authoritative. */
class ProjectHomeCache {
    internal var latest: ProjectHomeSnapshot? = null
}
internal data class ProjectHomeSnapshot(
    val owner: String, val active: List<ProjectEntity>, val archived: List<ProjectEntity>,
    val pinned: List<ProjectEntity>, val failed: Boolean = false
)

@Composable
internal fun projectHomeSnapshot(
    context: Context, cache: ProjectHomeCache, sort: SparkProjectSortOrder, retry: Int
): ProjectHomeSnapshot? {
    val owner = ProjectsWorkspaceEngine.currentUserId()
    var state by remember(owner) { mutableStateOf(cache.latest?.takeIf { it.owner == owner }) }
    LaunchedEffect(owner, sort, retry) {
        try {
            combine(ProjectsWorkspaceEngine.observeProjects(context, false, sort),
                ProjectsWorkspaceEngine.observeProjects(context, true, sort),
                ProjectsWorkspaceEngine.observePinnedHomeProjects(context)) { active, archived, pinned ->
                ProjectHomeSnapshot(owner, active, archived, pinned)
            }.collect {
                if (owner == ProjectsWorkspaceEngine.currentUserId()) {
                    cache.latest = it
                    state = it
                }
            }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) {
            state = state?.copy(failed = true) ?: ProjectHomeSnapshot(owner, emptyList(), emptyList(), emptyList(), true)
        }
    }
    return state
}

@Composable
internal fun ProjectLoading(failed: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val t = LocalSparkTokens.current
    if (failed) {
        Column(modifier.fillMaxSize().testTag("projects_load_failure"), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Couldn’t load projects", color = t.iosPrimaryText, style = SparkStyle.row)
            TextButton(onClick = onRetry) { Text("Retry", color = t.accentInk) }
        }
    } else Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 24.dp)
        .testTag("projects_loading").semantics { contentDescription = "Loading projects" },
        verticalArrangement = Arrangement.spacedBy(18.dp)) {
        repeat(5) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.size(44.dp).background(t.iosSecondarySurface, RoundedCornerShape(14.dp)))
                Column(Modifier.padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.height(14.dp).fillMaxWidth(if (it % 2 == 0) .68f else .5f)
                        .background(t.iosSecondarySurface, SparkStyle.pill))
                    Spacer(Modifier.height(10.dp).fillMaxWidth(.28f).background(t.iosSecondarySurface, SparkStyle.pill))
                }
            }
        }
    }
}
