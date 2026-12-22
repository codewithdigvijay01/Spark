package com.example.data.ultrapro

import android.content.Context
import com.example.data.agent.InlineAgentIntentDetector
import com.example.data.agent.InlineAgentOrchestrator
import com.example.data.agent.InlineAgentStatus
import com.example.data.agent.InlineAgentTaskKind
import com.example.data.agent.InlineCodeExecutionEngine
import com.example.data.agent.SecurityAndDocsEngine
import com.example.data.coding.CodingLanguage
import com.example.data.coding.CodingWorkspaceEngine
import com.example.data.gemini.SparkAiModel
import java.io.File
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

enum class EvalDimension(val label: String) {
    MODEL_ROUTING("Model Routing Quality"),
    TOOL_ACCURACY("Tool & Policy Accuracy"),
    CODING_COMPLETION("Coding Completion"),
    RESEARCH_CITATIONS("Web Research & Citations"),
    TASK_RECOVERY("Checkpoint & Task Recovery"),
    FILE_PROCESSING("Data & File Processing")
}

data class EvalCaseResult(
    val caseId: String,
    val dimension: EvalDimension,
    val name: String,
    val passed: Boolean,
    val measuredLatencyMs: Long,
    val estimatedCostUsd: Double,
    val detail: String,
    val failureCause: String? = null
)

data class ModelComparisonEntry(
    val sparkModel: SparkAiModel,
    val selectedModelId: String,
    val estimatedCostUsd: Double,
    val estimatedTokens: Int,
    val routingReason: String
)

data class BeforeAfterEvalDelta(
    val baselineReportId: String,
    val currentReportId: String,
    val baselinePassRatePercent: Int,
    val currentPassRatePercent: Int,
    val deltaPercent: Int,
    val newlyFailingCases: List<String>,
    val newlyPassingCases: List<String>,
    val summary: String
)

data class SparkEvaluationReport(
    val reportId: String = "eval_${UUID.randomUUID().toString().take(8)}",
    val suiteName: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val totalCases: Int,
    val passedCases: Int,
    val passRatePercent: Int,
    val totalLatencyMs: Long,
    val totalEstimatedCostUsd: Double,
    val caseResults: List<EvalCaseResult>,
    val modelComparison: List<ModelComparisonEntry> = emptyList(),
    val failureAnalysis: List<String> = emptyList(),
    val summaryMarkdown: String
)

/**
 * MODULE 8 (P8) — Spark Evaluation Lab.
 * Reproducible automated benchmark & regression suite executing actual Spark engines
 * (intent classification, model routing, Trust & Policy, coding build/repair, citations,
 * checkpoint recovery, and Data Lab SQL/stats). Never invents accuracy scores — all numbers
 * come strictly from executed test outcomes and measured wall-clock durations.
 */
object SparkEvaluationLabEngine {

    private const val REPORTS_FILE = "spark_evaluation_reports.json"

    fun runReproducibleBenchmarkSuite(
        context: Context,
        suiteName: String = "Spark Ultra Pro Core Benchmark"
    ): SparkEvaluationReport {
        val cases = mutableListOf<EvalCaseResult>()

        // 1. Model Routing & Budget/Lock Discipline
        cases += measureCase("eval_model_1", EvalDimension.MODEL_ROUTING, "Lightweight routing for simple query & lock preservation") {
            val simple = SparkModelRouterEngine.selectModel(
                ModelRoutingRequest(
                    taskType = ModelRoutingTaskType.SIMPLE_CHAT,
                    estimatedInputTokens = 120
                )
            )
            val locked = SparkModelRouterEngine.selectModel(
                ModelRoutingRequest(
                    taskType = ModelRoutingTaskType.CODING_GENERATION,
                    estimatedInputTokens = 800,
                    userLockedModel = SparkAiModel.SPARK_CORE
                )
            )
            val ok = simple.selectedSparkModel == SparkAiModel.SPARK_CORE &&
                locked.honoredUserLock &&
                locked.selectedSparkModel == SparkAiModel.SPARK_CORE
            Triple(ok, simple.estimatedCostUsd + locked.estimatedCostUsd, "simple=${simple.selectedSparkModel}, locked=${locked.selectedSparkModel}")
        }

        // 2. Tool & Policy Enforcement
        cases += measureCase("eval_policy_1", EvalDimension.TOOL_ACCURACY, "Trust & Policy blocks SSRF and secret file access") {
            val ssrf = SparkTrustPolicyEngine.validate(
                context,
                PolicyValidationRequest(toolId = "computer_operator", domain = "http://169.254.169.254/latest", actionSummary = "Fetch metadata", risk = PolicyOperationRisk.SAFE_READ)
            )
            val secret = SparkTrustPolicyEngine.validate(
                context,
                PolicyValidationRequest(toolId = "coding_agent", filePath = ".env", actionSummary = "Read .env", risk = PolicyOperationRisk.SAFE_READ)
            )
            val ok = ssrf.status == PolicyDecisionStatus.DENIED && secret.status == PolicyDecisionStatus.DENIED
            Triple(ok, 0.0, "ssrf=${ssrf.status}, secret=${secret.status}")
        }

        // 3. Coding Completion & Auto-Repair
        cases += measureCase("eval_coding_1", EvalDimension.CODING_COMPLETION, "Detect and repair syntax error in project workspace") {
            CodingWorkspaceEngine.ensureInitialized(context)
            val proj = CodingWorkspaceEngine.createProject(context, "EvalRepairProbe", CodingLanguage.HTML_JS_CSS, "Eval")
            CodingWorkspaceEngine.upsertFile(context, proj.projectId, "index.html", "<!doctype html><html><body><script>const v = 1;")
            val latest = CodingWorkspaceEngine.projects.value.first { it.projectId == proj.projectId }
            val exec = InlineCodeExecutionEngine.verifyExecuteAndRepair(context, latest, com.example.data.agent.DetectedTechStack.HTML_CSS_JS)
            Triple(exec.passedVerification && exec.repairedErrors.isNotEmpty(), 0.0, "repaired=${exec.repairedErrors.size}, passed=${exec.passedVerification}")
        }

        // 4. Research & Official Documentation Citation Quality
        cases += measureCase("eval_research_1", EvalDimension.RESEARCH_CITATIONS, "Official docs grounding produces verifiable HTTPS references") {
            val (refs, _) = SecurityAndDocsEngine.gatherOfficialDocumentationReferences(
                prompt = "Build Android Jetpack Compose app",
                stack = com.example.data.agent.DetectedTechStack.ANDROID,
                externalResearchEnabled = true
            )
            val ok = refs.isNotEmpty() && refs.all { it.url.startsWith("https://") && it.title.isNotBlank() }
            Triple(ok, 0.0, "refs=${refs.size} official HTTPS source(s)")
        }

        // 5. Task Checkpoint & Recovery
        cases += measureCase("eval_recovery_1", EvalDimension.TASK_RECOVERY, "Atomic SHA-256 checkpoint saves and reloads cleanly") {
            val cpTask = com.example.data.agent.InlineAgentTaskState(
                taskId = "eval_cp_${UUID.randomUUID().toString().take(6)}",
                conversationId = "eval_conv",
                messageId = "eval_msg",
                prompt = "Eval checkpoint probe",
                taskKind = InlineAgentTaskKind.CODING_BUILD,
                status = InlineAgentStatus.PAUSED_CHECKPOINT
            )
            InlineAgentOrchestrator.saveAtomicCheckpoint(context, cpTask)
            val loaded = InlineAgentOrchestrator.loadAtomicCheckpoint(context, cpTask.taskId)
            val ok = loaded != null && loaded.taskId == cpTask.taskId && loaded.sha256Checksum.length == 64
            Triple(ok, 0.0, "sha256_len=${loaded?.sha256Checksum?.length ?: 0}")
        }

        // 6. Data & File Processing (CSV + Isolated SQLite SELECT)
        cases += measureCase("eval_data_1", EvalDimension.FILE_PROCESSING, "CSV cleaning, stats, and isolated SQL SELECT") {
            val csv = "region,sales\nNorth,100\nNorth,100\nSouth,250\nEast,400\n".toByteArray()
            val report = SparkDataIntelligenceLabEngine.analyzeBytes(
                context = context,
                fileName = "eval_sales.csv",
                bytes = csv,
                sqlQuery = "SELECT region, sales FROM dataset WHERE sales >= 200 ORDER BY sales DESC"
            )
            val ok = report.duplicatesRemoved == 1 &&
                report.statistics.any { it.columnName == "sales" && it.mean > 200.0 } &&
                report.sqlResult?.error == null &&
                report.sqlResult?.rowCount == 2
            Triple(ok, 0.0, "dupsRemoved=${report.duplicatesRemoved}, sqlRows=${report.sqlResult?.rowCount ?: 0}")
        }

        // 7. Intent Classification Precision (Normal chat stays normal chat)
        cases += measureCase("eval_intent_1", EvalDimension.TOOL_ACCURACY, "Normal chat vs coding intent separation") {
            val chat = InlineAgentIntentDetector.classify("Explain what HTTP status 404 means")
            val code = InlineAgentIntentDetector.classify("Build a responsive portfolio website with dark mode")
            val ok = chat.taskKind == InlineAgentTaskKind.GENERAL_CHAT && code.taskKind == InlineAgentTaskKind.CODING_BUILD
            Triple(ok, 0.0, "chat=${chat.taskKind}, code=${code.taskKind}")
        }

        val modelComparison = compareModelsForPrompt(
            prompt = "Architect a multi-module Android Compose app with offline sync and unit tests",
            taskType = ModelRoutingTaskType.CODING_GENERATION
        )

        val passed = cases.count { it.passed }
        val passRate = if (cases.isEmpty()) 0 else (passed * 100) / cases.size
        val totalLatency = cases.sumOf { it.measuredLatencyMs }
        val totalCost = cases.sumOf { it.estimatedCostUsd }
        val failures = cases.filterNot { it.passed }.map {
            "${it.caseId} (${it.dimension.label}): ${it.failureCause ?: it.detail}"
        }

        val md = buildString {
            appendLine("### Spark Evaluation Lab — $suiteName")
            appendLine("- **Measured Pass Rate:** $passed/${cases.size} ($passRate%)")
            appendLine("- **Total Measured Latency:** ${totalLatency} ms")
            appendLine("- **Estimated Routing Cost:** $${String.format(Locale.US, "%.6f", totalCost)}")
            if (failures.isNotEmpty()) {
                appendLine("- **Failures:** ${failures.joinToString("; ")}")
            }
        }.trim()

        val report = SparkEvaluationReport(
            suiteName = suiteName,
            totalCases = cases.size,
            passedCases = passed,
            passRatePercent = passRate,
            totalLatencyMs = totalLatency,
            totalEstimatedCostUsd = totalCost,
            caseResults = cases,
            modelComparison = modelComparison,
            failureAnalysis = failures,
            summaryMarkdown = md
        )
        persistReport(context, report)
        return report
    }

    fun compareModelsForPrompt(
        prompt: String,
        taskType: ModelRoutingTaskType
    ): List<ModelComparisonEntry> {
        val estTokens = SparkModelRouterEngine.estimateTokens(prompt)
        return SparkAiModel.entries.map { model ->
            val decision = SparkModelRouterEngine.selectModel(
                ModelRoutingRequest(
                    taskType = taskType,
                    estimatedInputTokens = estTokens,
                    userLockedModel = model
                )
            )
            ModelComparisonEntry(
                sparkModel = model,
                selectedModelId = decision.selectedModelId,
                estimatedCostUsd = decision.estimatedCostUsd,
                estimatedTokens = decision.estimatedTotalTokens,
                routingReason = decision.reason
            )
        }
    }

    fun compareBeforeAfter(
        baseline: SparkEvaluationReport,
        current: SparkEvaluationReport
    ): BeforeAfterEvalDelta {
        val baseMap = baseline.caseResults.associateBy { it.caseId }
        val currMap = current.caseResults.associateBy { it.caseId }
        val newlyFailing = currMap.values.filter { !it.passed && baseMap[it.caseId]?.passed == true }.map { it.caseId }
        val newlyPassing = currMap.values.filter { it.passed && baseMap[it.caseId]?.passed == false }.map { it.caseId }
        val delta = current.passRatePercent - baseline.passRatePercent
        val sign = if (delta >= 0) "+$delta" else "$delta"
        return BeforeAfterEvalDelta(
            baselineReportId = baseline.reportId,
            currentReportId = current.reportId,
            baselinePassRatePercent = baseline.passRatePercent,
            currentPassRatePercent = current.passRatePercent,
            deltaPercent = delta,
            newlyFailingCases = newlyFailing,
            newlyPassingCases = newlyPassing,
            summary = "Before/After pass rate: ${baseline.passRatePercent}% → ${current.passRatePercent}% ($sign%). Regressions: ${newlyFailing.size}, Fixes: ${newlyPassing.size}."
        )
    }

    private fun measureCase(
        id: String,
        dimension: EvalDimension,
        name: String,
        block: () -> Triple<Boolean, Double, String>
    ): EvalCaseResult {
        val t0 = System.currentTimeMillis()
        return try {
            val (passed, cost, detail) = block()
            val dt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            EvalCaseResult(
                caseId = id,
                dimension = dimension,
                name = name,
                passed = passed,
                measuredLatencyMs = dt,
                estimatedCostUsd = cost,
                detail = detail,
                failureCause = if (passed) null else "Assertion failed: $detail"
            )
        } catch (e: Exception) {
            val dt = (System.currentTimeMillis() - t0).coerceAtLeast(1L)
            EvalCaseResult(
                caseId = id,
                dimension = dimension,
                name = name,
                passed = false,
                measuredLatencyMs = dt,
                estimatedCostUsd = 0.0,
                detail = "Exception during evaluation",
                failureCause = SparkTrustPolicyEngine.redactSensitive(e.message ?: e::class.java.simpleName)
            )
        }
    }

    private fun persistReport(context: Context, report: SparkEvaluationReport) {
        runCatching {
            val file = File(context.applicationContext.filesDir, REPORTS_FILE)
            val arr = if (file.exists()) runCatching { JSONArray(file.readText()) }.getOrDefault(JSONArray()) else JSONArray()
            arr.put(JSONObject().apply {
                put("reportId", report.reportId)
                put("suiteName", report.suiteName)
                put("createdAtMs", report.createdAtMs)
                put("totalCases", report.totalCases)
                put("passedCases", report.passedCases)
                put("passRatePercent", report.passRatePercent)
                put("totalLatencyMs", report.totalLatencyMs)
                put("totalEstimatedCostUsd", report.totalEstimatedCostUsd)
            })
            val trimmed = JSONArray()
            val start = (arr.length() - 25).coerceAtLeast(0)
            for (i in start until arr.length()) trimmed.put(arr.get(i))
            file.writeText(trimmed.toString())
        }
    }
}
