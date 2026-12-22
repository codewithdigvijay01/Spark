package com.example.ui.screens.projects

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ProjectEntity
import com.example.ui.components.SparkChatSurfacePalette
import com.example.ui.theme.InterFont

/**
 * Restrained Home shortcut strip for projects explicitly pinned to Home.
 * Reads strictly from the persistent Room single source of truth via ProjectsWorkspaceEngine.
 * Renders nothing when no active project is pinned.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SparkHomePinnedProjectsStrip(
    pinnedProjects: List<ProjectEntity>,
    isDark: Boolean,
    onOpenProject: (ProjectEntity) -> Unit,
    onRemoveFromHome: (ProjectEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    if (pinnedProjects.isEmpty()) return

    val palette = remember(isDark) { SparkChatSurfacePalette.forTheme(isDark) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("home_pinned_projects_strip"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Pinned projects",
            fontFamily = InterFont,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = palette.secondaryText
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            pinnedProjects.forEach { project ->
                SparkHomePinnedProjectChip(
                    project = project,
                    palette = palette,
                    onOpen = { onOpenProject(project) },
                    onUnpin = { onRemoveFromHome(project) }
                )
            }
        }
    }
}

@Composable
private fun SparkHomePinnedProjectChip(
    project: ProjectEntity,
    palette: SparkChatSurfacePalette,
    onOpen: () -> Unit,
    onUnpin: () -> Unit
) {
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 38.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.composerSurface)
            .border(0.75.dp, palette.hairlineBorder, RoundedCornerShape(12.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = 38.dp)
                .clickable(onClick = onOpen)
                .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
                .semantics {
                    role = Role.Button
                    contentDescription = "Open pinned project ${project.name}"
                }
                .testTag("home_pinned_project_${project.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = SparkProjectIconHelper.resolveVector(project.iconName),
                contentDescription = null,
                tint = palette.iconMuted,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = project.name,
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = palette.primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 132.dp)
            )
        }
        Box(
            modifier = Modifier
                .padding(end = 4.dp)
                .size(28.dp)
                .clip(CircleShape)
                .clickable(onClick = onUnpin)
                .semantics {
                    role = Role.Button
                    contentDescription = "Remove ${project.name} from Home"
                }
                .testTag("home_unpin_project_${project.id}"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = null,
                tint = palette.secondaryText,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}
