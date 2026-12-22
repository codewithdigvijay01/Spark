package com.example.data.agent

import java.util.UUID

/**
 * Part B — Intelligent task category classification across all 13 supported development domains.
 */
enum class BuildTaskCategory(val displayName: String) {
    WEBSITE_DEVELOPMENT("Website development"),
    ANDROID_DEVELOPMENT("Android development"),
    FLUTTER_DEVELOPMENT("Flutter development"),
    PYTHON_APPLICATION("Python application"),
    BACKEND_DEVELOPMENT("Backend development"),
    DATABASE_WORK("Database work"),
    BUG_FIXING("Bug fixing"),
    UI_REDESIGN("UI redesign"),
    FEATURE_IMPLEMENTATION("Feature implementation"),
    PROJECT_UPGRADE("Project upgrade"),
    SINGLE_FILE("Single source file"),
    DOCUMENTATION("Documentation generation"),
    BUILD_AND_DEPLOY("Build & deployment prep"),
    GENERAL_CONVERSATION("General conversation")
}

/**
 * Part B — Scope of what the coding request targets.
 */
enum class BuildTaskScope(val label: String) {
    NEW_PROJECT("New project"),
    UPLOADED_ZIP_PROJECT("Uploaded ZIP project"),
    EXISTING_SAVED_PROJECT("Existing saved project"),
    SINGLE_FILE("Single file"),
    BUG_OR_IMPROVEMENT("Bug or improvement")
}

/**
 * Part D — Specialized Multi-Agent roles coordinated under one central orchestrator.
 */
enum class BuildAgentRole(val displayName: String, val focusArea: String) {
    PLANNER("Planner Agent", "Requirements extraction & phased implementation plan"),
    FRONTEND("Frontend Agent", "Responsive UI layouts, components & styles"),
    BACKEND("Backend Agent", "Server endpoints, APIs, auth & business logic"),
    DATABASE("Database Agent", "Schemas, indices, queries & migrations"),
    CODING("Coding Agent", "Multi-file patch creation, refactoring & formatting"),
    RESEARCH("Research Agent", "Official documentation & compatibility verification"),
    DEBUGGING("Debugging Agent", "Real compiler errors, exceptions & failing test repair"),
    TESTING("Testing Agent", "Automated unit test generation & execution"),
    VISUAL_QA("Visual QA Agent", "Rendered preview & screenshot alignment/responsive audit"),
    REVIEW("Review Agent", "Code quality, security, license & regression checks")
}

enum class AgentExecutionOutcome {
    COMPLETED,
    SKIPPED_NOT_APPLICABLE,
    DEGRADED_FALLBACK,
    FAILED
}

data class AgentExecutionRecord(
    val role: BuildAgentRole,
    val outcome: AgentExecutionOutcome,
    val summary: String,
    val touchedFiles: List<String> = emptyList(),
    val parallelGroup: Int = 0,
    val providerBacked: Boolean = false,
    val durationMs: Long = 0L
)

/**
 * Part F — Runtime capability registry entry with full version/environment/verification provenance.
 */
enum class BuildRuntimeInstallStatus(val label: String) {
    INSTALLED("Installed"),
    APPROVED_PROJECT_ENV("Provisioned (project-local)"),
    AVAILABLE_FOR_APPROVAL("Available (approval required)"),
    UNAVAILABLE_ON_DEVICE("Unavailable on-device")
}

data class BuildRuntimeEntry(
    val id: String,
    val name: String,
    val installedVersion: String?,
    val availableVersion: String,
    val targetEnvironment: String,
    val compatibility: String,
    val status: BuildRuntimeInstallStatus,
    val installSource: String,
    val diskRequirement: String,
    val lastVerifiedAtMs: Long = System.currentTimeMillis(),
    val notes: String = ""
)

/**
 * Part M — 20 independent Build Mode 2.0 capability modules with truthful capability reporting.
 */
enum class BuildCapabilityId(val title: String) {
    AUTONOMOUS_PLANNER("Autonomous Project Planner"),
    MULTI_AGENT_ORCHESTRATION("Multi-Agent Coding Orchestration"),
    SEMANTIC_PROJECT_MAPPING("Semantic Project Mapping"),
    DEPENDENCY_GRAPH_ANALYSIS("Dependency Graph Analysis"),
    MULTI_FILE_PATCH_EDITING("Multi-file Patch Editing"),
    LIVE_WEBSITE_PREVIEW("Live Website Preview"),
    INTEGRATED_TERMINAL_STREAMING("Integrated Terminal Streaming"),
    PYTHON_ENV_MANAGER("Python Environment Manager"),
    GRADLE_ANDROID_BUILD_MANAGER("Gradle & Android Build Manager"),
    NODE_WEB_BUILD_MANAGER("Node & Web Build Manager"),
    DEPENDENCY_CONFLICT_RESOLVER("Dependency Conflict Resolver"),
    AUTONOMOUS_DEBUGGING("Autonomous Debugging"),
    AUTOMATED_UNIT_TEST_GEN("Automated Unit Test Generation"),
    VISUAL_QA_SCREENSHOT("Visual QA & Screenshot Inspection"),
    OFFICIAL_DOCS_RESEARCH("Official Documentation Research"),
    VERSION_SNAPSHOTS_ROLLBACK("Version Snapshots & Rollback"),
    ZIP_IMPORT_EXPORT("ZIP Import & Export"),
    SECURITY_LICENSE_AUDITING("Security & License Auditing"),
    LONG_TASK_CHECKPOINT_RECOVERY("Long-Task Checkpoint Recovery"),
    MULTI_ARTIFACT_DELIVERY("Multi-artifact Delivery")
}

enum class BuildCapabilityAvailability(val label: String) {
    SUPPORTED("Supported"),
    SANDBOXED_ON_DEVICE("Sandboxed on-device"),
    REQUIRES_APPROVED_RUNTIME("Requires approved runtime"),
    STATIC_ANALYSIS_ONLY("Static verification (no local native SDK)")
}

data class BuildCapabilityStatus(
    val id: BuildCapabilityId,
    val availability: BuildCapabilityAvailability,
    val detail: String
)

/**
 * Part E — Semantic project map for repository intelligence.
 */
data class SemanticSymbolEntry(
    val filePath: String,
    val kind: String,
    val name: String,
    val lineNumber: Int
)

data class SemanticProjectMap(
    val projectId: String,
    val totalFiles: Int,
    val entryPoints: List<String>,
    val detectedModules: List<String>,
    val symbols: List<SemanticSymbolEntry>,
    val importsByFile: Map<String, List<String>>,
    val externalDependencies: List<String>
)

/**
 * Part F & M — Dependency graph, conflict resolution, and Gradle inspection models.
 */
data class DependencyNode(
    val ecosystem: String,
    val name: String,
    val declaredVersions: List<String>,
    val declaredInFiles: List<String>,
    val resolvedVersion: String,
    val hasConflict: Boolean
)

data class DependencyConflictResolution(
    val dependencyName: String,
    val ecosystem: String,
    val conflictingVersions: List<String>,
    val chosenVersion: String,
    val strategy: String,
    val updatedFiles: List<String>
)

data class DependencyGraphReport(
    val nodes: List<DependencyNode>,
    val conflictsDetected: List<DependencyConflictResolution>,
    val gradleInspection: GradleInspectionReport? = null
)

data class GradleInspectionReport(
    val hasGradleWrapper: Boolean,
    val wrapperVersion: String?,
    val agpVersion: String?,
    val kotlinPluginVersion: String?,
    val compileSdk: String?,
    val minSdk: String?,
    val targetSdk: String?,
    val jdkCompatibility: String?,
    val repositories: List<String>,
    val warnings: List<String>,
    val prefersWrapper: Boolean = true
)

/**
 * Part H — Visual QA & screenshot inspection models.
 */
enum class VisualQaSeverity { INFO, WARNING, ISSUE }

data class VisualQaFinding(
    val component: String,
    val severity: VisualQaSeverity,
    val description: String,
    val autoPatched: Boolean = false
)

data class VisualQaReport(
    val inspectedViewport: String,
    val screenshotCaptured: Boolean,
    val screenshotDimensions: String?,
    val contrastRatioEstimate: Double?,
    val responsiveScore: Int,
    val findings: List<VisualQaFinding>,
    val correctivePatchesApplied: List<String>,
    val summary: String
)

/**
 * Part K — Official documentation research references saved in task context.
 */
data class DocResearchReference(
    val title: String,
    val url: String,
    val sourceKind: String,
    val verifiedNote: String
)

/**
 * Part M — Security & License Audit results.
 */
data class SecurityAuditFinding(
    val filePath: String,
    val severity: String,
    val rule: String,
    val detail: String
)

data class SecurityLicenseAuditReport(
    val passed: Boolean,
    val findings: List<SecurityAuditFinding>,
    val detectedLicense: String,
    val excludedSensitiveFiles: List<String>,
    val summary: String
)

/**
 * Part M — Integrated Terminal Streaming line (redacted before storage).
 */
data class BuildTerminalEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val stream: String,
    val text: String
)

/**
 * Part G & M — Multi-artifact delivery item.
 */
enum class BuildArtifactKind(val label: String) {
    SOURCE_ZIP("Project ZIP"),
    LIVE_PREVIEW("Live Preview"),
    ANDROID_APK("Android APK"),
    ANDROID_AAB("Android AAB"),
    TEST_REPORT("Test Report"),
    MANIFEST_README("README & Manifest")
}

data class BuildArtifactItem(
    val id: String = UUID.randomUUID().toString(),
    val kind: BuildArtifactKind,
    val name: String,
    val pathOrUrl: String,
    val sha256: String? = null,
    val sizeBytes: Long = 0L,
    val isAvailableLocally: Boolean = true
)

/**
 * Part C — Live instruction attached while a coding task is actively running.
 */
enum class FollowUpAttachmentPolicy(val label: String) {
    APPLY_IMMEDIATELY("Applying immediately"),
    APPLY_AT_NEXT_CHECKPOINT("Queued for next checkpoint")
}

data class AttachedFollowUpInstruction(
    val id: String = UUID.randomUUID().toString(),
    val instruction: String,
    val policy: FollowUpAttachmentPolicy,
    val attachedAtMs: Long = System.currentTimeMillis(),
    val applied: Boolean = false
)

/**
 * Part G — Natural conversational status update tied to real backend events.
 */
data class BuildConversationalUpdate(
    val id: String = UUID.randomUUID().toString(),
    val eventType: String,
    val message: String,
    val timestampMs: Long = System.currentTimeMillis()
)
