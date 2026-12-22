package com.example.data.projects

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectFileEntity
import com.example.data.local.ProjectMemoryEntity
import kotlinx.coroutines.flow.Flow

/**
 * Phase 3.1 validation limits shared identically across Create/Edit UI, Repository, and Firestore rules.
 */
object SparkProjectValidation {
    const val MAX_NAME_LENGTH = 60
    const val MAX_DESCRIPTION_LENGTH = 280
    const val MAX_ICON_ID_LENGTH = 32
    const val CURRENT_SCHEMA_VERSION = 2

    fun validateName(raw: String): String? {
        val trimmed = raw.trim()
        return when {
            trimmed.isEmpty() -> "Enter a project name"
            trimmed.length > MAX_NAME_LENGTH -> "Keep the project name under $MAX_NAME_LENGTH characters"
            else -> null
        }
    }

    fun validateDescription(raw: String): String? {
        val trimmed = raw.trim()
        return if (trimmed.length > MAX_DESCRIPTION_LENGTH) {
            "Keep the description under $MAX_DESCRIPTION_LENGTH characters"
        } else {
            null
        }
    }
}

/**
 * Persistent lifecycle status for a Spark Project.
 */
enum class SparkProjectStatus(
    val storageKey: String,
    val displayLabel: String
) {
    ACTIVE("ACTIVE", "Active"),
    ON_HOLD("ON_HOLD", "On Hold"),
    COMPLETED("COMPLETED", "Completed");

    companion object {
        fun fromStorage(raw: String?): SparkProjectStatus =
            entries.firstOrNull { it.storageKey.equals(raw?.trim(), ignoreCase = true) } ?: ACTIVE
    }
}

/**
 * Sorting options exposed on Projects Home.
 */
enum class SparkProjectSortOrder(val displayLabel: String) {
    RECENTLY_UPDATED("Recently Updated"),
    NAME_ASC("Name")
}

/**
 * Minimal curated Spark Project icon catalog.
 * Uses clean outlined vector identifiers consistent with Spark Navigation & Chat icons.
 */
@Immutable
data class SparkProjectIconOption(
    val id: String,
    val label: String,
    val icon: ImageVector
)

object SparkProjectIconCatalog {
    val options: List<SparkProjectIconOption> = listOf(
        SparkProjectIconOption("folder", "Workspace", Icons.Outlined.Folder),
        SparkProjectIconOption("code", "Code", Icons.Outlined.Code),
        SparkProjectIconOption("book", "Research", Icons.Outlined.Book),
        SparkProjectIconOption("lightbulb", "Ideas", Icons.Outlined.Lightbulb),
        SparkProjectIconOption("layers", "Product", Icons.Outlined.Layers),
        SparkProjectIconOption("briefcase", "Work", Icons.Outlined.WorkOutline),
        SparkProjectIconOption("compass", "Strategy", Icons.Outlined.Explore),
        SparkProjectIconOption("sparkles", "Creative", Icons.Outlined.AutoAwesome)
    )

    fun resolve(iconId: String?): SparkProjectIconOption {
        val key = iconId?.trim()?.lowercase().orEmpty()
        return options.firstOrNull { it.id == key } ?: options.first()
    }

    fun sanitizeId(iconId: String?): String = resolve(iconId).id
}

// ============================================================================
// EXTENSIBLE PHASE 3.2+ PROJECT ARCHITECTURE BOUNDARIES
// Stable projectId + ownerId contracts so later phases plug directly into
// the Phase 3.1 Workspace & Settings foundation without rewriting storage or UI.
// ============================================================================

/**
 * Boundary for Phase 3.2 project-scoped conversation management.
 */
interface ProjectChatRepository {
    fun observeChats(context: Context, projectId: String): Flow<List<ProjectChatSummary>>
    suspend fun linkChat(
        context: Context,
        projectId: String,
        chatId: String,
        titleSnapshot: String,
        lastMessagePreview: String
    )
    suspend fun archiveChat(context: Context, projectId: String, chatId: String)
    suspend fun deleteChat(context: Context, projectId: String, chatId: String)
}

/**
 * Boundary for Phase 3.2 project knowledge files, chunking, and retrieval.
 */
interface ProjectKnowledgeRepository {
    fun observeFiles(context: Context, projectId: String): Flow<List<ProjectFileEntity>>
    suspend fun deleteFile(context: Context, projectId: String, fileId: String)
}

/**
 * Boundary for Phase 3.2+ dedicated project system instructions management.
 */
interface ProjectInstructionRepository {
    suspend fun getInstructions(context: Context, projectId: String): String
    suspend fun saveInstructions(context: Context, projectId: String, instructions: String): Result<Unit>
}

/**
 * Boundary for Phase 3.2+ project-isolated persistent memory management.
 */
interface ProjectMemoryRepository {
    fun observeMemories(context: Context, projectId: String): Flow<List<ProjectMemoryEntity>>
    suspend fun clearProjectMemory(context: Context, projectId: String): Result<Unit>
}

/**
 * Boundary for assembling project-scoped context blocks during AI generation.
 */
interface ProjectContextService {
    suspend fun buildContextBlock(
        context: Context,
        project: ProjectEntity,
        userPrompt: String
    ): String
}

/**
 * Boundary for Phase 3.2+ per-project model & reasoning preferences stored in [ProjectEntity.preferencesJson].
 */
@Immutable
data class ProjectModelPreferenceConfig(
    val preferredModelId: String? = null,
    val reasoningIntensity: String? = null,
    val webSearchDefault: Boolean? = null
)

interface ProjectModelPreferences {
    suspend fun readPreferences(context: Context, projectId: String): ProjectModelPreferenceConfig
    suspend fun savePreferences(
        context: Context,
        projectId: String,
        config: ProjectModelPreferenceConfig
    ): Result<Unit>
}

/**
 * Boundary for Phase 3.3+ project-scoped tasks & milestones.
 */
@Immutable
data class ProjectTaskReference(
    val taskId: String,
    val projectId: String,
    val title: String,
    val status: String,
    val updatedAt: Long
)

interface ProjectTaskRepository {
    fun observeTasks(context: Context, projectId: String): Flow<List<ProjectTaskReference>>
}

/**
 * Boundary for Phase 3.3+ multi-agent / workflow coordination scoped to a stable project ID.
 */
@Immutable
data class ProjectCoordinatorSnapshot(
    val projectId: String,
    val activeRunCount: Int = 0,
    val lastSummary: String = ""
)

interface ProjectCoordinatorRepository {
    fun observeCoordinatorState(context: Context, projectId: String): Flow<ProjectCoordinatorSnapshot>
}
