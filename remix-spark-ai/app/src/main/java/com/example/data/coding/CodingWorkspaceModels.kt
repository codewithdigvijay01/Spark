package com.example.data.coding

import java.util.UUID

enum class CodingLanguage(
    val id: String,
    val displayName: String,
    val primaryExtensions: List<String>
) {
    HTML_JS_CSS("web", "HTML / CSS / JS", listOf("html", "htm", "js", "css")),
    JAVASCRIPT("javascript", "JavaScript", listOf("js", "mjs")),
    TYPESCRIPT("typescript", "TypeScript", listOf("ts", "tsx")),
    PYTHON("python", "Python", listOf("py")),
    KOTLIN("kotlin", "Kotlin", listOf("kt", "kts")),
    JAVA("java", "Java", listOf("java")),
    DART_FLUTTER("dart", "Dart / Flutter", listOf("dart"))
}

enum class RuntimeExecutionMode(val label: String) {
    ON_DEVICE_WEBVIEW_SANDBOX("On-device isolated sandbox"),
    LOCAL_VERIFIED_RUNTIME("Verified local runtime"),
    REQUIRES_EXTERNAL_RUNTIME("Code editing & ZIP export (local runtime unavailable)")
}

data class RuntimeCapability(
    val id: String,
    val name: String,
    val language: CodingLanguage,
    val isExecutableLocally: Boolean,
    val detectedVersion: String?,
    val executionMode: RuntimeExecutionMode,
    val installSourceInfo: String,
    val notes: String
)

enum class CodingPermissionType(
    val title: String,
    val summary: String
) {
    INSTALL_RUNTIME(
        title = "Install Development Runtime",
        summary = "Approve installing a language runtime inside an isolated project environment."
    ),
    INSTALL_DEPENDENCY(
        title = "Install Project Dependency",
        summary = "Approve adding a specific package version to this project's manifest."
    ),
    NETWORK_ACCESS(
        title = "Enable Sandbox Network Access",
        summary = "Network is disabled by default inside code previews and execution."
    ),
    OVERWRITE_FILES(
        title = "Overwrite Existing Files",
        summary = "A recoverable snapshot will be created before applying changes."
    ),
    EXTERNAL_WRITE(
        title = "Write to External Location",
        summary = "Save a packaged ZIP archive to a user-selected folder."
    ),
    RUN_SIDE_EFFECT_CODE(
        title = "Run Code With Side Effects",
        summary = "Approve running code inside the isolated project workspace."
    ),
    AI_PROVIDER_DISCLOSURE(
        title = "Send Project Files to AI Provider",
        summary = "Project files are encrypted in transit (TLS) and sent to the configured AI provider for coding assistance. They are not end-to-end encrypted during AI processing."
    )
}

data class CodingPermissionRequest(
    val id: String = UUID.randomUUID().toString(),
    val type: CodingPermissionType,
    val targetLabel: String,
    val reason: String,
    val sourceInfo: String = "",
    val dependenciesList: List<String> = emptyList(),
    val steps: List<String> = emptyList()
)

data class CodingFileNode(
    val relativePath: String,
    val content: String,
    val sha256: String,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class CodingSnapshot(
    val snapshotId: String = UUID.randomUUID().toString(),
    val label: String,
    val version: Int,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val files: Map<String, String>
)

enum class DiffChangeKind(val label: String) {
    ADDED("Added"),
    MODIFIED("Modified"),
    DELETED("Deleted"),
    CONFLICT("Conflict")
}

data class CodingDiffEntry(
    val relativePath: String,
    val kind: DiffChangeKind,
    val previousContent: String?,
    val incomingContent: String?,
    val unifiedLines: List<String>
)

enum class CodingTaskStageStatus {
    PENDING,
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

data class CodingTaskStage(
    val id: String,
    val title: String,
    val status: CodingTaskStageStatus = CodingTaskStageStatus.PENDING,
    val detail: String = ""
)

enum class TerminalStream {
    COMMAND,
    STDOUT,
    STDERR,
    SYSTEM
}

data class CodingTerminalLine(
    val id: String = UUID.randomUUID().toString(),
    val timestampMillis: Long = System.currentTimeMillis(),
    val stream: TerminalStream,
    val text: String
)

data class CodingTestCaseResult(
    val name: String,
    val passed: Boolean,
    val durationMs: Long = 0L,
    val errorDetail: String = ""
)

enum class CodingBuildStatus(val label: String) {
    NOT_RUN("Not run"),
    RUNNING("Running"),
    PASSED("Passed"),
    FAILED("Failed"),
    CANCELLED("Cancelled")
}

data class CodingProjectDependency(
    val name: String,
    val version: String,
    val ecosystem: String,
    val approvedByUser: Boolean = true
)

data class CodingWorkspaceProject(
    val projectId: String = UUID.randomUUID().toString(),
    val name: String,
    val version: Int = 1,
    val description: String = "",
    val primaryLanguage: CodingLanguage = CodingLanguage.HTML_JS_CSS,
    val files: Map<String, CodingFileNode> = emptyMap(),
    val dependencies: List<CodingProjectDependency> = emptyList(),
    val snapshots: List<CodingSnapshot> = emptyList(),
    val lastBuildStatus: CodingBuildStatus = CodingBuildStatus.NOT_RUN,
    val lastTestResults: List<CodingTestCaseResult> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    val networkAllowedInSandbox: Boolean = false
)

/**
 * Redacts common secret patterns before writing any terminal or diagnostic log (Part 12).
 */
object CodingLogRedactor {
    private val secretPatterns = listOf(
        Regex("AIza[0-9A-Za-z\\-_]{20,}"),
        Regex("sk-[0-9A-Za-z]{16,}"),
        Regex("ghp_[0-9A-Za-z]{20,}"),
        Regex("(?i)Bearer\\s+[0-9A-Za-z._\\-]{6,}"),
        Regex("(?i)(api[_-]?key|password|passwd|secret|token|authorization)\\s*[:=]\\s*['\"]?([^\\s'\",;]{6,})['\"]?")
    )

    fun redact(raw: String): String {
        var sanitized = raw
        secretPatterns.forEachIndexed { idx, regex ->
            sanitized = if (idx == secretPatterns.lastIndex) {
                regex.replace(sanitized) { match ->
                    val keyName = match.groupValues.getOrNull(1).orEmpty()
                    "$keyName=[REDACTED]"
                }
            } else {
                regex.replace(sanitized, "[REDACTED_SECRET]")
            }
        }
        return sanitized
    }
}
