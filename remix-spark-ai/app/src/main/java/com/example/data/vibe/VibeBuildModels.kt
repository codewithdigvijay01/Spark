package com.example.data.vibe

import androidx.compose.runtime.Immutable
import java.util.UUID

enum class VibePlanStepStatus {
    PENDING,
    ACTIVE,
    DONE,
    FAILED
}

@Immutable
data class VibePlanStep(
    val id: String,
    val title: String,
    val status: VibePlanStepStatus = VibePlanStepStatus.PENDING,
    val detail: String = ""
)

enum class VibeTimelineEventKind {
    THINKING_TEXT,
    FILE_CREATED,
    FILE_EDITED,
    FILE_DELETED,
    PACKAGE_INSTALLED,
    PREVIEW_STARTED,
    CONSOLE_REPORT,
    AUTO_FIX,
    SPEC_COVERAGE,
    GUARDIAN_CHECK,
    CHECKPOINT_SAVED,
    ERROR
}

@Immutable
data class VibeTimelineEvent(
    val id: String = UUID.randomUUID().toString(),
    val kind: VibeTimelineEventKind,
    val title: String,
    val detail: String = "",
    val filePath: String? = null,
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val diffLines: List<String> = emptyList(),
    val checkpointId: String? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class VibeFileChangeItem(
    val path: String,
    val action: String, // "Created" | "Edited" | "Deleted"
    val addedLines: Int,
    val removedLines: Int,
    val diffLines: List<String> = emptyList()
)

@Immutable
data class VibeBuildSummary(
    val projectName: String,
    val bullets: List<String>,
    val changedFiles: List<VibeFileChangeItem>,
    val isPythonProject: Boolean = false
)

@Immutable
data class VibeCheckpointItem(
    val checkpointId: String,
    val projectId: String,
    val label: String,
    val version: Int,
    val filesChangedCount: Int,
    val addedLines: Int,
    val removedLines: Int,
    val summary: String,
    val filesSnapshot: Map<String, String>,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class VibeClarifyingQuestion(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val question: String,
    val options: List<String>
)

@Immutable
data class VibeBuildTurnUi(
    val turnId: String = UUID.randomUUID().toString(),
    val userPrompt: String = "",
    val narrationLines: List<String> = emptyList(),
    val planSteps: List<VibePlanStep> = emptyList(),
    val timelineEvents: List<VibeTimelineEvent> = emptyList(),
    val summary: VibeBuildSummary? = null,
    val isRunning: Boolean = false,
    val isPlanCollapsed: Boolean = false,
    val startedAtMs: Long = System.currentTimeMillis(),
    val finishedAtMs: Long? = null,
    val statusLine: String? = null,
    val runtimeTier: VibeRuntimeTier = VibeRuntimeTier.TIER1_LOCAL
)

@Immutable
data class VibeBuildWorkspaceProject(
    val projectId: String,
    val name: String,
    val description: String = "",
    val stack: VibeStackKind = VibeStackKind.HTML_CSS_JS,
    val version: Int = 1,
    val files: Map<String, String> = emptyMap(),
    val dependencies: List<VibeDependency> = emptyList(),
    val checkpoints: List<VibeCheckpointItem> = emptyList(),
    val planSteps: List<VibePlanStep> = emptyList(),
    val timelineEvents: List<VibeTimelineEvent> = emptyList(),
    val buildSummary: VibeBuildSummary? = null,
    val isCompleted: Boolean = false,
    val runtimeTier: VibeRuntimeTier = VibeRuntimeTier.TIER1_LOCAL,
    val updatedAtMs: Long = System.currentTimeMillis()
)
