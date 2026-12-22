package com.example.data.builder

import android.net.Uri
import androidx.compose.runtime.Immutable
import java.util.UUID

/**
 * Top status pill states for Spark Builder (PART B):
 * Follows the run state: Idle, Planning, Writing, Installing, Building, Ready, Error.
 */
enum class BuilderTopStatus(val label: String) {
    IDLE("Idle"),
    PLANNING("Planning"),
    WRITING("Writing"),
    INSTALLING("Installing"),
    BUILDING("Building"),
    READY("Ready"),
    ERROR("Error")
}

/**
 * PART A & C: Model tier selection [fast | balanced | pro]
 */
enum class BuilderModelTier(
    val id: String,
    val title: String,
    val description: String,
    val qualityDots: Int,
    val speedDots: Int,
    val defaultEtaSeconds: Int
) {
    FAST(
        id = "fast",
        title = "Fast",
        description = "Instant edits, rapid layout scaffolding & quick tweaks",
        qualityDots = 3,
        speedDots = 5,
        defaultEtaSeconds = 12
    ),
    BALANCED(
        id = "balanced",
        title = "Balanced",
        description = "Smart multi-file architecture with fast iteration",
        qualityDots = 4,
        speedDots = 4,
        defaultEtaSeconds = 25
    ),
    PRO(
        id = "pro",
        title = "Pro",
        description = "Deep system design, complex state & pixel-perfect polish",
        qualityDots = 5,
        speedDots = 3,
        defaultEtaSeconds = 45
    );

    companion object {
        fun fromId(id: String?): BuilderModelTier =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: PRO
    }
}

/**
 * PART A & C: Thinking level [off | low | high]
 */
enum class BuilderThinkingLevel(
    val id: String,
    val label: String,
    val subtitle: String,
    val etaMultiplier: Float
) {
    OFF(
        id = "off",
        label = "Off",
        subtitle = "Direct code generation",
        etaMultiplier = 0.85f
    ),
    LOW(
        id = "low",
        label = "Low",
        subtitle = "Brief architectural check",
        etaMultiplier = 1.0f
    ),
    HIGH(
        id = "high",
        label = "High",
        subtitle = "Deep component & type reasoning",
        etaMultiplier = 1.15f
    );

    companion object {
        fun fromId(id: String?): BuilderThinkingLevel =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: HIGH
    }
}

/**
 * PART C: Style (vibe) selection for the project & query box.
 */
enum class BuilderStyleVibe(
    val id: String,
    val label: String,
    val tagline: String,
    val primaryHex: Long,
    val secondaryHex: Long,
    val surfaceHex: Long
) {
    MINIMAL(
        id = "minimal",
        label = "Minimal",
        tagline = "Crisp whitespace, Swiss grid, subtle borders",
        primaryHex = 0xFF0F172A,
        secondaryHex = 0xFF64748B,
        surfaceHex = 0xFFF8FAFC
    ),
    GLASS(
        id = "glass",
        label = "Glass",
        tagline = "Translucent frost, soft depth & luminous borders",
        primaryHex = 0xFF3B82F6,
        secondaryHex = 0xFF8B5CF6,
        surfaceHex = 0xFFEFF6FF
    ),
    EDITORIAL(
        id = "editorial",
        label = "Editorial",
        tagline = "High-contrast serif display & magazine rhythm",
        primaryHex = 0xFF1E293B,
        secondaryHex = 0xFFD97706,
        surfaceHex = 0xFFFEF3C7
    ),
    PLAYFUL(
        id = "playful",
        label = "Playful",
        tagline = "Bouncy micro-interactions, warm gradients & pills",
        primaryHex = 0xFFEC4899,
        secondaryHex = 0xFF8B5CF6,
        surfaceHex = 0xFFFDF2F8
    ),
    DARK(
        id = "dark",
        label = "Dark",
        tagline = "Obsidian canvas, neon accents & sleek cards",
        primaryHex = 0xFF38BDF8,
        secondaryHex = 0xFF6366F1,
        surfaceHex = 0xFF0F172A
    );

    companion object {
        fun fromId(id: String?): BuilderStyleVibe =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: GLASS
    }
}

/**
 * File operation type for FileStarted / FileCompleted events (PART A & B).
 */
enum class BuilderFileOp(val chipLabel: String) {
    CREATED("Created"),
    EDITED("Edited"),
    DELETED("Deleted")
}

/**
 * Slash command items triggered when typing "/" in the Query Box (PART C).
 */
enum class BuilderSlashCommand(
    val command: String,
    val title: String,
    val description: String
) {
    PLAN(
        command = "/plan",
        title = "Plan architecture first",
        description = "Generate a detailed step-by-step plan before editing files"
    ),
    FIX(
        command = "/fix",
        title = "Fix TypeScript & layout errors",
        description = "Inspect compiler diagnostics and resolve broken imports or types"
    ),
    EXPLAIN(
        command = "/explain",
        title = "Explain project structure",
        description = "Walk through the components, state flow, and Tailwind setup"
    ),
    UNDO(
        command = "/undo",
        title = "Undo to previous checkpoint",
        description = "Restore files from the last saved build checkpoint"
    )
}

/**
 * Usage quota returned from GET /v1/usage (PART C).
 */
@Immutable
data class BuilderUsageQuota(
    val proRemainingToday: Int = 3,
    val proDailyLimit: Int = 5,
    val balancedRemainingToday: Int = 25,
    val fastUnlimited: Boolean = true
) {
    val statusLine: String
        get() = "Pro: $proRemainingToday left today"
}

/**
 * Per-project persisted agent settings (DataStore) (PART C).
 */
@Immutable
data class ProjectAgentConfig(
    val model: BuilderModelTier = BuilderModelTier.PRO,
    val thinking: BuilderThinkingLevel = BuilderThinkingLevel.HIGH,
    val planFirst: Boolean = true,
    val parallel: Boolean = true,
    val autoFix: Boolean = true,
    val style: BuilderStyleVibe = BuilderStyleVibe.GLASS,
    val simulateBuildErrorOnce: Boolean = false
) {
    val badgeText: String
        get() = if (thinking == BuilderThinkingLevel.OFF) {
            model.title
        } else {
            "${model.title} - ${thinking.label}"
        }
}

/**
 * PART D: Project Environment Variable model (values masked with eye toggle, never logged).
 */
@Immutable
data class ProjectEnvVar(
    val id: String = UUID.randomUUID().toString(),
    val key: String,
    val value: String,
    val isMasked: Boolean = true
)

/**
 * PART B & C: Inline diff line representation for code viewer and versions diff.
 */
enum class DiffLineType {
    UNCHANGED,
    ADDED,
    DELETED
}

@Immutable
data class DiffLine(
    val type: DiffLineType,
    val text: String,
    val oldLineNumber: Int? = null,
    val newLineNumber: Int? = null
)

/**
 * PART F: Run kind [BUILD | FIX | EDIT]
 */
enum class BuilderRunKind(val id: String) {
    BUILD("build"),
    FIX("fix"),
    EDIT("edit")
}

/**
 * PART E: Preview issue kind and severity
 */
enum class PreviewIssueKind(val label: String) {
    BUILD("Build"),
    RUNTIME("Runtime"),
    PROMISE("Promise"),
    RESOURCE("Resource"),
    NETWORK("Network"),
    BLANK_PAGE("Blank page"),
    OVERFLOW("Overflow"),
    HTTP("HTTP"),
    SSL("SSL")
}

enum class PreviewIssueSeverity {
    WARNING,
    ERROR
}

/**
 * PART E: Normalized PreviewIssue(kind, severity, message, file, line, count, firstSeen, signature, isOwnCode)
 * Deduplicated by signature, keeps count, capped at 20 issues per minute.
 */
@Immutable
data class PreviewIssue(
    val kind: PreviewIssueKind,
    val severity: PreviewIssueSeverity,
    val message: String,
    val file: String,
    val line: Int,
    val count: Int = 1,
    val firstSeen: Long = System.currentTimeMillis(),
    val signature: String = "${kind.name}:${file}:${line}:${message.take(80)}",
    val isOwnCode: Boolean = true,
    val stack: String = ""
) {
    val shortLocation: String
        get() {
            val shortFile = file.substringAfterLast('/').ifBlank { "App.tsx" }
            return if (line > 0) "$shortFile:$line" else shortFile
        }

    val shortMessage: String
        get() = message
            .lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.replace(Regex("^(Uncaught\\s+|Error:\\s*)", RegexOption.IGNORE_CASE), "")
            ?.take(48)
            ?: "Runtime issue in $shortLocation"
}

/**
 * PART E: Console entry for the Console drawer tab
 */
@Immutable
data class PreviewConsoleEntry(
    val id: String = UUID.randomUUID().toString(),
    val level: String, // "log" | "info" | "warn" | "error"
    val message: String,
    val file: String = "",
    val line: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * PART E: Network entry for the Console drawer Network tab
 */
@Immutable
data class PreviewNetworkEntry(
    val id: String = UUID.randomUUID().toString(),
    val method: String,
    val url: String,
    val status: Int,
    val durationMs: Long,
    val ok: Boolean,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * PART E: Health report after every build (6-point smoke test)
 */
@Immutable
data class PreviewHealthReport(
    val pageLoaded: Boolean = false,
    val bodyNotEmpty: Boolean = false,
    val noRuntimeOrBuildErrors: Boolean = true,
    val noFailedPreviewHostRequests: Boolean = true,
    val noSidewaysOverflow: Boolean = true,
    val noBrokenImages: Boolean = true,
    val overflowPx: Int = 0,
    val overflowSelector: String = "",
    val brokenImagesCount: Int = 0,
    val textLength: Int = 0,
    val evaluatedAtMs: Long = 0L
) {
    val allPassed: Boolean
        get() = pageLoaded &&
            bodyNotEmpty &&
            noRuntimeOrBuildErrors &&
            noFailedPreviewHostRequests &&
            noSidewaysOverflow &&
            noBrokenImages

    val failedCount: Int
        get() = listOf(
            pageLoaded,
            bodyNotEmpty,
            noRuntimeOrBuildErrors,
            noFailedPreviewHostRequests,
            noSidewaysOverflow,
            noBrokenImages
        ).count { !it }
}

/**
 * PART G: Picked DOM element from Tap-to-Edit in preview-agent.js
 */
@Immutable
data class PickedDomElement(
    val tag: String,
    val text: String,
    val rectX: Int = 0,
    val rectY: Int = 0,
    val rectW: Int = 0,
    val rectH: Int = 0,
    val source: String = "src/components/Hero.tsx:34"
) {
    val filePath: String
        get() = source.substringBefore(':').trimStart('/').ifBlank { "src/components/Hero.tsx" }

    val lineNumber: Int
        get() = source.substringAfter(':', "34").toIntOrNull() ?: 34

    val shortFileAndLine: String
        get() = "${filePath.substringAfterLast('/')}:$lineNumber"

    val chipLabel: String
        get() {
            val cleanText = text.trim().take(20)
            return if (cleanText.isNotEmpty()) {
                "<$tag> \"$cleanText\" - $shortFileAndLine"
            } else {
                "<$tag> - $shortFileAndLine"
            }
        }
}

/**
 * PART H: Publish & Share models
 */
enum class PublishVisibility(val id: String, val label: String, val subtitle: String) {
    PUBLIC("public", "Public", "Anyone with the link or search can view"),
    UNLISTED("unlisted", "Unlisted", "Only people with the exact link can view")
}

@Immutable
data class PublishResult(
    val projectId: String,
    val url: String,
    val visibility: PublishVisibility,
    val publishedAtMs: Long = System.currentTimeMillis()
)

/**
 * PART B: Spark Dock snap edge & persisted position
 */
enum class DockSnapEdge(val id: String) {
    LEFT("left"),
    RIGHT("right"),
    BOTTOM("bottom");

    companion object {
        fun fromId(id: String?): DockSnapEdge =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: BOTTOM
    }
}

@Immutable
data class DockPositionPref(
    val edge: DockSnapEdge = DockSnapEdge.BOTTOM,
    val fractionAlongEdge: Float = 0.5f
)

/**
 * PART A & PART F: RunRequest contract.
 * RunRequest(prompt, attachments, mode, stack, model[fast|balanced|pro],
 * thinking[off|low|high], planFirst, parallel, autoFix, style, contextFiles, parentCheckpoint)
 * Extended in PART F with:
 * - kind[build|fix|edit]
 * - errors: List<PreviewIssue>
 * - consoleTail: List<String> (last 30 lines)
 * - screenshotBase64: String? (optional, downscaled JPEG under 800px, only for blank or overflow)
 * - attempt: Int
 * - pickedElement: PickedDomElement?
 */
@Immutable
data class RunRequest(
    val prompt: String,
    val attachments: List<Uri> = emptyList(),
    val mode: BuilderMode = BuilderMode.WEB,
    val stack: BuilderStack = BuilderStack.REACT_VITE_TS,
    val model: BuilderModelTier = BuilderModelTier.PRO,
    val thinking: BuilderThinkingLevel = BuilderThinkingLevel.HIGH,
    val planFirst: Boolean = true,
    val parallel: Boolean = true,
    val autoFix: Boolean = true,
    val style: BuilderStyleVibe = BuilderStyleVibe.GLASS,
    val contextFiles: List<String> = emptyList(),
    val parentCheckpoint: String? = null,
    val simulateBuildErrorOnce: Boolean = false,
    val kind: BuilderRunKind = BuilderRunKind.BUILD,
    val errors: List<PreviewIssue> = emptyList(),
    val consoleTail: List<String> = emptyList(),
    val screenshotBase64: String? = null,
    val attempt: Int = 1,
    val pickedElement: PickedDomElement? = null
)

/**
 * Plan task item emitted in PlanCreated(tasks).
 */
@Immutable
data class PlanTaskSpec(
    val id: String,
    val title: String
)

/**
 * PART A: Sealed RunEvent (each has an id: String).
 * Matches the exact 24-event contract:
 * RunStarted, ThinkingDelta, PlanCreated(tasks), TaskStarted, TaskCompleted(durationMs),
 * TaskFailed, MessageDelta, FileStarted(path, op), FileDelta(path, text),
 * FileCompleted(path, op, added, removed, size), CommandStarted(id, cmd), CommandLog,
 * CommandCompleted(exitCode, durationMs), BuildStarted, BuildLog, BuildSucceeded(previewUrl),
 * BuildFailed(errors), AutoFixStarted(attempt), CheckpointCreated(id, label),
 * Usage(inputTokens, outputTokens, tokensPerSec), Suggestions(items),
 * RunCompleted(summary), RunFailed(code, message), Heartbeat.
 */
sealed interface RunEvent {
    val id: String

    data class RunStarted(
        override val id: String = UUID.randomUUID().toString(),
        val runId: String,
        val model: BuilderModelTier,
        val thinking: BuilderThinkingLevel,
        val switchedFromModel: BuilderModelTier? = null,
        val timestampMs: Long = System.currentTimeMillis()
    ) : RunEvent

    data class ThinkingDelta(
        override val id: String = UUID.randomUUID().toString(),
        val textDelta: String
    ) : RunEvent

    data class PlanCreated(
        override val id: String = UUID.randomUUID().toString(),
        val tasks: List<PlanTaskSpec>
    ) : RunEvent

    data class TaskStarted(
        override val id: String = UUID.randomUUID().toString(),
        val taskId: String,
        val title: String = ""
    ) : RunEvent

    data class TaskCompleted(
        override val id: String = UUID.randomUUID().toString(),
        val taskId: String,
        val durationMs: Long
    ) : RunEvent

    data class TaskFailed(
        override val id: String = UUID.randomUUID().toString(),
        val taskId: String,
        val error: String
    ) : RunEvent

    data class MessageDelta(
        override val id: String = UUID.randomUUID().toString(),
        val textDelta: String
    ) : RunEvent

    data class FileStarted(
        override val id: String = UUID.randomUUID().toString(),
        val path: String,
        val op: BuilderFileOp,
        val taskId: String? = null
    ) : RunEvent

    data class FileDelta(
        override val id: String = UUID.randomUUID().toString(),
        val path: String,
        val text: String
    ) : RunEvent

    data class FileCompleted(
        override val id: String = UUID.randomUUID().toString(),
        val path: String,
        val op: BuilderFileOp,
        val added: Int,
        val removed: Int,
        val size: Int,
        val taskId: String? = null
    ) : RunEvent

    data class CommandStarted(
        override val id: String = UUID.randomUUID().toString(),
        val commandId: String,
        val cmd: String,
        val taskId: String? = null
    ) : RunEvent

    data class CommandLog(
        override val id: String = UUID.randomUUID().toString(),
        val commandId: String,
        val line: String
    ) : RunEvent

    data class CommandCompleted(
        override val id: String = UUID.randomUUID().toString(),
        val commandId: String,
        val exitCode: Int,
        val durationMs: Long
    ) : RunEvent

    data class BuildStarted(
        override val id: String = UUID.randomUUID().toString(),
        val taskId: String? = null
    ) : RunEvent

    data class BuildLog(
        override val id: String = UUID.randomUUID().toString(),
        val line: String
    ) : RunEvent

    data class BuildSucceeded(
        override val id: String = UUID.randomUUID().toString(),
        val previewUrl: String,
        val durationMs: Long = 4200L
    ) : RunEvent

    data class BuildFailed(
        override val id: String = UUID.randomUUID().toString(),
        val errors: List<String>,
        val durationMs: Long = 3100L
    ) : RunEvent

    data class AutoFixStarted(
        override val id: String = UUID.randomUUID().toString(),
        val attempt: Int,
        val maxAttempts: Int = 2,
        val reason: String = "Resolving TypeScript compiler diagnostic"
    ) : RunEvent

    data class CheckpointCreated(
        override val id: String = UUID.randomUUID().toString(),
        val checkpointId: String,
        val label: String
    ) : RunEvent

    data class Usage(
        override val id: String = UUID.randomUUID().toString(),
        val inputTokens: Int,
        val outputTokens: Int,
        val tokensPerSec: Float
    ) : RunEvent

    data class Suggestions(
        override val id: String = UUID.randomUUID().toString(),
        val items: List<String>
    ) : RunEvent

    data class RunCompleted(
        override val id: String = UUID.randomUUID().toString(),
        val summary: String
    ) : RunEvent

    data class RunFailed(
        override val id: String = UUID.randomUUID().toString(),
        val code: String,
        val message: String
    ) : RunEvent

    data class Heartbeat(
        override val id: String = UUID.randomUUID().toString(),
        val timestampMs: Long = System.currentTimeMillis()
    ) : RunEvent
}

// ============================================================================
// PART A & B: RunUiState AND PURE REDUCER
// ============================================================================

@Immutable
data class FileActivityUiState(
    val path: String,
    val op: BuilderFileOp,
    val taskId: String?,
    val isStreaming: Boolean,
    val streamingBuffer: String = "",
    val lastSixLines: List<String> = emptyList(),
    val addedLines: Int = 0,
    val removedLines: Int = 0,
    val sizeBytes: Int = 0
)

@Immutable
data class CommandActivityUiState(
    val commandId: String,
    val cmd: String,
    val taskId: String?,
    val isRunning: Boolean,
    val exitCode: Int? = null,
    val durationMs: Long? = null,
    val logLines: List<String> = emptyList()
)

@Immutable
data class BuildActivityUiState(
    val taskId: String? = null,
    val isBuilding: Boolean = false,
    val isSucceeded: Boolean = false,
    val isFailed: Boolean = false,
    val durationMs: Long = 0L,
    val logLines: List<String> = emptyList(),
    val errors: List<String> = emptyList(),
    val previewUrl: String? = null
)

@Immutable
data class AutoFixTimelineItemUiState(
    val attempt: Int,
    val maxAttempts: Int = 2,
    val reason: String,
    val isResolved: Boolean = false
)

@Immutable
data class RunTaskUiState(
    val id: String,
    val title: String,
    val state: BuildStepState = BuildStepState.PENDING,
    val durationMs: Long? = null,
    val errorText: String? = null
)

@Immutable
data class RunUiState(
    val runId: String = "",
    val request: RunRequest? = null,
    val headerTitle: String = "Planning",
    val topStatus: BuilderTopStatus = BuilderTopStatus.PLANNING,
    val isReconnecting: Boolean = false,
    val model: BuilderModelTier = BuilderModelTier.PRO,
    val thinking: BuilderThinkingLevel = BuilderThinkingLevel.HIGH,
    val modelBadge: String = "Pro - High",
    val switchedModelNotice: String? = null,
    val startedAtMs: Long = 0L,
    val elapsedMs: Long = 0L,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
    val tokensPerSec: Float = 0f,
    val filesCount: Int = 0,
    val thinkingText: String = "",
    val isThinkingActive: Boolean = false,
    val tasks: List<RunTaskUiState> = emptyList(),
    val activeTaskId: String? = null,
    val fileActivities: List<FileActivityUiState> = emptyList(),
    val commandActivities: List<CommandActivityUiState> = emptyList(),
    val buildActivity: BuildActivityUiState? = null,
    val autoFixItems: List<AutoFixTimelineItemUiState> = emptyList(),
    val messageMarkdown: String = "",
    val summaryMarkdown: String? = null,
    val suggestions: List<String> = emptyList(),
    val previewUrl: String? = null,
    val checkpointId: String? = null,
    val checkpointLabel: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val isRunning: Boolean = false,
    val isCompleted: Boolean = false,
    val isCancelled: Boolean = false,
    val lastEventId: String? = null,
    val lastHeartbeatMs: Long = 0L
) {
    val progressFraction: Float
        get() {
            if (isCompleted && errorMessage == null) return 1f
            if (tasks.isEmpty()) return if (isRunning) 0.08f else 0f
            val completedCount = tasks.count { it.state == BuildStepState.COMPLETED }
            val inProgressBonus = if (tasks.any { it.state == BuildStepState.IN_PROGRESS }) 0.45f else 0f
            return ((completedCount + inProgressBonus) / tasks.size.toFloat()).coerceIn(0.05f, 1f)
        }
}

/**
 * PART A: Pure reducer(RunUiState, RunEvent) -> RunUiState, so any run can be deterministically
 * replayed from an event log or resumed from Last-Event-ID.
 */
fun reduceRunEvent(state: RunUiState, event: RunEvent): RunUiState {
    val base = state.copy(
        lastEventId = event.id,
        isReconnecting = false
    )

    return when (event) {
        is RunEvent.RunStarted -> {
            val badge = if (event.thinking == BuilderThinkingLevel.OFF) {
                event.model.title
            } else {
                "${event.model.title} - ${event.thinking.label}"
            }
            val switchedNotice = if (event.switchedFromModel != null && event.switchedFromModel != event.model) {
                "Switched to ${event.model.title}"
            } else {
                base.switchedModelNotice
            }
            base.copy(
                runId = event.runId,
                headerTitle = "Planning",
                topStatus = BuilderTopStatus.PLANNING,
                model = event.model,
                thinking = event.thinking,
                modelBadge = badge,
                switchedModelNotice = switchedNotice,
                startedAtMs = if (base.startedAtMs == 0L) event.timestampMs else base.startedAtMs,
                isRunning = true,
                isCompleted = false,
                isCancelled = false,
                errorCode = null,
                errorMessage = null
            )
        }

        is RunEvent.ThinkingDelta -> {
            base.copy(
                headerTitle = "Planning",
                topStatus = BuilderTopStatus.PLANNING,
                thinkingText = base.thinkingText + event.textDelta,
                isThinkingActive = true
            )
        }

        is RunEvent.PlanCreated -> {
            val taskUiList = event.tasks.map { spec ->
                RunTaskUiState(
                    id = spec.id,
                    title = spec.title,
                    state = BuildStepState.PENDING
                )
            }
            base.copy(
                headerTitle = "Planning",
                topStatus = BuilderTopStatus.PLANNING,
                isThinkingActive = false,
                tasks = taskUiList
            )
        }

        is RunEvent.TaskStarted -> {
            val updatedTasks = base.tasks.map { task ->
                if (task.id == event.taskId) {
                    task.copy(
                        title = event.title.ifBlank { task.title },
                        state = BuildStepState.IN_PROGRESS,
                        errorText = null
                    )
                } else {
                    task
                }
            }
            val taskTitleLower = (event.title.ifBlank {
                base.tasks.firstOrNull { it.id == event.taskId }?.title.orEmpty()
            }).lowercase()

            val nextTopStatus = when {
                taskTitleLower.contains("setup") || taskTitleLower.contains("install") -> BuilderTopStatus.INSTALLING
                taskTitleLower.contains("build") || taskTitleLower.contains("verify") -> BuilderTopStatus.BUILDING
                else -> BuilderTopStatus.WRITING
            }
            val nextHeader = when (nextTopStatus) {
                BuilderTopStatus.PLANNING -> "Planning"
                else -> "Building your site"
            }

            base.copy(
                headerTitle = nextHeader,
                topStatus = nextTopStatus,
                isThinkingActive = false,
                tasks = updatedTasks,
                activeTaskId = event.taskId
            )
        }

        is RunEvent.TaskCompleted -> {
            val updatedTasks = base.tasks.map { task ->
                if (task.id == event.taskId) {
                    task.copy(
                        state = BuildStepState.COMPLETED,
                        durationMs = event.durationMs,
                        errorText = null
                    )
                } else {
                    task
                }
            }
            base.copy(
                tasks = updatedTasks
            )
        }

        is RunEvent.TaskFailed -> {
            val updatedTasks = base.tasks.map { task ->
                if (task.id == event.taskId) {
                    task.copy(
                        state = BuildStepState.FAILED,
                        errorText = event.error
                    )
                } else {
                    task
                }
            }
            base.copy(
                topStatus = BuilderTopStatus.ERROR,
                tasks = updatedTasks,
                errorMessage = event.error
            )
        }

        is RunEvent.MessageDelta -> {
            base.copy(
                messageMarkdown = base.messageMarkdown + event.textDelta
            )
        }

        is RunEvent.FileStarted -> {
            val targetTaskId = event.taskId ?: base.activeTaskId
            val existingIdx = base.fileActivities.indexOfFirst { it.path == event.path }
            val newItem = FileActivityUiState(
                path = event.path,
                op = event.op,
                taskId = targetTaskId,
                isStreaming = true,
                streamingBuffer = "",
                lastSixLines = emptyList()
            )
            val updatedFiles = if (existingIdx >= 0) {
                base.fileActivities.toMutableList().apply { set(existingIdx, newItem) }
            } else {
                base.fileActivities + newItem
            }
            base.copy(
                headerTitle = "Building your site",
                topStatus = BuilderTopStatus.WRITING,
                fileActivities = updatedFiles
            )
        }

        is RunEvent.FileDelta -> {
            val updatedFiles = base.fileActivities.map { file ->
                if (file.path == event.path) {
                    val combined = file.streamingBuffer + event.text
                    val tailLines = combined
                        .lines()
                        .filter { it.isNotBlank() || combined.endsWith("\n") }
                        .takeLast(6)
                    file.copy(
                        isStreaming = true,
                        streamingBuffer = combined,
                        lastSixLines = tailLines
                    )
                } else {
                    file
                }
            }
            base.copy(
                topStatus = BuilderTopStatus.WRITING,
                fileActivities = updatedFiles
            )
        }

        is RunEvent.FileCompleted -> {
            val targetTaskId = event.taskId ?: base.activeTaskId
            val existingIdx = base.fileActivities.indexOfFirst { it.path == event.path }
            val completedFile = if (existingIdx >= 0) {
                val prev = base.fileActivities[existingIdx]
                prev.copy(
                    op = event.op,
                    taskId = prev.taskId ?: targetTaskId,
                    isStreaming = false,
                    addedLines = event.added,
                    removedLines = event.removed,
                    sizeBytes = event.size
                )
            } else {
                FileActivityUiState(
                    path = event.path,
                    op = event.op,
                    taskId = targetTaskId,
                    isStreaming = false,
                    addedLines = event.added,
                    removedLines = event.removed,
                    sizeBytes = event.size
                )
            }
            val updatedFiles = if (existingIdx >= 0) {
                base.fileActivities.toMutableList().apply { set(existingIdx, completedFile) }
            } else {
                base.fileActivities + completedFile
            }
            val completedCount = updatedFiles.count { !it.isStreaming }
            base.copy(
                fileActivities = updatedFiles,
                filesCount = completedCount
            )
        }

        is RunEvent.CommandStarted -> {
            val targetTaskId = event.taskId ?: base.activeTaskId
            val cmdItem = CommandActivityUiState(
                commandId = event.commandId,
                cmd = event.cmd,
                taskId = targetTaskId,
                isRunning = true
            )
            val existingIdx = base.commandActivities.indexOfFirst { it.commandId == event.commandId }
            val updatedCommands = if (existingIdx >= 0) {
                base.commandActivities.toMutableList().apply { set(existingIdx, cmdItem) }
            } else {
                base.commandActivities + cmdItem
            }
            base.copy(
                headerTitle = "Building your site",
                topStatus = BuilderTopStatus.INSTALLING,
                commandActivities = updatedCommands
            )
        }

        is RunEvent.CommandLog -> {
            val updatedCommands = base.commandActivities.map { cmd ->
                if (cmd.commandId == event.commandId) {
                    // Cap monospace log at max 200 lines (PART B)
                    val nextLogs = (cmd.logLines + event.line).takeLast(200)
                    cmd.copy(logLines = nextLogs)
                } else {
                    cmd
                }
            }
            base.copy(commandActivities = updatedCommands)
        }

        is RunEvent.CommandCompleted -> {
            val updatedCommands = base.commandActivities.map { cmd ->
                if (cmd.commandId == event.commandId) {
                    cmd.copy(
                        isRunning = false,
                        exitCode = event.exitCode,
                        durationMs = event.durationMs
                    )
                } else {
                    cmd
                }
            }
            base.copy(commandActivities = updatedCommands)
        }

        is RunEvent.BuildStarted -> {
            val currentBuild = base.buildActivity
            base.copy(
                headerTitle = "Building your site",
                topStatus = BuilderTopStatus.BUILDING,
                buildActivity = BuildActivityUiState(
                    taskId = event.taskId ?: base.activeTaskId,
                    isBuilding = true,
                    isSucceeded = false,
                    isFailed = false,
                    durationMs = 0L,
                    logLines = currentBuild?.logLines.orEmpty(),
                    errors = emptyList()
                )
            )
        }

        is RunEvent.BuildLog -> {
            val current = base.buildActivity ?: BuildActivityUiState(
                taskId = base.activeTaskId,
                isBuilding = true
            )
            base.copy(
                topStatus = BuilderTopStatus.BUILDING,
                buildActivity = current.copy(
                    logLines = (current.logLines + event.line).takeLast(200)
                )
            )
        }

        is RunEvent.BuildSucceeded -> {
            val current = base.buildActivity ?: BuildActivityUiState(taskId = base.activeTaskId)
            val resolvedAutoFix = base.autoFixItems.map { it.copy(isResolved = true) }
            val healedTasks = base.tasks.map { task ->
                if (task.state == BuildStepState.FAILED) {
                    task.copy(state = BuildStepState.COMPLETED, errorText = null)
                } else {
                    task
                }
            }
            base.copy(
                headerTitle = "Ready",
                topStatus = BuilderTopStatus.READY,
                tasks = healedTasks,
                buildActivity = current.copy(
                    isBuilding = false,
                    isSucceeded = true,
                    isFailed = false,
                    durationMs = event.durationMs,
                    previewUrl = event.previewUrl,
                    errors = emptyList()
                ),
                autoFixItems = resolvedAutoFix,
                previewUrl = event.previewUrl,
                errorMessage = null
            )
        }

        is RunEvent.BuildFailed -> {
            val current = base.buildActivity ?: BuildActivityUiState(taskId = base.activeTaskId)
            val joinedErr = event.errors.joinToString("\n")
            base.copy(
                topStatus = BuilderTopStatus.ERROR,
                buildActivity = current.copy(
                    isBuilding = false,
                    isSucceeded = false,
                    isFailed = true,
                    durationMs = event.durationMs,
                    errors = event.errors,
                    logLines = (current.logLines + event.errors).takeLast(200)
                ),
                errorMessage = joinedErr
            )
        }

        is RunEvent.AutoFixStarted -> {
            val item = AutoFixTimelineItemUiState(
                attempt = event.attempt,
                maxAttempts = event.maxAttempts,
                reason = event.reason,
                isResolved = false
            )
            val updated = base.autoFixItems.filterNot { it.attempt == event.attempt } + item
            base.copy(
                headerTitle = "Building your site",
                topStatus = BuilderTopStatus.WRITING,
                autoFixItems = updated,
                errorMessage = null
            )
        }

        is RunEvent.CheckpointCreated -> {
            base.copy(
                checkpointId = event.checkpointId,
                checkpointLabel = event.label
            )
        }

        is RunEvent.Usage -> {
            base.copy(
                inputTokens = event.inputTokens,
                outputTokens = event.outputTokens,
                tokensPerSec = event.tokensPerSec
            )
        }

        is RunEvent.Suggestions -> {
            base.copy(
                suggestions = event.items
            )
        }

        is RunEvent.RunCompleted -> {
            val finalizedTasks = base.tasks.map { task ->
                if (task.state == BuildStepState.IN_PROGRESS || task.state == BuildStepState.PENDING) {
                    task.copy(state = BuildStepState.COMPLETED, durationMs = task.durationMs ?: 1200L)
                } else {
                    task
                }
            }
            base.copy(
                headerTitle = "Ready",
                topStatus = BuilderTopStatus.READY,
                isThinkingActive = false,
                tasks = finalizedTasks,
                summaryMarkdown = event.summary,
                isRunning = false,
                isCompleted = true
            )
        }

        is RunEvent.RunFailed -> {
            base.copy(
                headerTitle = "Error",
                topStatus = BuilderTopStatus.ERROR,
                isThinkingActive = false,
                errorCode = event.code,
                errorMessage = event.message,
                isRunning = false,
                isCompleted = false
            )
        }

        is RunEvent.Heartbeat -> {
            base.copy(
                lastHeartbeatMs = event.timestampMs
            )
        }
    }
}

/**
 * Replays a full or partial sequence of RunEvents deterministically through the pure reducer.
 */
fun replayRunEvents(
    initialState: RunUiState = RunUiState(),
    events: List<RunEvent>
): RunUiState = events.fold(initialState, ::reduceRunEvent)

/**
 * PART D: Language detection and prompt localization (English, Hindi, Hinglish).
 */
enum class DetectedPromptLang(val label: String, val badge: String) {
    ENGLISH("English", "EN"),
    HINDI("हिन्दी (Hindi)", "HI"),
    HINGLISH("Hinglish", "HI-EN")
}

fun detectPromptLanguage(prompt: String): DetectedPromptLang {
    if (prompt.any { it in '\u0900'..'\u097F' }) {
        return DetectedPromptLang.HINDI
    }
    val lower = prompt.lowercase()
    val hinglishMarkers = listOf(
        "banao", "chahiye", "karo", "hai", "aur", "ek", "yeh", "kaise", "mera", "meri",
        "karna", "ke liye", "website bana", "wala", "wali", "accha", "sundar", "dikhao"
    )
    if (hinglishMarkers.any { lower.contains(it) }) {
        return DetectedPromptLang.HINGLISH
    }
    return DetectedPromptLang.ENGLISH
}

/**
 * PART E: Friendly Error Taxonomy (Offline, Quota, Server, Build).
 */
enum class ErrorTaxonomy(val label: String, val shortDesc: String) {
    OFFLINE("Offline", "No internet connection detected"),
    QUOTA("Quota Exceeded", "Pro model request limit reached"),
    SERVER("Agent Server", "Temporary server connection timeout"),
    BUILD("Build Error", "TypeScript compiler error during verification")
}
