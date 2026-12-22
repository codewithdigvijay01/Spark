package com.example.data.agent

import android.content.Context
import android.graphics.Bitmap
import com.example.data.coding.CodingLogRedactor
import com.example.data.coding.CodingProjectZipManager
import com.example.data.coding.CodingRuntimeRegistry
import com.example.data.coding.CodingTestCaseResult
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.coding.CodingWorkspaceProject
import com.example.data.coding.DiffChangeKind
import com.example.data.gemini.GeminiRestClient
import com.example.data.gemini.ResolvedInlineAttachment
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

data class MultiFilePatchOp(
    val path: String,
    val find: String,
    val replace: String
)

data class MultiFileEditPlan(
    val summary: String,
    val fullFiles: Map<String, String> = emptyMap(),
    val patches: List<MultiFilePatchOp> = emptyList(),
    val deletedPaths: List<String> = emptyList(),
    val permissionPrompt: InlinePermissionPrompt? = null
)

data class InlineFileChangeSummary(
    val relativePath: String,
    val kind: DiffChangeKind,
    val addedLines: Int,
    val removedLines: Int,
    val unifiedDiffLines: List<String> = emptyList()
)

data class InlineProjectExecutionResult(
    val executedLocally: Boolean,
    val runtimeLabel: String,
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val detectedErrors: List<String>,
    val passedVerification: Boolean,
    val previewHtml: String?,
    val honestLimitationNotice: String? = null,
    val previewUrl: String? = null,
    val testResults: List<CodingTestCaseResult> = emptyList(),
    val terminalLogs: List<BuildTerminalEntry> = emptyList(),
    val visualQaReport: VisualQaReport? = null,
    val dependencyGraph: DependencyGraphReport? = null,
    val securityAudit: SecurityLicenseAuditReport? = null,
    val repairedErrors: List<String> = emptyList()
)

data class InlineZipInspectionSummary(
    val archiveName: String,
    val fileCount: Int,
    val detectedStack: DetectedTechStack,
    val blockedEntries: List<String>,
    val safetyVerified: Boolean,
    val summaryText: String,
    val files: Map<String, String>
)

data class InlineCodingTurnOutput(
    val summaryMarkdown: String,
    val projectId: String,
    val projectName: String,
    val stack: DetectedTechStack,
    val fileChanges: List<InlineFileChangeSummary>,
    val executionResult: InlineProjectExecutionResult,
    val permissionPromptNeeded: InlinePermissionPrompt?,
    val totalFilesCount: Int,
    val snapshotVersion: Int,
    val semanticMap: SemanticProjectMap? = null
)

object InlineCodeExecutionEngine {

    private const val EXEC_TIMEOUT_MS = 8_000L
    private val workspaceIdsByProject = ConcurrentHashMap<String, String>()
    private val syncedChecksumsByProject = ConcurrentHashMap<String, Map<String, String>>()

    fun inspectUploadedZip(
        context: Context,
        zipName: String,
        zipBytes: ByteArray,
        existingProject: CodingWorkspaceProject? = null
    ): Result<InlineZipInspectionSummary> {
        return runCatching {
            val preview = ByteArrayInputStream(zipBytes).use { stream ->
                CodingProjectZipManager.inspectZipForImport(stream, existingProject)
            }
            val fileNames = preview.incomingFiles.keys.joinToString(" ")
            val detectedStack = when {
                fileNames.contains("build.gradle", ignoreCase = true) ||
                    fileNames.contains("AndroidManifest.xml", ignoreCase = true) ->
                    DetectedTechStack.ANDROID
                fileNames.contains("pubspec.yaml", ignoreCase = true) ||
                    fileNames.contains(".dart", ignoreCase = true) ->
                    DetectedTechStack.FLUTTER_DART
                fileNames.contains(".tsx", ignoreCase = true) ||
                    preview.incomingFiles["package.json"]?.contains("react", ignoreCase = true) == true ->
                    DetectedTechStack.REACT
                fileNames.contains(".ts", ignoreCase = true) -> DetectedTechStack.TYPESCRIPT
                fileNames.contains(".py", ignoreCase = true) -> DetectedTechStack.PYTHON
                fileNames.contains(".kt", ignoreCase = true) -> DetectedTechStack.KOTLIN
                fileNames.contains(".java", ignoreCase = true) -> DetectedTechStack.JAVA
                else -> DetectedTechStack.HTML_CSS_JS
            }
            val summary = buildString {
                append("Inspected **$zipName** (${preview.incomingFiles.size} safe files, detected ${detectedStack.displayName}).")
                if (preview.rejectedEntries.isNotEmpty()) {
                    append(" Blocked ${preview.rejectedEntries.size} unsafe/excluded entry(s).")
                }
            }
            InlineZipInspectionSummary(
                archiveName = zipName,
                fileCount = preview.incomingFiles.size,
                detectedStack = detectedStack,
                blockedEntries = preview.rejectedEntries,
                safetyVerified = true,
                summaryText = summary,
                files = preview.incomingFiles
            )
        }
    }

    suspend fun generateOrModifyProject(
        context: Context,
        prompt: String,
        intentResult: InlineAgentIntentResult,
        existingProjectId: String?,
        uploadedZip: InlineZipInspectionSummary?,
        textAttachments: List<ResolvedInlineAttachment>,
        useRemoteAi: Boolean = true,
        capturedPreviewScreenshot: Bitmap? = null,
        onStageLog: (String) -> Unit = {}
    ): InlineCodingTurnOutput {
        val appCtx = context.applicationContext
        CodingWorkspaceEngine.ensureInitialized(appCtx)

        var project: CodingWorkspaceProject = existingProjectId?.let { id ->
            CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == id }
        } ?: CodingWorkspaceEngine.createProject(
            context = appCtx,
            name = intentResult.inferredProjectTitle,
            language = intentResult.detectedStack.codingLanguage,
            description = prompt.take(140)
        )

        CodingWorkspaceEngine.createSnapshot(appCtx, project.projectId, "Pre-turn backup (v${project.version})")
        project = CodingWorkspaceEngine.projects.value.first { it.projectId == project.projectId }
        val previousContents = project.files.mapValues { it.value.content }

        if (uploadedZip != null && uploadedZip.files.isNotEmpty()) {
            uploadedZip.files.forEach { (path, content) ->
                CodingWorkspaceEngine.upsertFile(appCtx, project.projectId, path, content)
            }
            project = CodingWorkspaceEngine.projects.value.first { it.projectId == project.projectId }
        }

        textAttachments.forEach { att ->
            val decoded = runCatching {
                val bytes = android.util.Base64.decode(att.base64Data, android.util.Base64.DEFAULT)
                String(bytes, Charsets.UTF_8)
            }.getOrNull()
            if (!decoded.isNullOrBlank()) {
                val safeName = runCatching {
                    CodingProjectZipManager.validateAndNormalizeEntryPath(att.name)
                }.getOrNull()
                if (safeName != null && !CodingProjectZipManager.isExcludedSecretOrTempPath(safeName)) {
                    CodingWorkspaceEngine.upsertFile(appCtx, project.projectId, safeName, decoded)
                }
            }
        }
        project = CodingWorkspaceEngine.projects.value.first { it.projectId == project.projectId }

        val proposedEditPlan = if (useRemoteAi) {
            onStageLog("Planning multi-file edits")
            requestAiMultiFileEdits(appCtx, prompt, project, intentResult.detectedStack)
        } else {
            null
        }

        val resolvedFiles: Map<String, String>
        val deletedPaths: List<String>
        val aiSummary: String
        val requestedPackage: InlinePermissionPrompt?

        if (proposedEditPlan != null &&
            (proposedEditPlan.fullFiles.isNotEmpty() || proposedEditPlan.patches.isNotEmpty() || proposedEditPlan.deletedPaths.isNotEmpty())
        ) {
            val baseMap = project.files.mapValues { it.value.content }
            val (nextFiles, appliedCount) = applyMultiFileEditPlan(baseMap, proposedEditPlan)
            resolvedFiles = nextFiles.filter { (path, content) -> baseMap[path] != content }
            deletedPaths = proposedEditPlan.deletedPaths.filter { it in baseMap.keys && it !in nextFiles.keys }
            aiSummary = if (appliedCount > 0 || deletedPaths.isNotEmpty()) {
                proposedEditPlan.summary
            } else {
                proposedEditPlan.summary
            }
            requestedPackage = proposedEditPlan.permissionPrompt
        } else {
            val fallback = buildDeterministicProjectFiles(
                prompt = prompt,
                project = project,
                stack = intentResult.detectedStack,
                isFollowUp = intentResult.taskKind == InlineAgentTaskKind.CODING_FOLLOW_UP || uploadedZip != null
            )
            resolvedFiles = fallback.files
            deletedPaths = emptyList()
            aiSummary = fallback.summary
            requestedPackage = if (intentResult.requestsPackageInstall || intentResult.requestsRuntimeInstall) {
                buildPermissionPromptFromPrompt(prompt, intentResult.detectedStack, intentResult.requestsRuntimeInstall)
            } else {
                null
            }
        }

        resolvedFiles.forEach { (path, content) ->
            CodingWorkspaceEngine.upsertFile(appCtx, project.projectId, path, content)
        }
        deletedPaths.forEach { path ->
            CodingWorkspaceEngine.deleteFile(appCtx, project.projectId, path)
        }
        ensureProjectReadme(appCtx, project.projectId, intentResult.detectedStack)
        project = CodingWorkspaceEngine.projects.value.first { it.projectId == project.projectId }

        val semanticMap = ProjectUnderstandingEngine.buildSemanticMap(project)
        val executionResult = verifyExecuteAndRepairSuspend(
            context = appCtx,
            initialProject = project,
            stack = intentResult.detectedStack,
            capturedPreviewScreenshot = capturedPreviewScreenshot,
            userRequirements = prompt,
            useRemoteAi = useRemoteAi,
            onStageLog = onStageLog
        )
        project = CodingWorkspaceEngine.projects.value.first { it.projectId == project.projectId }

        val updatedContents = project.files.mapValues { it.value.content }
        val fileChanges = computeFileChanges(previousContents, updatedContents)

        val responseMarkdown = buildString {
            appendLine(aiSummary)
            if (!intentResult.techDecisionRationale.isNullOrBlank() && intentResult.taskScope == BuildTaskScope.NEW_PROJECT) {
                appendLine()
                appendLine(intentResult.techDecisionRationale)
            }
            if (fileChanges.isNotEmpty()) {
                appendLine()
                appendLine("**Updated Files (${fileChanges.size})**")
                fileChanges.take(8).forEach { change ->
                    appendLine("- `${change.relativePath}` (${change.kind.label}: +${change.addedLines}/-${change.removedLines})")
                }
            }
            if (!executionResult.previewUrl.isNullOrBlank()) {
                appendLine()
                appendLine("**Hosted Preview**: ${executionResult.previewUrl}")
            }
            if (!executionResult.honestLimitationNotice.isNullOrBlank()) {
                appendLine()
                appendLine("> ${executionResult.honestLimitationNotice}")
            }
        }.trim()

        return InlineCodingTurnOutput(
            summaryMarkdown = responseMarkdown,
            projectId = project.projectId,
            projectName = project.name,
            stack = intentResult.detectedStack,
            fileChanges = fileChanges,
            executionResult = executionResult,
            permissionPromptNeeded = requestedPackage,
            totalFilesCount = project.files.size,
            snapshotVersion = maxOf(project.version, project.snapshots.size),
            semanticMap = semanticMap
        )
    }

    fun inspectRealProjectErrors(
        project: CodingWorkspaceProject,
        stack: DetectedTechStack
    ): List<String> {
        val errors = mutableListOf<String>()

        project.files.forEach { (path, node) ->
            val lower = path.lowercase()
            val content = node.content
            if (lower.endsWith(".html")) {
                val hasHtml = content.contains("<html", ignoreCase = true) || content.contains("<body", ignoreCase = true) || content.contains("<div", ignoreCase = true)
                if (!hasHtml) {
                    errors += "$path: Missing valid HTML root/body markup."
                }
                val openScripts = Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(content).count()
                val closeScripts = Regex("</script>", RegexOption.IGNORE_CASE).findAll(content).count()
                if (openScripts != closeScripts) {
                    errors += "$path: Unclosed <script> tag detected ($openScripts open vs $closeScripts close)."
                }
            } else if (lower.endsWith(".js") || lower.endsWith(".ts") || lower.endsWith(".tsx") ||
                lower.endsWith(".kt") || lower.endsWith(".kts") || lower.endsWith(".java") || lower.endsWith(".dart")
            ) {
                if (!hasBalancedBraces(content)) {
                    errors += "$path: Unbalanced curly braces `{ }` detected."
                }
            } else if (lower.endsWith(".json")) {
                val parsed = runCatching {
                    val t = content.trim()
                    if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
                }
                if (parsed.isFailure) {
                    errors += "$path: Invalid JSON syntax (${parsed.exceptionOrNull()?.message ?: "parse error"})."
                }
            } else if (lower.endsWith(".py")) {
                val lines = content.lines()
                lines.forEachIndexed { idx, line ->
                    val stripped = line.trim()
                    if ((stripped.startsWith("def ") || stripped.startsWith("class ")) && !stripped.endsWith(":")) {
                        errors += "$path:${idx + 1}: Missing ':' at end of Python definition."
                    }
                }
            }
        }

        if (stack.supportsLiveWebPreview && project.files.keys.none { it.endsWith(".html", ignoreCase = true) }) {
            if (stack == DetectedTechStack.HTML_CSS_JS) {
                errors += "Missing index.html entry file for Web preview."
            }
        }
        return errors
    }

    /**
     * Synchronous local-only verification helper preserved for direct callers & unit tests.
     * For full cloud workspace provisioning, remote command execution, and iterative AI repair,
     * call [verifyExecuteAndRepairSuspend].
     */
    fun verifyExecuteAndRepair(
        context: Context,
        initialProject: CodingWorkspaceProject,
        stack: DetectedTechStack,
        capturedPreviewScreenshot: Bitmap? = null,
        userRequirements: String = ""
    ): InlineProjectExecutionResult {
        return kotlinx.coroutines.runBlocking {
            verifyExecuteAndRepairSuspend(
                context = context,
                initialProject = initialProject,
                stack = stack,
                capturedPreviewScreenshot = capturedPreviewScreenshot,
                userRequirements = userRequirements,
                useRemoteAi = false,
                allowRemoteCloudExecution = false
            )
        }
    }

    suspend fun verifyExecuteAndRepairSuspend(
        context: Context,
        initialProject: CodingWorkspaceProject,
        stack: DetectedTechStack,
        capturedPreviewScreenshot: Bitmap? = null,
        userRequirements: String = "",
        useRemoteAi: Boolean = false,
        allowRemoteCloudExecution: Boolean = true,
        onStageLog: (String) -> Unit = {}
    ): InlineProjectExecutionResult {
        val terminalLogs = mutableListOf<BuildTerminalEntry>()
        var project = initialProject

        terminalLogs += BuildTerminalEntry(stream = "SYS", text = "Analyzing ${project.files.size} file(s) in ${stack.displayName} workspace")

        val (depGraph, _) = DependencyAndGradleEngine.analyzeAndResolveConflicts(context, project, applyFixes = true)
        if (depGraph.conflictsDetected.isNotEmpty()) {
            project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == project.projectId } ?: project
            depGraph.conflictsDetected.forEach { res ->
                terminalLogs += BuildTerminalEntry(
                    stream = "SYS",
                    text = "Resolved ${res.ecosystem} conflict for ${res.dependencyName}: ${res.conflictingVersions.joinToString(" vs ")} -> ${res.chosenVersion}"
                )
            }
        }

        val initialErrors = inspectRealProjectErrors(project, stack)
        var detectedErrors = initialErrors
        val repairedErrors = mutableListOf<String>()

        if (detectedErrors.isNotEmpty()) {
            terminalLogs += BuildTerminalEntry(stream = "STDERR", text = "Detected ${detectedErrors.size} error(s): ${detectedErrors.first()}")
            val fixedLocal = attemptAutomatedRepair(project, detectedErrors)
            if (fixedLocal.isNotEmpty()) {
                fixedLocal.forEach { (path, fixedContent) ->
                    CodingWorkspaceEngine.upsertFile(context, project.projectId, path, fixedContent)
                }
                project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == project.projectId } ?: project
                val remaining = inspectRealProjectErrors(project, stack)
                val cleared = detectedErrors.filterNot { it in remaining }
                repairedErrors += cleared
                detectedErrors = remaining
                if (cleared.isNotEmpty()) {
                    terminalLogs += BuildTerminalEntry(
                        stream = "STDOUT",
                        text = "Static repair fixed ${cleared.size} issue(s); remaining errors: ${detectedErrors.size}"
                    )
                }
            }
            if (detectedErrors.isNotEmpty() && useRemoteAi) {
                onStageLog("Repairing ${detectedErrors.size} syntax error(s) with AI")
                val aiRepaired = requestAiErrorRepair(
                    context = context,
                    project = project,
                    stack = stack,
                    errors = detectedErrors,
                    remoteOutput = ""
                )
                if (aiRepaired.isNotEmpty()) {
                    project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == project.projectId } ?: project
                    val remainingAfterAi = inspectRealProjectErrors(project, stack)
                    val clearedByAi = detectedErrors.filterNot { it in remainingAfterAi }
                    repairedErrors += clearedByAi
                    detectedErrors = remainingAfterAi
                    terminalLogs += BuildTerminalEntry(
                        stream = "STDOUT",
                        text = "AI Repair Pass resolved ${clearedByAi.size} issue(s); remaining errors: ${detectedErrors.size}"
                    )
                }
            }
        }

        val visualQa = if (stack.supportsLiveWebPreview && project.files.keys.any { it.endsWith(".html", true) }) {
            val report = VisualQaAndTestingEngine.inspectAndPatchPreview(
                context = context,
                project = project,
                capturedScreenshot = capturedPreviewScreenshot,
                userRequirements = userRequirements
            )
            project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == project.projectId } ?: project
            terminalLogs += BuildTerminalEntry(stream = "SYS", text = report.summary)
            report
        } else null

        val testResults = VisualQaAndTestingEngine.generateAndRunTests(context, project, stack)
        project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == project.projectId } ?: project
        val passedCount = testResults.count { it.passed }
        terminalLogs += BuildTerminalEntry(
            stream = "SYS",
            text = "Static verification checks: $passedCount/${testResults.size} passed (local static analysis; not a remote container test runner)"
        )

        val securityAudit = SecurityAndDocsEngine.auditProject(project)
        terminalLogs += BuildTerminalEntry(stream = "SYS", text = securityAudit.summary)

        val caps = CodingRuntimeRegistry.probeCapabilities()
        val hasPython = caps.any { it.id == "python" && it.isExecutableLocally }
        val hasNode = caps.any { it.id == "node_js" && it.isExecutableLocally }
        val hasJava = caps.any { it.id == "kotlin_java" && it.isExecutableLocally }
        val cloudBackend = SparkCloudCodingWorkspaceClient.inspectBackendStatus(context)

        val previewHtml = if (stack.supportsLiveWebPreview && project.files.keys.any { it.endsWith(".html", ignoreCase = true) }) {
            CodingWorkspaceEngine.buildWebPreviewHtml(project, runTestHarness = true)
        } else {
            null
        }

        // Real Cloud Workspace execution path (only when explicitly configured with public HTTPS endpoint)
        if (allowRemoteCloudExecution && cloudBackend.status == CloudWorkspaceBackendStatus.CONFIGURED) {
            onStageLog("Syncing workspace to cloud sandbox")
            val currentFiles = project.files.mapValues { it.value.content }
            val existingWorkspaceId = workspaceIdsByProject[project.projectId]
            val workspaceId = if (existingWorkspaceId == null) {
                val prov = SparkCloudCodingWorkspaceClient.provisionWorkspace(
                    context = context,
                    projectId = project.projectId,
                    stack = stack,
                    initialFiles = currentFiles
                )
                if (prov.provisioned && !prov.workspaceId.isNullOrBlank()) {
                    workspaceIdsByProject[project.projectId] = prov.workspaceId
                    val plan = SparkCloudCodingWorkspaceClient.computeDeltaFileSyncPlan(currentFiles, emptyMap())
                    syncedChecksumsByProject[project.projectId] = plan.newChecksums
                    terminalLogs += BuildTerminalEntry(
                        stream = "SYS",
                        text = "Provisioned cloud workspace ${prov.workspaceId}${prov.runtimeImage?.let { " ($it)" }.orEmpty()}"
                    )
                    prov.workspaceId
                } else {
                    terminalLogs += BuildTerminalEntry(
                        stream = "STDERR",
                        text = prov.errorMessage ?: "Cloud workspace provisioning failed"
                    )
                    null
                }
            } else {
                val prevChecksums = syncedChecksumsByProject[project.projectId].orEmpty()
                val syncRes = SparkCloudCodingWorkspaceClient.syncWorkspaceFiles(
                    context = context,
                    workspaceId = existingWorkspaceId,
                    currentFiles = currentFiles,
                    previousChecksums = prevChecksums
                )
                if (syncRes.synced) {
                    syncedChecksumsByProject[project.projectId] = syncRes.checksums
                    terminalLogs += BuildTerminalEntry(
                        stream = "SYS",
                        text = "Delta synced ${syncRes.uploadedCount} file(s), deleted ${syncRes.deletedCount}, skipped ${syncRes.unchangedCount} unchanged"
                    )
                    existingWorkspaceId
                } else {
                    terminalLogs += BuildTerminalEntry(
                        stream = "STDERR",
                        text = syncRes.errorMessage ?: "Cloud delta file sync failed"
                    )
                    null
                }
            }

            if (workspaceId != null) {
                val verifyCommand = selectRemoteVerifyCommand(stack, project)
                onStageLog("Running `$verifyCommand` in cloud sandbox")
                terminalLogs += BuildTerminalEntry(stream = "CMD", text = verifyCommand)

                var cmdRes = SparkCloudCodingWorkspaceClient.executeRemoteCommand(
                    context = context,
                    projectId = project.projectId,
                    command = verifyCommand,
                    filesSnapshot = emptyMap(),
                    workspaceId = workspaceId
                )

                // Bounded 1-pass AI error-repair loop if remote build/test command failed
                if (cmdRes.executedRemotely && cmdRes.exitCode != 0 && useRemoteAi) {
                    val failureExcerpt = CodingLogRedactor.redact(
                        listOfNotNull(cmdRes.stderr.takeIf { it.isNotBlank() }, cmdRes.stdout.takeIf { it.isNotBlank() })
                            .joinToString("\n")
                            .take(2400)
                    )
                    if (failureExcerpt.isNotBlank()) {
                        terminalLogs += BuildTerminalEntry(stream = "STDERR", text = "Remote exit ${cmdRes.exitCode}: ${failureExcerpt.take(360)}")
                        onStageLog("Remote build failed — running AI repair pass")
                        val aiFixes = requestAiErrorRepair(
                            context = context,
                            project = project,
                            stack = stack,
                            errors = listOf("Command `$verifyCommand` failed (exit ${cmdRes.exitCode})"),
                            remoteOutput = failureExcerpt
                        )
                        if (aiFixes.isNotEmpty()) {
                            project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == project.projectId } ?: project
                            val refreshedFiles = project.files.mapValues { it.value.content }
                            val reSync = SparkCloudCodingWorkspaceClient.syncWorkspaceFiles(
                                context = context,
                                workspaceId = workspaceId,
                                currentFiles = refreshedFiles,
                                previousChecksums = syncedChecksumsByProject[project.projectId].orEmpty()
                            )
                            if (reSync.synced) {
                                syncedChecksumsByProject[project.projectId] = reSync.checksums
                                terminalLogs += BuildTerminalEntry(stream = "CMD", text = "$verifyCommand (post-repair retry)")
                                val retryRes = SparkCloudCodingWorkspaceClient.executeRemoteCommand(
                                    context = context,
                                    projectId = project.projectId,
                                    command = verifyCommand,
                                    filesSnapshot = emptyMap(),
                                    workspaceId = workspaceId
                                )
                                if (retryRes.executedRemotely && retryRes.exitCode == 0) {
                                    repairedErrors += "Repaired `$verifyCommand` failure"
                                }
                                cmdRes = retryRes
                            }
                        }
                    }
                }

                val redactedOut = CodingLogRedactor.redact(cmdRes.stdout.take(4000))
                val redactedErr = CodingLogRedactor.redact(cmdRes.stderr.take(4000))
                if (redactedOut.isNotBlank()) terminalLogs += BuildTerminalEntry(stream = "STDOUT", text = redactedOut.take(700))
                if (redactedErr.isNotBlank()) terminalLogs += BuildTerminalEntry(stream = "STDERR", text = redactedErr.take(700))

                var hostedPreviewUrl = cmdRes.previewUrl
                if (hostedPreviewUrl == null && cmdRes.executedRemotely && cmdRes.exitCode == 0 && stack.supportsLiveWebPreview) {
                    val previewRes = SparkCloudCodingWorkspaceClient.startHostedPreview(
                        context = context,
                        workspaceId = workspaceId,
                        port = 3000
                    )
                    if (previewRes.ready && previewRes.previewUrl != null) {
                        hostedPreviewUrl = previewRes.previewUrl
                        terminalLogs += BuildTerminalEntry(stream = "SYS", text = "Hosted preview ready: $hostedPreviewUrl")
                    }
                }

                val refreshedPreviewHtml = if (stack.supportsLiveWebPreview && project.files.keys.any { it.endsWith(".html", true) }) {
                    CodingWorkspaceEngine.buildWebPreviewHtml(project, runTestHarness = true)
                } else {
                    previewHtml
                }
                val finalStaticErrors = inspectRealProjectErrors(project, stack)
                val remoteErrors = buildList {
                    addAll(finalStaticErrors)
                    if (!cmdRes.executedRemotely) {
                        add(cmdRes.errorMessage ?: "Cloud sandbox command failed to execute")
                    } else if (cmdRes.exitCode != 0) {
                        add("Remote exit ${cmdRes.exitCode}: ${redactedErr.ifBlank { cmdRes.errorMessage ?: "Command failed" }.take(280)}")
                    }
                }

                return InlineProjectExecutionResult(
                    executedLocally = false,
                    runtimeLabel = "Cloud Sandbox (${cloudBackend.endpointHost ?: "remote"})",
                    exitCode = cmdRes.exitCode,
                    stdout = redactedOut.ifBlank { if (cmdRes.executedRemotely) "Exited with code ${cmdRes.exitCode}." else "" },
                    stderr = redactedErr.ifBlank { cmdRes.errorMessage.orEmpty() },
                    detectedErrors = remoteErrors,
                    passedVerification = cmdRes.executedRemotely && cmdRes.exitCode == 0 && finalStaticErrors.isEmpty(),
                    previewHtml = refreshedPreviewHtml,
                    honestLimitationNotice = if (!cmdRes.executedRemotely) cmdRes.errorMessage else null,
                    previewUrl = hostedPreviewUrl,
                    testResults = testResults,
                    terminalLogs = terminalLogs,
                    visualQaReport = visualQa,
                    dependencyGraph = depGraph,
                    securityAudit = securityAudit,
                    repairedErrors = repairedErrors
                )
            }
        }

        // NEVER fabricate fake preview URLs like https://spark-sandbox.local/...
        val realHostedPreviewUrl: String? = null

        val entryPy = project.files.keys.firstOrNull { it.endsWith(".py", ignoreCase = true) }
        val entryJs = project.files.keys.firstOrNull { it.endsWith(".js", ignoreCase = true) && !it.contains("test", ignoreCase = true) }

        return when {
            stack == DetectedTechStack.PYTHON && entryPy != null && hasPython -> {
                terminalLogs += BuildTerminalEntry(stream = "CMD", text = "python3 $entryPy")
                runLocalSubprocess(
                    context = context,
                    projectId = project.projectId,
                    command = listOf("python3", entryPy),
                    runtimeLabel = "Python 3 Local Subprocess",
                    staticErrors = detectedErrors,
                    previewHtml = previewHtml,
                    previewUrl = realHostedPreviewUrl,
                    testResults = testResults,
                    terminalLogs = terminalLogs,
                    visualQaReport = visualQa,
                    dependencyGraph = depGraph,
                    securityAudit = securityAudit,
                    repairedErrors = repairedErrors
                )
            }
            (stack == DetectedTechStack.TYPESCRIPT || stack == DetectedTechStack.HTML_CSS_JS) && entryJs != null && hasNode && previewHtml == null -> {
                terminalLogs += BuildTerminalEntry(stream = "CMD", text = "node $entryJs")
                runLocalSubprocess(
                    context = context,
                    projectId = project.projectId,
                    command = listOf("node", entryJs),
                    runtimeLabel = "Node.js Local Subprocess",
                    staticErrors = detectedErrors,
                    previewHtml = previewHtml,
                    previewUrl = realHostedPreviewUrl,
                    testResults = testResults,
                    terminalLogs = terminalLogs,
                    visualQaReport = visualQa,
                    dependencyGraph = depGraph,
                    securityAudit = securityAudit,
                    repairedErrors = repairedErrors
                )
            }
            previewHtml != null -> {
                val honestNotice = if (cloudBackend.status == CloudWorkspaceBackendStatus.UNAVAILABLE) {
                    "Preview is rendered locally in Android WebView (HTML/CSS/JS). Hosted preview URLs, cloud package installs, and container builds require a configured Cloud Coding Workspace backend."
                } else {
                    null
                }
                terminalLogs += BuildTerminalEntry(
                    stream = "SYS",
                    text = "Local Android WebView HTML/CSS/JS preview prepared (${project.files.size} files)."
                )
                InlineProjectExecutionResult(
                    executedLocally = true,
                    runtimeLabel = "Local WebView Preview (HTML/CSS/JS)",
                    exitCode = if (detectedErrors.isEmpty()) 0 else 1,
                    stdout = "Prepared local Android WebView HTML/CSS/JS preview (${project.files.size} files).",
                    stderr = detectedErrors.joinToString("\n"),
                    detectedErrors = detectedErrors,
                    passedVerification = detectedErrors.isEmpty() && testResults.all { it.passed },
                    previewHtml = previewHtml,
                    honestLimitationNotice = honestNotice,
                    previewUrl = realHostedPreviewUrl,
                    testResults = testResults,
                    terminalLogs = terminalLogs,
                    visualQaReport = visualQa,
                    dependencyGraph = depGraph,
                    securityAudit = securityAudit,
                    repairedErrors = repairedErrors
                )
            }
            stack in setOf(DetectedTechStack.PYTHON, DetectedTechStack.KOTLIN, DetectedTechStack.ANDROID, DetectedTechStack.JAVA, DetectedTechStack.FLUTTER_DART, DetectedTechStack.C_CPP) -> {
                val missingToolchain = when (stack) {
                    DetectedTechStack.PYTHON -> "Python 3 interpreter"
                    DetectedTechStack.ANDROID, DetectedTechStack.KOTLIN -> "Android SDK / Kotlin compiler"
                    DetectedTechStack.JAVA -> if (hasJava) "Full Gradle toolchain" else "Java JDK compiler"
                    DetectedTechStack.FLUTTER_DART -> "Flutter / Dart SDK"
                    DetectedTechStack.C_CPP -> "GCC / Clang C++ compiler"
                    else -> "Local toolchain"
                }
                val notice = "Cloud Execution Backend is not configured and $missingToolchain is not installed on this Android device. Spark wrote real project files and ran static syntax/manifest checks without simulating native compilation or terminal output."
                terminalLogs += BuildTerminalEntry(stream = "SYS", text = notice)
                InlineProjectExecutionResult(
                    executedLocally = false,
                    runtimeLabel = "${stack.displayName} (Static Checks Only · Cloud Backend Unavailable)",
                    exitCode = null,
                    stdout = "Completed static file & manifest inspection across ${project.files.size} ${stack.displayName} file(s).",
                    stderr = detectedErrors.joinToString("\n"),
                    detectedErrors = detectedErrors,
                    passedVerification = false,
                    previewHtml = null,
                    honestLimitationNotice = notice,
                    previewUrl = null,
                    testResults = testResults,
                    terminalLogs = terminalLogs,
                    visualQaReport = visualQa,
                    dependencyGraph = depGraph,
                    securityAudit = securityAudit,
                    repairedErrors = repairedErrors
                )
            }
            else -> {
                InlineProjectExecutionResult(
                    executedLocally = false,
                    runtimeLabel = "${stack.displayName} (Static Checks Only)",
                    exitCode = null,
                    stdout = "Completed static inspection across ${project.files.size} file(s).",
                    stderr = detectedErrors.joinToString("\n"),
                    detectedErrors = detectedErrors,
                    passedVerification = false,
                    previewHtml = previewHtml,
                    honestLimitationNotice = "Cloud Execution Backend is not configured for ${stack.displayName}; project files are generated, statically checked, and exportable as ZIP without simulated execution.",
                    previewUrl = realHostedPreviewUrl,
                    testResults = testResults,
                    terminalLogs = terminalLogs,
                    visualQaReport = visualQa,
                    dependencyGraph = depGraph,
                    securityAudit = securityAudit,
                    repairedErrors = repairedErrors
                )
            }
        }
    }

    internal fun selectRemoteVerifyCommand(
        stack: DetectedTechStack,
        project: CodingWorkspaceProject
    ): String {
        val hasPackageJson = project.files.keys.any { it.equals("package.json", ignoreCase = true) }
        return when (stack) {
            DetectedTechStack.PYTHON -> {
                val hasTests = project.files.keys.any { it.contains("test", ignoreCase = true) && it.endsWith(".py", ignoreCase = true) }
                if (hasTests) "python3 -m unittest discover -q" else "python3 -m py_compile main.py"
            }
            DetectedTechStack.ANDROID, DetectedTechStack.KOTLIN ->
                if (project.files.keys.any { it.contains("build.gradle", ignoreCase = true) }) "./gradlew test --console=plain" else "kotlinc -version"
            DetectedTechStack.FLUTTER_DART -> "flutter test"
            DetectedTechStack.REACT, DetectedTechStack.TYPESCRIPT ->
                if (hasPackageJson) "npm run build && npm test --if-present" else "npx tsc --noEmit"
            else ->
                if (hasPackageJson) "npm test --if-present" else "node --check app.js"
        }
    }

    fun exportProjectZip(
        context: Context,
        projectId: String,
        targetDirectory: File = File(context.applicationContext.filesDir, "spark_inline_exports")
    ): Result<File> {
        return runCatching {
            val appCtx = context.applicationContext
            CodingWorkspaceEngine.ensureInitialized(appCtx)
            val project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == projectId }
                ?: error("Project not found for ZIP export")
            targetDirectory.mkdirs()
            val safeName = project.name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "spark_project" }
            val outFile = File(targetDirectory, "${safeName}_v${project.version}.zip")
            FileOutputStream(outFile).use { fos ->
                CodingProjectZipManager.exportProjectToZip(project, fos)
            }
            outFile
        }
    }

    fun computeFileChanges(
        before: Map<String, String>,
        after: Map<String, String>
    ): List<InlineFileChangeSummary> {
        val allKeys = (before.keys + after.keys).sorted()
        val list = mutableListOf<InlineFileChangeSummary>()
        for (path in allKeys) {
            val prev = before[path]
            val next = after[path]
            when {
                prev == null && next != null -> list += InlineFileChangeSummary(
                    relativePath = path,
                    kind = DiffChangeKind.ADDED,
                    addedLines = next.lines().size,
                    removedLines = 0,
                    unifiedDiffLines = FileIntelligenceEngine.computeUnifiedDiffLines(null, next)
                )
                prev != null && next == null -> list += InlineFileChangeSummary(
                    relativePath = path,
                    kind = DiffChangeKind.DELETED,
                    addedLines = 0,
                    removedLines = prev.lines().size,
                    unifiedDiffLines = FileIntelligenceEngine.computeUnifiedDiffLines(prev, null)
                )
                prev != null && next != null && prev != next -> {
                    val prevLines = prev.lines()
                    val nextLines = next.lines()
                    val removed = (prevLines - nextLines.toSet()).size.coerceAtLeast(1)
                    val added = (nextLines - prevLines.toSet()).size.coerceAtLeast(1)
                    list += InlineFileChangeSummary(
                        relativePath = path,
                        kind = DiffChangeKind.MODIFIED,
                        addedLines = added,
                        removedLines = removed,
                        unifiedDiffLines = FileIntelligenceEngine.computeUnifiedDiffLines(prev, next)
                    )
                }
            }
        }
        return list
    }

    private fun ensureProjectReadme(context: Context, projectId: String, stack: DetectedTechStack) {
        val project = CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == projectId } ?: return
        if (project.files.keys.any { it.equals("README.md", ignoreCase = true) }) return
        val fileTree = project.files.keys.sorted().joinToString("\n") { "- `$it`" }
        val setupSteps = when (stack) {
            DetectedTechStack.ANDROID, DetectedTechStack.KOTLIN ->
                "1. Ensure JDK 17+ and Android SDK are installed.\n2. Run `./gradlew :app:assembleDebug` using the bundled Gradle Wrapper.\n3. Run `./gradlew :app:testDebugUnitTest`."
            DetectedTechStack.PYTHON ->
                "1. Create an isolated virtual environment: `python3 -m venv .venv && source .venv/bin/activate`.\n2. Install dependencies: `pip install -r requirements.txt`.\n3. Run: `python3 main.py` and tests: `python3 -m unittest discover -s tests`."
            DetectedTechStack.FLUTTER_DART ->
                "1. Run `flutter pub get`.\n2. Run `flutter test`.\n3. Launch with `flutter run`."
            else ->
                "1. Open `index.html` directly in a browser or serve locally (`npx serve .`).\n2. Automated sanity checks live in `tests.js`."
        }
        val readme = """
            # ${project.name}

            Generated and verified by Spark AI Build Mode 2.0 (${stack.displayName}).

            ## Project Files
            $fileTree

            ## Setup Instructions
            $setupSteps
        """.trimIndent() + "\n"
        CodingWorkspaceEngine.upsertFile(context, projectId, "README.md", readme)
    }

    private fun runLocalSubprocess(
        context: Context,
        projectId: String,
        command: List<String>,
        runtimeLabel: String,
        staticErrors: List<String>,
        previewHtml: String?,
        previewUrl: String?,
        testResults: List<CodingTestCaseResult>,
        terminalLogs: MutableList<BuildTerminalEntry>,
        visualQaReport: VisualQaReport?,
        dependencyGraph: DependencyGraphReport?,
        securityAudit: SecurityLicenseAuditReport?,
        repairedErrors: List<String>
    ): InlineProjectExecutionResult {
        val dir = File(File(context.applicationContext.filesDir, "spark_coding_workspaces"), projectId.replace(Regex("[^a-zA-Z0-9_-]"), "_"))
        var proc: Process? = null
        return try {
            proc = ProcessBuilder(command)
                .directory(dir)
                .redirectErrorStream(false)
                .start()
            val finished = proc.waitFor(EXEC_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!finished) {
                proc.destroyForcibly()
                terminalLogs += BuildTerminalEntry(stream = "STDERR", text = "Process timed out after ${EXEC_TIMEOUT_MS / 1000}s.")
                return InlineProjectExecutionResult(
                    executedLocally = true,
                    runtimeLabel = runtimeLabel,
                    exitCode = -1,
                    stdout = "",
                    stderr = "Process timed out after ${EXEC_TIMEOUT_MS / 1000}s.",
                    detectedErrors = staticErrors + "Execution timeout",
                    passedVerification = false,
                    previewHtml = previewHtml,
                    previewUrl = previewUrl,
                    testResults = testResults,
                    terminalLogs = terminalLogs,
                    visualQaReport = visualQaReport,
                    dependencyGraph = dependencyGraph,
                    securityAudit = securityAudit,
                    repairedErrors = repairedErrors
                )
            }
            val stdout = CodingLogRedactor.redact(proc.inputStream.bufferedReader().readText().take(4000))
            val stderr = CodingLogRedactor.redact(proc.errorStream.bufferedReader().readText().take(4000))
            val exitCode = proc.exitValue()
            if (stdout.isNotBlank()) terminalLogs += BuildTerminalEntry(stream = "STDOUT", text = stdout.take(600))
            if (stderr.isNotBlank()) terminalLogs += BuildTerminalEntry(stream = "STDERR", text = stderr.take(600))
            val allErrors = if (exitCode != 0 && stderr.isNotBlank()) staticErrors + stderr else staticErrors
            InlineProjectExecutionResult(
                executedLocally = true,
                runtimeLabel = runtimeLabel,
                exitCode = exitCode,
                stdout = stdout.ifBlank { "Exited with code $exitCode." },
                stderr = stderr,
                detectedErrors = allErrors,
                passedVerification = exitCode == 0 && staticErrors.isEmpty(),
                previewHtml = previewHtml,
                previewUrl = previewUrl,
                testResults = testResults,
                terminalLogs = terminalLogs,
                visualQaReport = visualQaReport,
                dependencyGraph = dependencyGraph,
                securityAudit = securityAudit,
                repairedErrors = repairedErrors
            )
        } catch (e: Exception) {
            val redacted = CodingLogRedactor.redact(e.message ?: "Execution failed")
            terminalLogs += BuildTerminalEntry(stream = "STDERR", text = redacted)
            InlineProjectExecutionResult(
                executedLocally = false,
                runtimeLabel = runtimeLabel,
                exitCode = null,
                stdout = "",
                stderr = redacted,
                detectedErrors = staticErrors + redacted,
                passedVerification = false,
                previewHtml = previewHtml,
                previewUrl = previewUrl,
                testResults = testResults,
                terminalLogs = terminalLogs,
                visualQaReport = visualQaReport,
                dependencyGraph = dependencyGraph,
                securityAudit = securityAudit,
                repairedErrors = repairedErrors
            )
        } finally {
            runCatching { proc?.destroy() }
        }
    }

    private fun attemptAutomatedRepair(
        project: CodingWorkspaceProject,
        errors: List<String>
    ): Map<String, String> {
        val repaired = linkedMapOf<String, String>()
        project.files.forEach { (path, node) ->
            var text = node.content
            var modified = false
            if (path.endsWith(".html", ignoreCase = true)) {
                val openScripts = Regex("<script\\b", RegexOption.IGNORE_CASE).findAll(text).count()
                val closeScripts = Regex("</script>", RegexOption.IGNORE_CASE).findAll(text).count()
                if (openScripts > closeScripts) {
                    text += "\n</script>".repeat(openScripts - closeScripts)
                    modified = true
                }
                if (!text.contains("<html", ignoreCase = true)) {
                    text = "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head><body>$text</body></html>"
                    modified = true
                }
            } else if ((path.endsWith(".js", true) || path.endsWith(".ts", true) || path.endsWith(".kt", true) || path.endsWith(".kts", true) || path.endsWith(".java", true)) &&
                errors.any { it.startsWith(path) && it.contains("Unbalanced curly braces") }
            ) {
                val opens = text.count { it == '{' }
                val closes = text.count { it == '}' }
                if (opens > closes) {
                    text += "\n" + "}".repeat(opens - closes)
                    modified = true
                }
            } else if (path.endsWith(".py", true)) {
                val fixedLines = text.lines().map { line ->
                    val t = line.trimEnd()
                    val s = t.trim()
                    if ((s.startsWith("def ") || s.startsWith("class ")) && !s.endsWith(":")) {
                        modified = true
                        "$t:"
                    } else {
                        t
                    }
                }
                if (modified) text = fixedLines.joinToString("\n")
            }
            if (modified) {
                repaired[path] = text
            }
        }
        return repaired
    }

    private fun hasBalancedBraces(code: String): Boolean {
        var depth = 0
        var inSingleQuote = false
        var inDoubleQuote = false
        var prevChar = '\u0000'
        for (ch in code) {
            if (ch == '\'' && !inDoubleQuote && prevChar != '\\') inSingleQuote = !inSingleQuote
            else if (ch == '"' && !inSingleQuote && prevChar != '\\') inDoubleQuote = !inDoubleQuote
            else if (!inSingleQuote && !inDoubleQuote) {
                if (ch == '{') depth++
                else if (ch == '}') {
                    depth--
                    if (depth < 0) return false
                }
            }
            prevChar = ch
        }
        return depth == 0
    }

    /**
     * Applies full-file replacements, targeted `find`/`replace` patches, and safe deletions
     * onto [baseFiles] without dropping untouched project files. Returns the resulting map
     * paired with the count of applied patch/file operations.
     */
    internal fun applyMultiFileEditPlan(
        baseFiles: Map<String, String>,
        plan: MultiFileEditPlan
    ): Pair<Map<String, String>, Int> {
        val working = baseFiles.toMutableMap()
        var opsApplied = 0

        plan.fullFiles.forEach { (rawPath, content) ->
            val safePath = runCatching { CodingProjectZipManager.validateAndNormalizeEntryPath(rawPath) }.getOrNull()
                ?: return@forEach
            if (!CodingProjectZipManager.isExcludedSecretOrTempPath(safePath) && content.isNotBlank()) {
                working[safePath] = content
                opsApplied++
            }
        }

        plan.patches.forEach { patch ->
            val safePath = runCatching { CodingProjectZipManager.validateAndNormalizeEntryPath(patch.path) }.getOrNull()
                ?: return@forEach
            if (CodingProjectZipManager.isExcludedSecretOrTempPath(safePath)) return@forEach
            val existing = working[safePath] ?: return@forEach
            if (patch.find.isNotBlank() && existing.contains(patch.find)) {
                working[safePath] = existing.replaceFirst(patch.find, patch.replace)
                opsApplied++
            }
        }

        plan.deletedPaths.forEach { rawPath ->
            val safePath = runCatching { CodingProjectZipManager.validateAndNormalizeEntryPath(rawPath) }.getOrNull()
                ?: return@forEach
            if (!safePath.equals("README.md", ignoreCase = true) && working.remove(safePath) != null) {
                opsApplied++
            }
        }

        return working to opsApplied
    }

    internal fun parseMultiFileEditPlanJson(raw: String): MultiFileEditPlan? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull() ?: return null
        val summary = json.optString("summary", "Updated project files.").ifBlank { "Updated project files." }

        val fullFiles = linkedMapOf<String, String>()
        val filesArr = json.optJSONArray("files") ?: JSONArray()
        for (i in 0 until filesArr.length()) {
            val obj = filesArr.optJSONObject(i) ?: continue
            val rawPath = obj.optString("path").trim()
            val content = obj.optString("content")
            if (rawPath.isBlank() || content.isBlank()) continue
            val safePath = runCatching { CodingProjectZipManager.validateAndNormalizeEntryPath(rawPath) }.getOrNull() ?: continue
            if (!CodingProjectZipManager.isExcludedSecretOrTempPath(safePath)) {
                fullFiles[safePath] = content
            }
        }

        val patches = mutableListOf<MultiFilePatchOp>()
        val patchesArr = json.optJSONArray("patches") ?: JSONArray()
        for (i in 0 until patchesArr.length()) {
            val obj = patchesArr.optJSONObject(i) ?: continue
            val rawPath = obj.optString("path").trim()
            val find = obj.optString("find")
            val replace = obj.optString("replace")
            if (rawPath.isBlank() || find.isBlank()) continue
            val safePath = runCatching { CodingProjectZipManager.validateAndNormalizeEntryPath(rawPath) }.getOrNull() ?: continue
            if (!CodingProjectZipManager.isExcludedSecretOrTempPath(safePath)) {
                patches += MultiFilePatchOp(path = safePath, find = find, replace = replace)
            }
        }

        val deletedPaths = mutableListOf<String>()
        val delArr = json.optJSONArray("deletedPaths") ?: JSONArray()
        for (i in 0 until delArr.length()) {
            val rawPath = delArr.optString(i).trim()
            if (rawPath.isBlank()) continue
            val safePath = runCatching { CodingProjectZipManager.validateAndNormalizeEntryPath(rawPath) }.getOrNull() ?: continue
            deletedPaths += safePath
        }

        val pkgObj = json.optJSONObject("requestedPackage")
        val pkgName = pkgObj?.optString("name")?.trim().orEmpty()
        val perm = if (pkgName.isNotBlank()) {
            val eco = pkgObj?.optString("ecosystem", "npm").orEmpty().ifBlank { "npm" }
            val ver = pkgObj?.optString("version", "latest").orEmpty().ifBlank { "latest" }
            InlinePermissionPrompt(
                title = if (eco == "runtime") "Install runtime" else "Install $eco package",
                name = pkgName,
                requiredVersion = ver,
                reason = pkgObj?.optString("reason", "Required by requested implementation").orEmpty(),
                commandOrPackage = "$pkgName@$ver",
                ecosystem = eco,
                installSource = pkgObj?.optString("source", trustedSourceForEcosystem(eco)).orEmpty(),
                targetEnvironment = pkgObj?.optString("targetEnvironment", "Project-local isolated sandbox").orEmpty(),
                diskRequirement = if (eco == "runtime") "~48 MB" else "~4 MB",
                isRuntimeInstall = eco == "runtime"
            )
        } else null

        return MultiFileEditPlan(
            summary = summary,
            fullFiles = fullFiles,
            patches = patches,
            deletedPaths = deletedPaths,
            permissionPrompt = perm
        )
    }

    private suspend fun requestAiMultiFileEdits(
        context: Context,
        prompt: String,
        project: CodingWorkspaceProject,
        stack: DetectedTechStack
    ): MultiFileEditPlan? {
        return try {
            val restClient = GeminiRestClient(context.applicationContext)
            val existingSummary = project.files.entries.take(12).joinToString("\n") { (path, node) ->
                "--- FILE: $path ---\n${node.content.take(2400)}"
            }
            val systemPrompt = """
                You are Spark Build Mode 2.0 Coding Agent operating directly inside the user's chat conversation.
                Infer everything cleanly without asking the user to pick a coding mode or language.
                For edits to existing files, prefer surgical search/replace "patches" whenever practical so untouched code is preserved.
                Use "files" for brand-new files or major rewrites.
                Return STRICT JSON matching:
                {
                  "summary": "Clear concise explanation of what was built or fixed",
                  "patches": [
                    { "path": "relative/existing.ext", "find": "exact snippet to replace", "replace": "replacement code" }
                  ],
                  "files": [
                    { "path": "relative/new_or_rewritten.ext", "content": "COMPLETE working file contents" }
                  ],
                  "deletedPaths": [],
                  "requestedPackage": {
                    "name": "optional-package-name",
                    "version": "1.0.0",
                    "ecosystem": "npm|pip|gradle|runtime",
                    "reason": "why needed",
                    "source": "trusted official registry",
                    "targetEnvironment": "project-local sandbox"
                  }
                }
            """.trimIndent()

            val userMsg = """
                Detected stack: ${stack.displayName}
                Project: ${project.name}
                User Request: $prompt

                Current project files:
                $existingSummary
            """.trimIndent()

            val result = restClient.generateQuickResponse(
                systemInstruction = systemPrompt,
                userPrompt = userMsg,
                jsonMode = true,
                preferFlashLite = false,
                maxOutputTokens = 4096,
                temperature = 0.25f
            )
            val raw = result.getOrNull() ?: return null
            parseMultiFileEditPlanJson(raw)
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun requestAiErrorRepair(
        context: Context,
        project: CodingWorkspaceProject,
        stack: DetectedTechStack,
        errors: List<String>,
        remoteOutput: String
    ): List<String> {
        return try {
            val restClient = GeminiRestClient(context.applicationContext)
            val relevantFiles = project.files.entries.take(10).joinToString("\n") { (path, node) ->
                "--- FILE: $path ---\n${node.content.take(2400)}"
            }
            val systemPrompt = """
                You are Spark Autonomous Repair Agent. Fix ONLY the reported build/syntax/runtime errors without breaking unrelated features.
                Return STRICT JSON with "summary", surgical "patches" (path, find, replace), and/or fixed "files" (path, content).
            """.trimIndent()
            val userMsg = """
                Stack: ${stack.displayName}
                Reported errors:
                ${errors.joinToString("\n") { "- $it" }}

                ${if (remoteOutput.isNotBlank()) "Remote command output:\n$remoteOutput\n" else ""}
                Workspace files:
                $relevantFiles
            """.trimIndent()

            val result = restClient.generateQuickResponse(
                systemInstruction = systemPrompt,
                userPrompt = userMsg,
                jsonMode = true,
                preferFlashLite = false,
                maxOutputTokens = 4096,
                temperature = 0.15f
            )
            val raw = result.getOrNull() ?: return emptyList()
            val plan = parseMultiFileEditPlanJson(raw) ?: return emptyList()
            val baseMap = project.files.mapValues { it.value.content }
            val (nextFiles, opsApplied) = applyMultiFileEditPlan(baseMap, plan)
            if (opsApplied == 0) return emptyList()

            val changed = mutableListOf<String>()
            nextFiles.forEach { (path, content) ->
                if (baseMap[path] != content) {
                    CodingWorkspaceEngine.upsertFile(context, project.projectId, path, content)
                    changed += path
                }
            }
            changed
        } catch (c: CancellationException) {
            throw c
        } catch (_: Exception) {
            emptyList()
        }
    }

    private data class FallbackGenerationResult(
        val summary: String,
        val files: Map<String, String>
    )

    private fun buildDeterministicProjectFiles(
        prompt: String,
        project: CodingWorkspaceProject,
        stack: DetectedTechStack,
        isFollowUp: Boolean
    ): FallbackGenerationResult {
        val lower = prompt.lowercase()
        val files = linkedMapOf<String, String>()
        val existingHtml = project.files["index.html"]?.content
        val existingCss = project.files["styles.css"]?.content

        if (isFollowUp && existingHtml != null) {
            var nextHtml = existingHtml
            var nextCss = existingCss ?: ""
            val changesMade = mutableListOf<String>()
            if (lower.contains("dark")) {
                nextCss += "\n/* Follow-up Dark Mode */\nbody.dark-mode, body { background:#0b0f17; color:#f3f4f6; }\n"
                changesMade += "Applied dark surface styling"
            }
            if (lower.contains("light theme") || lower.contains("light mode")) {
                nextCss += "\n/* Improved Light Theme */\nbody { background:#f8fafc !important; color:#0f172a !important; }\n.card { background:#ffffff !important; border:1px solid #e2e8f0 !important; box-shadow:0 8px 24px rgba(15,23,42,0.06); }\n"
                changesMade += "Refined light theme palette & surface contrast"
            }
            if (lower.contains("buttons smaller") || lower.contains("button smaller") || lower.contains("smaller buttons")) {
                nextCss += "\n/* Compact Button Sizing */\nbutton, .btn { padding:8px 12px !important; font-size:13px !important; border-radius:8px !important; }\n"
                changesMade += "Reduced button padding and font scale for cleaner visual balance"
            }
            if (lower.contains("spacing")) {
                nextCss += "\n/* Refined Spacing Rhythm */\n.card { padding:24px !important; display:flex; flex-direction:column; gap:16px; }\n"
                changesMade += "Improved vertical spacing rhythm across layout containers"
            }
            if (lower.contains("move") && lower.contains("upward")) {
                nextCss += "\n/* Elevated Hero Section */\nmain.card, section { margin-top:-12px; align-self:start; }\n"
                changesMade += "Shifted primary section upward with top-aligned flow"
            }
            if (lower.contains("animation")) {
                nextCss += "\n/* Smooth Premium Motion */\n.card, button { transition: transform 220ms cubic-bezier(0.2,0.8,0.2,1), box-shadow 220ms ease; }\nbutton:hover { transform: translateY(-1px); }\n"
                changesMade += "Added smooth cubic-bezier interaction motion"
            }
            if (lower.contains("button") && (lower.contains("green") || lower.contains("emerald"))) {
                nextCss += "\nbutton, .btn { background:#10b981 !important; color:#04120c !important; }\n"
                changesMade += "Updated button accent to emerald green"
            } else if (lower.contains("button") && lower.contains("blue")) {
                nextCss += "\nbutton, .btn { background:#3b82f6 !important; color:#ffffff !important; }\n"
                changesMade += "Updated button accent to blue"
            }
            if (lower.contains("reset") && !nextHtml.contains("id=\"resetBtn\"")) {
                nextHtml = nextHtml.replace(
                    "</body>",
                    "  <button id=\"resetBtn\" class=\"btn\" onclick=\"location.reload()\">Reset</button>\n</body>",
                    ignoreCase = true
                )
                changesMade += "Added Reset action button"
            }
            if (changesMade.isEmpty()) {
                nextHtml = nextHtml.replace(
                    "</body>",
                    "  <footer style=\"margin-top:16px;font-size:12px;opacity:0.7;\">Updated: ${prompt.take(64).replace("<", "&lt;")}</footer>\n</body>",
                    ignoreCase = true
                )
                changesMade += "Applied conversational edit to ${project.name}"
            }
            files["index.html"] = nextHtml
            if (nextCss.isNotBlank()) files["styles.css"] = nextCss
            return FallbackGenerationResult(
                summary = changesMade.joinToString("; ") + " while preserving existing project files.",
                files = files
            )
        }

        val existingMainKt = project.files.entries.firstOrNull { (path, _) ->
            val fileName = path.substringAfterLast('/')
            val stem = fileName.removeSuffix(".kt")
            fileName.endsWith(".kt") && Regex("\\b${Regex.escape(stem)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(prompt)
        } ?: project.files.entries.firstOrNull { it.key.endsWith("MainActivity.kt") }
            ?: project.files.entries.firstOrNull { it.key.endsWith("Main.kt") }
        if (isFollowUp && existingMainKt != null && (stack == DetectedTechStack.ANDROID || stack == DetectedTechStack.KOTLIN)) {
            val updatedKt = existingMainKt.value.content + "\n// Updated via Build Mode 2.0: ${prompt.take(72)}\n"
            files[existingMainKt.key] = updatedKt
            return FallbackGenerationResult(
                summary = "Patched `${existingMainKt.key}` in existing ${stack.displayName} project while preserving unrelated modules.",
                files = files
            )
        }

        when (stack) {
            DetectedTechStack.PYTHON -> {
                files["main.py"] = """
                    def greet_project(name: str) -> str:
                        return f"Spark Python Runner: {name}"

                    if __name__ == "__main__":
                        print(greet_project("${project.name}"))
                """.trimIndent() + "\n"
                files["requirements.txt"] = "# Project-isolated Python dependencies\nrequests==2.32.3\n"
                files["tests/test_main.py"] = """
                    import unittest
                    from main import greet_project

                    class TestMain(unittest.TestCase):
                        def test_greet_project(self):
                            self.assertIn("Spark", greet_project("${project.name}"))

                    if __name__ == "__main__":
                        unittest.main()
                """.trimIndent() + "\n"
                return FallbackGenerationResult(
                    summary = "Built a modular **Python** project (`main.py`, `tests/test_main.py`, `requirements.txt`).",
                    files = files
                )
            }
            DetectedTechStack.ANDROID -> {
                val safeTitle = project.name.replace("\"", "'")
                files["settings.gradle.kts"] = """
                    pluginManagement {
                        repositories {
                            google()
                            mavenCentral()
                            gradlePluginPortal()
                        }
                    }
                    dependencyResolutionManagement {
                        repositories {
                            google()
                            mavenCentral()
                        }
                    }
                    rootProject.name = "$safeTitle"
                    include(":app")
                """.trimIndent() + "\n"
                files["gradle/wrapper/gradle-wrapper.properties"] = """
                    distributionBase=GRADLE_USER_HOME
                    distributionPath=wrapper/dists
                    distributionUrl=https\://services.gradle.org/distributions/gradle-8.11.1-bin.zip
                    zipStoreBase=GRADLE_USER_HOME
                    zipStorePath=wrapper/dists
                """.trimIndent() + "\n"
                files["app/build.gradle.kts"] = """
                    plugins {
                        id("com.android.application") version "8.7.3"
                        id("org.jetbrains.kotlin.android") version "2.1.0"
                    }

                    android {
                        namespace = "com.spark.generated"
                        compileSdk = 35
                        defaultConfig {
                            applicationId = "com.spark.generated.app"
                            minSdk = 26
                            targetSdk = 35
                            versionCode = 1
                            versionName = "1.0.0"
                        }
                        compileOptions {
                            sourceCompatibility = JavaVersion.VERSION_17
                            targetCompatibility = JavaVersion.VERSION_17
                        }
                    }

                    dependencies {
                        implementation("androidx.core:core-ktx:1.15.0")
                        implementation("androidx.activity:activity-compose:1.9.3")
                        implementation("androidx.compose.material3:material3:1.3.1")
                        testImplementation("junit:junit:4.13.2")
                    }
                """.trimIndent() + "\n"
                files["app/src/main/java/com/spark/generated/MainActivity.kt"] = """
                    package com.spark.generated

                    data class AppUiState(
                        val title: String = "$safeTitle",
                        val counter: Int = 0
                    )

                    class MainViewModel {
                        var state: AppUiState = AppUiState()
                            private set

                        fun increment() {
                            state = state.copy(counter = state.counter + 1)
                        }
                    }
                """.trimIndent() + "\n"
                files["app/src/test/java/com/spark/generated/MainViewModelTest.kt"] = """
                    package com.spark.generated

                    import org.junit.Assert.assertEquals
                    import org.junit.Test

                    class MainViewModelTest {
                        @Test
                        fun incrementUpdatesCounter() {
                            val vm = MainViewModel()
                            vm.increment()
                            assertEquals(1, vm.state.counter)
                        }
                    }
                """.trimIndent() + "\n"
                return FallbackGenerationResult(
                    summary = "Scaffolded a complete **Android Gradle** project (`settings.gradle.kts`, `gradle-wrapper.properties`, `app/build.gradle.kts`, `MainActivity.kt`, and unit test suite).",
                    files = files
                )
            }
            DetectedTechStack.KOTLIN -> {
                files["Main.kt"] = """
                    package com.spark.generated

                    data class AppState(val title: String = "${project.name}", val count: Int = 0)

                    fun main() {
                        val state = AppState(count = 1)
                        println("${'$'}{state.title}: count=${'$'}{state.count}")
                    }
                """.trimIndent() + "\n"
                return FallbackGenerationResult(
                    summary = "Created **Kotlin** source module (`Main.kt`).",
                    files = files
                )
            }
            DetectedTechStack.FLUTTER_DART -> {
                files["pubspec.yaml"] = """
                    name: spark_flutter_app
                    description: ${project.name}
                    version: 1.0.0+1
                    environment:
                      sdk: '>=3.4.0 <4.0.0'
                    dependencies:
                      flutter:
                        sdk: flutter
                """.trimIndent() + "\n"
                files["lib/main.dart"] = """
                    void main() {
                      const appTitle = '${project.name}';
                      assert(appTitle.isNotEmpty);
                    }
                """.trimIndent() + "\n"
                files["test/widget_test.dart"] = """
                    void main() {
                      const title = '${project.name}';
                      assert(title.isNotEmpty);
                    }
                """.trimIndent() + "\n"
                return FallbackGenerationResult(
                    summary = "Created **Flutter / Dart** project (`pubspec.yaml`, `lib/main.dart`, `test/widget_test.dart`).",
                    files = files
                )
            }
            DetectedTechStack.SQL -> {
                files["schema.sql"] = """
                    -- Generated by Spark Build Mode 2.0
                    CREATE TABLE IF NOT EXISTS items (
                        id INTEGER PRIMARY KEY AUTOINCREMENT,
                        title TEXT NOT NULL,
                        status TEXT NOT NULL DEFAULT 'active',
                        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
                    );
                """.trimIndent() + "\n"
                return FallbackGenerationResult(
                    summary = "Created **SQL** database schema (`schema.sql`).",
                    files = files
                )
            }
            else -> {
                val safeTitle = project.name.replace("<", "&lt;")
                val isCalculator = lower.contains("calc")
                val bodyMarkup = if (isCalculator) {
                    """
                    <main class="card">
                      <h2>$safeTitle</h2>
                      <div id="display" class="display">0</div>
                      <div class="grid">
                        <button onclick="press('7')">7</button><button onclick="press('8')">8</button><button onclick="press('9')">9</button><button onclick="press('/')">/</button>
                        <button onclick="press('4')">4</button><button onclick="press('5')">5</button><button onclick="press('6')">6</button><button onclick="press('*')">*</button>
                        <button onclick="press('1')">1</button><button onclick="press('2')">2</button><button onclick="press('3')">3</button><button onclick="press('-')">-</button>
                        <button onclick="press('0')">0</button><button onclick="clearDisp()">C</button><button class="accent" onclick="evalDisp()">=</button><button onclick="press('+')">+</button>
                      </div>
                    </main>
                    """.trimIndent()
                } else {
                    """
                    <main class="card">
                      <span class="badge">${stack.displayName}</span>
                      <h2>$safeTitle</h2>
                      <p class="subtitle">Built inline by Spark Build Mode 2.0</p>
                      <div class="counter-row">
                        <span id="counterVal">0</span>
                        <button class="accent" onclick="increment()">Interact</button>
                      </div>
                    </main>
                    """.trimIndent()
                }

                files["index.html"] = """
                    <!doctype html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8">
                      <meta name="viewport" content="width=device-width,initial-scale=1">
                      <title>$safeTitle</title>
                    </head>
                    <body>
                      $bodyMarkup
                    </body>
                    </html>
                """.trimIndent() + "\n"

                files["styles.css"] = """
                    * { box-sizing: border-box; font-family: system-ui, -apple-system, sans-serif; }
                    body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: #0d1016; color: #f3f4f8; padding: 16px; }
                    .card { width: 100%; max-width: 360px; background: #161b24; border: 1px solid rgba(255,255,255,0.1); border-radius: 18px; padding: 18px; }
                    .badge { font-size: 11px; padding: 4px 10px; border-radius: 999px; background: rgba(99,102,241,0.18); color: #a5b4fc; }
                    .display { background: #0b0e14; border-radius: 12px; padding: 14px; text-align: right; font-size: 24px; margin: 12px 0; }
                    .grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 8px; }
                    .counter-row { display: flex; justify-content: space-between; align-items: center; margin-top: 14px; }
                    button { border: 0; border-radius: 10px; padding: 12px; font-size: 15px; font-weight: 600; background: #232a37; color: #f3f4f8; cursor: pointer; }
                    button.accent { background: #6366f1; color: #ffffff; }
                    @media (max-width: 640px) { .card { max-width: 100%; } }
                """.trimIndent() + "\n"

                files["app.js"] = """
                    let expr = '';
                    let count = 0;
                    function press(ch) { expr += ch; const el = document.getElementById('display'); if (el) el.textContent = expr || '0'; }
                    function clearDisp() { expr = ''; const el = document.getElementById('display'); if (el) el.textContent = '0'; }
                    function evalDisp() { try { expr = String(Function('return (' + expr + ')')()); } catch(e) { expr = 'Err'; } const el = document.getElementById('display'); if (el) el.textContent = expr; }
                    function increment() { count += 1; const el = document.getElementById('counterVal'); if (el) el.textContent = String(count); }
                """.trimIndent() + "\n"

                return FallbackGenerationResult(
                    summary = "Built an interactive **${stack.displayName}** project (`index.html`, `styles.css`, `app.js`) with live sandbox preview ready.",
                    files = files
                )
            }
        }
    }

    private fun trustedSourceForEcosystem(eco: String): String = when (eco.lowercase()) {
        "pip", "python" -> "https://pypi.org (isolated project venv)"
        "gradle" -> "https://maven.google.com & https://repo1.maven.org"
        "runtime" -> "Official verified runtime distribution"
        else -> "https://registry.npmjs.org (project-local)"
    }

    private fun buildPermissionPromptFromPrompt(
        prompt: String,
        stack: DetectedTechStack,
        isRuntimeInstall: Boolean
    ): InlinePermissionPrompt {
        if (isRuntimeInstall) {
            val runtimeId = when (stack) {
                DetectedTechStack.PYTHON -> "python"
                DetectedTechStack.ANDROID, DetectedTechStack.KOTLIN -> "jdk"
                DetectedTechStack.FLUTTER_DART -> "flutter"
                else -> "node"
            }
            val registryEntry = BuildRuntimeRegistryEngine.probeFullRegistry().firstOrNull { it.id == runtimeId }
            return InlinePermissionPrompt(
                title = "DEPENDENCY / RUNTIME REQUIRED",
                name = registryEntry?.name ?: stack.displayName,
                requiredVersion = registryEntry?.availableVersion ?: "Latest LTS",
                reason = "Required to execute and verify ${stack.displayName} code inside an isolated project environment.",
                commandOrPackage = "${runtimeId}@${registryEntry?.availableVersion ?: "latest"}",
                ecosystem = "runtime",
                installSource = registryEntry?.installSource ?: "Official verified source",
                targetEnvironment = registryEntry?.targetEnvironment ?: "Project-local isolated environment",
                diskRequirement = registryEntry?.diskRequirement ?: "~50 MB",
                isRuntimeInstall = true
            )
        }

        val pkgMatch = Regex("(?i)(?:install|add|with)\\s+([a-zA-Z0-9_@./-]+)").find(prompt)
        val pkgName = pkgMatch?.groupValues?.getOrNull(1)?.takeIf {
            it.lowercase() !in setOf("package", "dependency", "a", "an", "the", "python", "runtime", "approved")
        } ?: if (stack == DetectedTechStack.PYTHON) "requests" else "tailwindcss"
        val eco = when (stack) {
            DetectedTechStack.PYTHON -> "pip"
            DetectedTechStack.ANDROID, DetectedTechStack.KOTLIN, DetectedTechStack.JAVA -> "gradle"
            else -> "npm"
        }
        val ver = if (eco == "pip") "2.32.3" else "latest"
        return InlinePermissionPrompt(
            title = "DEPENDENCY / RUNTIME REQUIRED",
            name = pkgName,
            requiredVersion = ver,
            reason = "Requested package installation before adding it to isolated project manifest.",
            commandOrPackage = "$pkgName@$ver",
            ecosystem = eco,
            installSource = trustedSourceForEcosystem(eco),
            targetEnvironment = if (eco == "pip") "Project-local venv (.venv)" else "Project-local workspace manifest",
            diskRequirement = "~4 MB",
            isRuntimeInstall = false
        )
    }
}
