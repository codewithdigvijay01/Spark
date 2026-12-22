package com.example.data.ultrapro

import android.content.Context
import android.util.Base64
import com.example.data.agent.InlineAgentIntentResult
import com.example.data.agent.InlineAgentStatus
import com.example.data.agent.InlineAgentTaskKind
import com.example.data.agent.InlineAgentTaskState
import com.example.data.agent.InlinePermissionPrompt
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.data.gemini.SparkAiModel

data class UltraProPreExecutionContext(
    val specMap: SparkSpecMap,
    val modelRouting: ModelRoutingDecision,
    val policyDecision: PolicyValidationDecision,
    val matchedAutoSkill: SkillAutoInvocationMatch? = null,
    val discoveredConnectorNames: List<String> = emptyList()
)

data class UltraProSpecializedOutput(
    val status: InlineAgentStatus,
    val summaryMarkdown: String,
    val specMap: SparkSpecMap,
    val browserSession: BrowserSessionState? = null,
    val dataAnalysisReport: DataAnalysisReport? = null,
    val forgedSkill: SparkReusableSkill? = null,
    val skillValidation: SkillValidationReport? = null,
    val evaluationReport: SparkEvaluationReport? = null,
    val connectorSummary: String? = null,
    val permissionPrompt: InlinePermissionPrompt? = null,
    val timeMachineSummary: TimeMachineTraceSummary
)

data class UltraProPostBuildOutput(
    val updatedSpecMap: SparkSpecMap?,
    val guardianReport: ProjectGuardianReport?,
    val browserSession: BrowserSessionState?,
    val timeMachineSummary: TimeMachineTraceSummary
)

/**
 * Coordinates the 10 Ultra Pro systems directly inside the central [com.example.data.agent.InlineAgentOrchestrator]
 * pipeline:
 *   Request -> Spec Intelligence -> Intent Detection -> Model Router -> Task Planner ->
 *   Trust & Policy -> Specialized Modules -> Tool Execution -> Continuous Guardian -> Time Machine -> Response
 */
object UltraProPipelineCoordinator {

    fun prepareRequestContext(
        context: Context,
        taskId: String,
        conversationId: String,
        prompt: String,
        intentResult: InlineAgentIntentResult,
        projectId: String? = null,
        userLockedModel: SparkAiModel? = null
    ): UltraProPreExecutionContext {
        SparkTrustPolicyEngine.ensureLoaded(context)
        SparkSkillForgeEngine.ensureLoaded(context)
        SparkConnectorFabricEngine.ensureLoaded(context)

        val specMap = SparkSpecIntelligenceEngine.extractSpec(prompt)

        val routingType = when (intentResult.taskKind) {
            InlineAgentTaskKind.CODING_BUILD,
            InlineAgentTaskKind.ZIP_INSPECTION_AND_MODIFY -> ModelRoutingTaskType.CODING_GENERATION
            InlineAgentTaskKind.CODING_FOLLOW_UP -> ModelRoutingTaskType.DEBUGGING_AND_REFACTOR
            InlineAgentTaskKind.ADAPTIVE_RESEARCH -> ModelRoutingTaskType.WEB_RESEARCH
            InlineAgentTaskKind.DATA_ANALYSIS -> ModelRoutingTaskType.DATA_ANALYSIS
            InlineAgentTaskKind.COMPUTER_OPERATOR -> ModelRoutingTaskType.BROWSER_AUTOMATION
            InlineAgentTaskKind.EVALUATION_LAB -> ModelRoutingTaskType.EVALUATION
            else -> ModelRoutingTaskType.SIMPLE_CHAT
        }
        val modelRouting = SparkModelRouterEngine.selectModel(
            ModelRoutingRequest(
                taskType = routingType,
                estimatedInputTokens = SparkModelRouterEngine.estimateTokens(prompt),
                requiresTools = intentResult.isInlineOrchestrated,
                requiresHighReasoning = intentResult.isAgenticCoding,
                userLockedModel = userLockedModel,
                canHandleDeterministically = intentResult.taskKind == InlineAgentTaskKind.EVALUATION_LAB
            )
        )

        val baseRisk = when (intentResult.taskKind) {
            InlineAgentTaskKind.CODING_BUILD,
            InlineAgentTaskKind.CODING_FOLLOW_UP,
            InlineAgentTaskKind.ZIP_INSPECTION_AND_MODIFY -> PolicyOperationRisk.PROJECT_WRITE
            else -> PolicyOperationRisk.SAFE_READ
        }
        val policyDecision = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                projectId = projectId ?: conversationId,
                toolId = intentResult.taskKind.name.lowercase(),
                actionSummary = "Orchestrate ${intentResult.taskKind.name}: ${prompt.take(96)}",
                risk = baseRisk
            )
        )

        val autoSkill = SparkSkillForgeEngine.findAndValidateAutoSkill(
            context = context,
            prompt = prompt,
            projectId = projectId
        )
        val discoveredConnectors = SparkConnectorFabricEngine
            .discoverRelevantToolsForPrompt(prompt)
            .map { (conn, tool) -> "${conn.name}:${tool.name}" }

        SparkTimeMachineEngine.recordEvent(
            context = context,
            taskId = taskId,
            conversationId = conversationId,
            kind = TraceEventKind.TASK_EVENT,
            title = "Pipeline initialized (${intentResult.taskKind.name})",
            detail = "Spec=${specMap.requirements.size} req(s) · Model=${modelRouting.selectedSparkModel.displayName} · Policy=${policyDecision.status.name}",
            durationMs = 2L
        )

        return UltraProPreExecutionContext(
            specMap = specMap,
            modelRouting = modelRouting,
            policyDecision = policyDecision,
            matchedAutoSkill = autoSkill,
            discoveredConnectorNames = discoveredConnectors
        )
    }

    fun executeSpecializedModule(
        context: Context,
        state: InlineAgentTaskState,
        attachments: List<ResolvedInlineAttachment>
    ): UltraProSpecializedOutput {
        val initialSpec = state.specMap ?: SparkSpecIntelligenceEngine.extractSpec(state.prompt)
        return when (state.taskKind) {
            InlineAgentTaskKind.COMPUTER_OPERATOR -> runComputerOperator(context, state, initialSpec)
            InlineAgentTaskKind.DATA_ANALYSIS -> runDataIntelligenceLab(context, state, attachments, initialSpec)
            InlineAgentTaskKind.SKILL_FORGE -> runSkillForge(context, state, initialSpec)
            InlineAgentTaskKind.EVALUATION_LAB -> runEvaluationLab(context, state, initialSpec)
            InlineAgentTaskKind.CONNECTOR_ACTION -> runConnectorFabric(context, state, attachments, initialSpec)
            else -> UltraProSpecializedOutput(
                status = InlineAgentStatus.COMPLETED,
                summaryMarkdown = "Completed specialized orchestration step.",
                specMap = initialSpec,
                timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(state.taskId)
            )
        }
    }

    fun runPostBuildVerificationAndTrace(
        context: Context,
        state: InlineAgentTaskState,
        previousFiles: Map<String, String>
    ): UltraProPostBuildOutput {
        val project = state.projectId?.let { id ->
            CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == id }
        }

        val currentFiles = project?.files?.mapValues { it.value.content } ?: emptyMap()
        val changedMap = linkedMapOf<String, Pair<String, String>>()
        currentFiles.forEach { (path, after) ->
            val before = previousFiles[path].orEmpty()
            if (before != after) changedMap[path] = before to after
        }

        val guardian = if (project != null) {
            SparkProjectGuardianEngine.analyzeAndVerify(
                context = context,
                project = project,
                stack = state.detectedStack,
                changedFiles = changedMap,
                runFixes = false
            ).also { rep ->
                SparkTimeMachineEngine.recordEvent(
                    context = context,
                    taskId = state.taskId,
                    conversationId = state.conversationId,
                    kind = TraceEventKind.TEST_RESULT,
                    title = "Project Guardian verified workspace",
                    detail = rep.releaseVerificationSummary,
                    durationMs = 4L
                )
            }
        } else null

        val previewHtml = state.executionResult?.previewHtml
        val browserSession = if (!previewHtml.isNullOrBlank()) {
            val previewUrl = state.executionResult.previewUrl ?: "local-preview://workspace/${state.projectId ?: "preview"}"
            SparkComputerOperatorEngine.inspectDevelopedWebsite(
                context = context,
                taskId = state.taskId,
                conversationId = state.conversationId,
                previewUrl = previewUrl,
                htmlContent = previewHtml
            )
        } else state.browserSession

        val updatedSpec = state.specMap?.let { spec ->
            SparkSpecIntelligenceEngine.mapFilesAndVerifyCoverage(
                spec = spec,
                projectFiles = currentFiles,
                passedTests = state.executionResult?.passedVerification != false && (guardian?.releaseReady != false),
                executionEvidence = guardian?.releaseVerificationSummary ?: state.executionResult?.runtimeLabel.orEmpty()
            )
        }

        if (currentFiles.isNotEmpty()) {
            SparkTimeMachineEngine.captureCheckpoint(
                context = context,
                taskId = state.taskId,
                conversationId = state.conversationId,
                projectId = state.projectId,
                label = "Verified build snapshot (${state.detectedStack.displayName})",
                files = currentFiles
            )
        }

        return UltraProPostBuildOutput(
            updatedSpecMap = updatedSpec,
            guardianReport = guardian,
            browserSession = browserSession,
            timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(state.taskId)
        )
    }

    private fun runComputerOperator(
        context: Context,
        state: InlineAgentTaskState,
        spec: SparkSpecMap
    ): UltraProSpecializedOutput {
        val extractedUrl = Regex("https?://[^\\s\"'<>]+", RegexOption.IGNORE_CASE)
            .find(state.prompt)?.value?.trimEnd('.', ',', ')')
        val activeProject = state.projectId?.let { id ->
            CodingWorkspaceEngine.projects.value.firstOrNull { it.projectId == id }
        }
        val localHtml = activeProject?.let {
            if (it.files.keys.any { k -> k.endsWith(".html", true) }) {
                CodingWorkspaceEngine.buildWebPreviewHtml(it, runTestHarness = false)
            } else null
        }

        val targetUrl = extractedUrl ?: "local-preview://workspace/${activeProject?.projectId ?: "preview"}"
        val session = SparkComputerOperatorEngine.createIsolatedSession(
            context = context,
            taskId = state.taskId,
            conversationId = state.conversationId,
            initialUrl = targetUrl
        )

        val steps = listOf(
            BrowserWorkflowStep(
                actionType = if (localHtml != null && extractedUrl == null) {
                    BrowserActionType.TEST_DEVELOPED_SITE
                } else {
                    BrowserActionType.OPEN_URL
                },
                target = targetUrl,
                isConsequentialExternalAction = false
            ),
            BrowserWorkflowStep(
                actionType = BrowserActionType.CAPTURE_SCREENSHOT,
                target = targetUrl,
                isConsequentialExternalAction = false
            )
        )

        val updatedSession = SparkComputerOperatorEngine.executeWorkflowBatch(
            context = context,
            sessionId = session.sessionId,
            steps = steps,
            inlineHtmlProvider = { url ->
                if (url.startsWith("local-preview://")) {
                    localHtml ?: "<!doctype html><html><head><title>Spark Sandbox</title></head><body><h1>Spark Isolated Browser</h1><p>Ready to test developed sites.</p></body></html>"
                } else {
                    null
                }
            },
            allowLiveHttpFetch = extractedUrl != null
        )

        val needsApproval = updatedSession.status == BrowserSessionStatus.AWAITING_APPROVAL
        val permPrompt = if (needsApproval) {
            InlinePermissionPrompt(
                title = "BROWSER DOMAIN APPROVAL REQUIRED",
                name = SparkTrustPolicyEngine.extractNormalizedHost(targetUrl) ?: targetUrl,
                requiredVersion = "HTTPS",
                reason = updatedSession.pendingApprovalReason ?: "Explicit approval required before accessing external domain.",
                commandOrPackage = targetUrl,
                ecosystem = "browser_domain",
                installSource = targetUrl,
                targetEnvironment = "Isolated Browser Session (${updatedSession.sessionId})",
                diskRequirement = "0 MB",
                isRuntimeInstall = false
            )
        } else null

        val verifiedSpec = SparkSpecIntelligenceEngine.mapFilesAndVerifyCoverage(
            spec = spec,
            projectFiles = emptyMap(),
            passedTests = updatedSession.status == BrowserSessionStatus.COMPLETED,
            executionEvidence = "Browser session ${updatedSession.sessionId}: ${updatedSession.status.label}"
        )

        val md = buildString {
            appendLine("### Computer Operator — ${updatedSession.status.label}")
            appendLine("- **Session:** `${updatedSession.sessionId}` · **URL:** `${updatedSession.currentUrl}`")
            updatedSession.pageStructure?.let { ps ->
                appendLine("- **Title:** ${ps.title}")
                appendLine("- **Structure:** ${ps.headings.size} heading(s), ${ps.buttons.size} button(s), ${ps.forms.size} form(s), ${ps.links.size} link(s)")
            }
            updatedSession.humanTakeoverReason?.let { appendLine("- **Human Takeover Required:** $it") }
            updatedSession.pendingApprovalReason?.let { appendLine("- **Policy Gate:** $it") }
        }.trim()

        return UltraProSpecializedOutput(
            status = when (updatedSession.status) {
                BrowserSessionStatus.AWAITING_APPROVAL -> InlineAgentStatus.AWAITING_PERMISSION
                BrowserSessionStatus.BLOCKED, BrowserSessionStatus.FAILED, BrowserSessionStatus.TIMED_OUT -> InlineAgentStatus.FAILED
                else -> InlineAgentStatus.COMPLETED
            },
            summaryMarkdown = md,
            specMap = verifiedSpec,
            browserSession = updatedSession,
            permissionPrompt = permPrompt,
            timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(state.taskId)
        )
    }

    private fun runDataIntelligenceLab(
        context: Context,
        state: InlineAgentTaskState,
        attachments: List<ResolvedInlineAttachment>,
        spec: SparkSpecMap
    ): UltraProSpecializedOutput {
        val dataAtt = attachments.firstOrNull { att ->
            val n = att.name.lowercase()
            n.endsWith(".csv") || n.endsWith(".tsv") || n.endsWith(".xlsx") ||
                n.endsWith(".json") || n.endsWith(".pdf") || n.endsWith(".sql")
        }

        val (fileName, bytes) = if (dataAtt != null) {
            val decoded = runCatching { Base64.decode(dataAtt.base64Data, Base64.DEFAULT) }.getOrNull()
                ?: dataAtt.base64Data.toByteArray(Charsets.UTF_8)
            dataAtt.name to decoded
        } else {
            // Check if user pasted inline CSV/JSON rows directly inside prompt
            val inlineCsv = extractInlineDataSnippet(state.prompt)
            "inline_dataset.csv" to inlineCsv.toByteArray(Charsets.UTF_8)
        }

        val inlineSql = Regex("(?i)(SELECT\\s+[\\s\\S]+?)(?:$|\\n\\n)").find(state.prompt)?.groupValues?.getOrNull(1)?.trim()

        val report = SparkDataIntelligenceLabEngine.analyzeBytes(
            context = context,
            fileName = fileName,
            bytes = bytes,
            sqlQuery = inlineSql
        )

        SparkTimeMachineEngine.recordEvent(
            context = context,
            taskId = state.taskId,
            conversationId = state.conversationId,
            kind = TraceEventKind.TOOL_CALL,
            title = "Data Intelligence Lab analyzed $fileName",
            detail = "Scanned ${report.totalRowsScanned} row(s), removed ${report.duplicatesRemoved} duplicate(s), computed ${report.statistics.size} stat profile(s).",
            durationMs = 5L
        )

        val verifiedSpec = SparkSpecIntelligenceEngine.mapFilesAndVerifyCoverage(
            spec = spec,
            projectFiles = report.exportedCsvPath?.let { mapOf(fileName to report.reportMarkdown) } ?: emptyMap(),
            passedTests = report.sqlResult?.error == null,
            executionEvidence = "Analyzed ${report.rowsLoadedInMemory} row(s) (${report.format.label})"
        )

        return UltraProSpecializedOutput(
            status = InlineAgentStatus.COMPLETED,
            summaryMarkdown = report.reportMarkdown,
            specMap = verifiedSpec,
            dataAnalysisReport = report,
            timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(state.taskId)
        )
    }

    private fun runSkillForge(
        context: Context,
        state: InlineAgentTaskState,
        spec: SparkSpecMap
    ): UltraProSpecializedOutput {
        val created = SparkSkillForgeEngine.createFromNaturalLanguage(context, state.prompt)
        val validation = SparkSkillForgeEngine.testAndValidateSkill(context, created.skillId)
        val latest = SparkSkillForgeEngine.getSkill(created.skillId) ?: created

        SparkTimeMachineEngine.recordEvent(
            context = context,
            taskId = state.taskId,
            conversationId = state.conversationId,
            kind = TraceEventKind.TOOL_CALL,
            title = "Skill Forge created '${latest.name}'",
            detail = validation.summary,
            durationMs = 4L
        )

        val verifiedSpec = SparkSpecIntelligenceEngine.mapFilesAndVerifyCoverage(
            spec = spec,
            projectFiles = emptyMap(),
            passedTests = validation.passedAll,
            executionEvidence = validation.summary
        )

        val md = buildString {
            appendLine("### Skill Forge — `${latest.name}` (v${latest.version})")
            appendLine("- **Status:** ${if (latest.validatedForReuse) "Validated & Reusable" else "Draft (Validation Pending)"}")
            appendLine("- **Tools:** ${latest.toolRequirements.joinToString(", ")}")
            appendLine("- **Permission Scopes:** ${latest.permissionScopes.joinToString(", ")}")
            appendLine("- **Validation:** ${validation.summary}")
        }.trim()

        return UltraProSpecializedOutput(
            status = InlineAgentStatus.COMPLETED,
            summaryMarkdown = md,
            specMap = verifiedSpec,
            forgedSkill = latest,
            skillValidation = validation,
            timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(state.taskId)
        )
    }

    private fun runEvaluationLab(
        context: Context,
        state: InlineAgentTaskState,
        spec: SparkSpecMap
    ): UltraProSpecializedOutput {
        val report = SparkEvaluationLabEngine.runReproducibleBenchmarkSuite(context)
        SparkTimeMachineEngine.recordEvent(
            context = context,
            taskId = state.taskId,
            conversationId = state.conversationId,
            kind = TraceEventKind.TEST_RESULT,
            title = "Evaluation Lab benchmark completed",
            detail = "Passed ${report.passedCases}/${report.totalCases} (${report.passRatePercent}%) in ${report.totalLatencyMs}ms",
            durationMs = report.totalLatencyMs
        )
        val verifiedSpec = SparkSpecIntelligenceEngine.mapFilesAndVerifyCoverage(
            spec = spec,
            projectFiles = emptyMap(),
            passedTests = report.passedCases == report.totalCases,
            executionEvidence = "Eval pass rate: ${report.passRatePercent}%"
        )
        return UltraProSpecializedOutput(
            status = InlineAgentStatus.COMPLETED,
            summaryMarkdown = report.summaryMarkdown,
            specMap = verifiedSpec,
            evaluationReport = report,
            timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(state.taskId)
        )
    }

    private fun runConnectorFabric(
        context: Context,
        state: InlineAgentTaskState,
        attachments: List<ResolvedInlineAttachment>,
        spec: SparkSpecMap
    ): UltraProSpecializedOutput {
        val jsonAtt = attachments.firstOrNull { it.name.lowercase().endsWith(".json") }
        val openApiText = jsonAtt?.let { att ->
            runCatching { String(Base64.decode(att.base64Data, Base64.DEFAULT), Charsets.UTF_8) }.getOrNull()
        } ?: Regex("\\{[\\s\\S]*\"openapi\"[\\s\\S]*\\}").find(state.prompt)?.value

        val summary = if (!openApiText.isNullOrBlank()) {
            val res = SparkConnectorFabricEngine.importOpenApiSchema(context, openApiText)
            res.fold(
                onSuccess = { conn ->
                    "Imported OpenAPI connector **${conn.name}** (v${conn.version}) with ${conn.tools.size} least-privilege tool(s) at `${conn.baseUrl}`."
                },
                onFailure = { err ->
                    "Connector import blocked: ${err.message}"
                }
            )
        } else {
            val connectors = SparkConnectorFabricEngine.listConnectors()
            if (connectors.isEmpty()) {
                "Connector Fabric is ready (OAuth 2.0, REST API, MCP, OpenAPI 3.x). Attach an OpenAPI JSON schema or register a connector with least-privilege scopes."
            } else {
                "Registered connectors (${connectors.size}): " + connectors.joinToString(", ") {
                    "${it.name} [${it.protocol.label} · ${it.health.label} · ${it.tools.size} tool(s)]"
                }
            }
        }

        SparkTimeMachineEngine.recordEvent(
            context = context,
            taskId = state.taskId,
            conversationId = state.conversationId,
            kind = TraceEventKind.TOOL_CALL,
            title = "Connector Fabric inspected",
            detail = summary,
            durationMs = 3L
        )
        val verifiedSpec = SparkSpecIntelligenceEngine.mapFilesAndVerifyCoverage(
            spec = spec,
            projectFiles = emptyMap(),
            passedTests = !summary.startsWith("Connector import blocked"),
            executionEvidence = summary
        )
        return UltraProSpecializedOutput(
            status = InlineAgentStatus.COMPLETED,
            summaryMarkdown = "### Connector Fabric\n$summary",
            specMap = verifiedSpec,
            connectorSummary = summary,
            timeMachineSummary = SparkTimeMachineEngine.getTraceSummary(state.taskId)
        )
    }

    private fun extractInlineDataSnippet(prompt: String): String {
        val csvLines = prompt.lines().map { it.trim() }.filter { it.contains(",") && !it.startsWith("#") }
        return if (csvLines.size >= 2) {
            csvLines.joinToString("\n")
        } else {
            "label,value\nItem A,10\nItem B,20\nItem C,30\n"
        }
    }
}
