package com.example.data.ultrapro

import com.example.data.gemini.GeminiConstants
import com.example.data.gemini.SparkAiModel
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ModelRoutingTaskType {
    PRELIMINARY_CLASSIFICATION,
    SIMPLE_CHAT,
    COMPLEX_REASONING,
    CODING_GENERATION,
    DEBUGGING_AND_REFACTOR,
    WEB_RESEARCH,
    DATA_ANALYSIS,
    BROWSER_AUTOMATION,
    EVALUATION
}

enum class ModelBillingTier {
    FREE_OR_INCLUDED,
    PAID_UPGRADE_REQUIRED
}

data class ModelCapabilityProfile(
    val modelId: String,
    val sparkModel: SparkAiModel,
    val displayName: String,
    val maxContextTokens: Int,
    val codingScore: Int, // 1..100 capability tier rating
    val reasoningScore: Int,
    val supportsToolCalling: Boolean,
    val billingTier: ModelBillingTier,
    val estimatedCostPer1kInputUsd: Double,
    val estimatedCostPer1kOutputUsd: Double,
    val isLightweight: Boolean
)

data class ModelHealthRecord(
    val modelId: String,
    val healthy: Boolean = true,
    val consecutiveFailures: Int = 0,
    val avgLatencyMs: Long = 450L,
    val totalCalls: Int = 0,
    val totalInputTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val lastCheckedMs: Long = System.currentTimeMillis(),
    val lastError: String? = null
)

data class ModelRoutingRequest(
    val taskType: ModelRoutingTaskType,
    val estimatedInputTokens: Int,
    val requiresTools: Boolean = false,
    val requiresHighReasoning: Boolean = false,
    val userLockedModel: SparkAiModel? = null,
    val allowPaidModels: Boolean = false,
    val maxBudgetUsd: Double? = null,
    val canHandleDeterministically: Boolean = false
)

data class ModelRoutingDecision(
    val selectedModelId: String,
    val selectedSparkModel: SparkAiModel,
    val fallbackModelId: String?,
    val skippedUnnecessaryModelCall: Boolean = false,
    val honoredUserLock: Boolean = false,
    val estimatedCostUsd: Double,
    val estimatedTotalTokens: Int,
    val reason: String
)

/**
 * MODULE 3 (P2) — Spark Model Intelligence Router.
 * Automatic model selection across Spark Core & Spark Pro with capability registry, health checks,
 * fallback, token/cost accounting, deterministic short-circuiting, strict user-lock preservation,
 * and zero silent paid-model escalation.
 */
object SparkModelRouterEngine {

    private val registry: List<ModelCapabilityProfile> = listOf(
        ModelCapabilityProfile(
            modelId = GeminiConstants.FALLBACK_MODEL,
            sparkModel = SparkAiModel.SPARK_CORE,
            displayName = "Spark Core (Lightweight)",
            maxContextTokens = 1_000_000,
            codingScore = 76,
            reasoningScore = 72,
            supportsToolCalling = true,
            billingTier = ModelBillingTier.FREE_OR_INCLUDED,
            estimatedCostPer1kInputUsd = 0.0001,
            estimatedCostPer1kOutputUsd = 0.0004,
            isLightweight = true
        ),
        ModelCapabilityProfile(
            modelId = GeminiConstants.PRIMARY_MODEL,
            sparkModel = SparkAiModel.SPARK_PRO,
            displayName = "Spark Pro (Capable)",
            maxContextTokens = 1_000_000,
            codingScore = 94,
            reasoningScore = 93,
            supportsToolCalling = true,
            billingTier = ModelBillingTier.FREE_OR_INCLUDED,
            estimatedCostPer1kInputUsd = 0.0003,
            estimatedCostPer1kOutputUsd = 0.0025,
            isLightweight = false
        )
    )

    private val healthByModel = ConcurrentHashMap<String, ModelHealthRecord>().apply {
        registry.forEach { put(it.modelId, ModelHealthRecord(modelId = it.modelId)) }
    }

    private val _lastDecisionFlow = MutableStateFlow<ModelRoutingDecision?>(null)
    val lastDecisionFlow: StateFlow<ModelRoutingDecision?> = _lastDecisionFlow.asStateFlow()

    private val _tokenAccountingFlow = MutableStateFlow<Map<String, ModelHealthRecord>>(healthByModel.toMap())
    val tokenAccountingFlow: StateFlow<Map<String, ModelHealthRecord>> = _tokenAccountingFlow.asStateFlow()

    fun getCapabilityRegistry(): List<ModelCapabilityProfile> = registry

    fun getHealthRecord(modelId: String): ModelHealthRecord {
        return healthByModel[modelId] ?: ModelHealthRecord(modelId = modelId)
    }

    fun updateProviderHealth(
        modelId: String,
        healthy: Boolean,
        latencyMs: Long? = null,
        errorMessage: String? = null
    ) {
        val current = healthByModel[modelId] ?: ModelHealthRecord(modelId = modelId)
        val nextFailures = if (healthy) 0 else current.consecutiveFailures + 1
        val nextLatency = if (latencyMs != null && latencyMs > 0L) {
            if (current.totalCalls == 0) latencyMs else ((current.avgLatencyMs * 3L) + latencyMs) / 4L
        } else {
            current.avgLatencyMs
        }
        healthByModel[modelId] = current.copy(
            healthy = healthy,
            consecutiveFailures = nextFailures,
            avgLatencyMs = nextLatency,
            lastCheckedMs = System.currentTimeMillis(),
            lastError = if (healthy) null else errorMessage
        )
        _tokenAccountingFlow.value = healthByModel.toMap()
    }

    fun recordModelUsage(
        modelId: String,
        inputTokens: Int,
        outputTokens: Int,
        latencyMs: Long,
        succeeded: Boolean,
        errorMessage: String? = null
    ) {
        val current = healthByModel[modelId] ?: ModelHealthRecord(modelId = modelId)
        val newCalls = current.totalCalls + 1
        val newAvgLatency = ((current.avgLatencyMs * current.totalCalls) + latencyMs.coerceAtLeast(1L)) / newCalls
        val nextFailures = if (succeeded) 0 else current.consecutiveFailures + 1
        healthByModel[modelId] = current.copy(
            healthy = succeeded || nextFailures < 3,
            consecutiveFailures = nextFailures,
            avgLatencyMs = newAvgLatency,
            totalCalls = newCalls,
            totalInputTokens = current.totalInputTokens + inputTokens.coerceAtLeast(0),
            totalOutputTokens = current.totalOutputTokens + outputTokens.coerceAtLeast(0),
            lastCheckedMs = System.currentTimeMillis(),
            lastError = if (succeeded) null else errorMessage
        )
        _tokenAccountingFlow.value = healthByModel.toMap()
    }

    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        return ((text.length + 3) / 4).coerceAtLeast(1)
    }

    fun estimateCostUsd(profile: ModelCapabilityProfile, inputTokens: Int, expectedOutputTokens: Int): Double {
        val inCost = (inputTokens.coerceAtLeast(0) / 1000.0) * profile.estimatedCostPer1kInputUsd
        val outCost = (expectedOutputTokens.coerceAtLeast(0) / 1000.0) * profile.estimatedCostPer1kOutputUsd
        return inCost + outCost
    }

    fun selectModel(request: ModelRoutingRequest): ModelRoutingDecision {
        // Avoid unnecessary model calls when deterministic local/cached execution suffices
        if (request.canHandleDeterministically) {
            val lite = registry.first { it.isLightweight }
            val decision = ModelRoutingDecision(
                selectedModelId = "local_deterministic",
                selectedSparkModel = request.userLockedModel ?: lite.sparkModel,
                fallbackModelId = lite.modelId,
                skippedUnnecessaryModelCall = true,
                honoredUserLock = request.userLockedModel != null,
                estimatedCostUsd = 0.0,
                estimatedTotalTokens = 0,
                reason = "Handled locally without unnecessary remote model call."
            )
            _lastDecisionFlow.value = decision
            return decision
        }

        val expectedOutputTokens = when (request.taskType) {
            ModelRoutingTaskType.PRELIMINARY_CLASSIFICATION,
            ModelRoutingTaskType.SIMPLE_CHAT -> 256
            ModelRoutingTaskType.CODING_GENERATION,
            ModelRoutingTaskType.DEBUGGING_AND_REFACTOR,
            ModelRoutingTaskType.COMPLEX_REASONING -> 2048
            else -> 1024
        }

        // 1. Honor explicit user model lock strictly — never override
        if (request.userLockedModel != null) {
            val lockedProfile = registry.firstOrNull { it.sparkModel == request.userLockedModel } ?: registry.first()
            val fallbackProfile = registry.firstOrNull { it.modelId != lockedProfile.modelId }
            val estCost = estimateCostUsd(lockedProfile, request.estimatedInputTokens, expectedOutputTokens)
            val decision = ModelRoutingDecision(
                selectedModelId = lockedProfile.modelId,
                selectedSparkModel = lockedProfile.sparkModel,
                fallbackModelId = fallbackProfile?.modelId,
                honoredUserLock = true,
                estimatedCostUsd = estCost,
                estimatedTotalTokens = request.estimatedInputTokens + expectedOutputTokens,
                reason = "Honored explicit user model lock (${lockedProfile.displayName})."
            )
            _lastDecisionFlow.value = decision
            return decision
        }

        // 2. Filter eligible candidates (never silently switch to paid tier)
        val eligible = registry.filter { profile ->
            (request.allowPaidModels || profile.billingTier == ModelBillingTier.FREE_OR_INCLUDED) &&
                profile.maxContextTokens >= request.estimatedInputTokens &&
                (!request.requiresTools || profile.supportsToolCalling)
        }.ifEmpty {
            registry.filter { it.billingTier == ModelBillingTier.FREE_OR_INCLUDED }
        }

        val healthyCandidates = eligible.filter { getHealthRecord(it.modelId).healthy }.ifEmpty { eligible }

        val needsCapable = request.requiresHighReasoning ||
            request.estimatedInputTokens > 12_000 ||
            request.taskType in setOf(
                ModelRoutingTaskType.CODING_GENERATION,
                ModelRoutingTaskType.DEBUGGING_AND_REFACTOR,
                ModelRoutingTaskType.COMPLEX_REASONING,
                ModelRoutingTaskType.DATA_ANALYSIS
            )

        val ranked = healthyCandidates.sortedWith(
            compareByDescending<ModelCapabilityProfile> { profile ->
                val health = getHealthRecord(profile.modelId)
                val cost = estimateCostUsd(profile, request.estimatedInputTokens, expectedOutputTokens)
                val withinBudget = request.maxBudgetUsd == null || cost <= request.maxBudgetUsd
                var score = 0.0
                if (withinBudget) score += 50.0
                if (needsCapable) {
                    score += profile.codingScore * 0.6 + profile.reasoningScore * 0.6
                } else {
                    // Prefer lightweight, low-latency model for preliminary/simple operations
                    score += if (profile.isLightweight) 120.0 else 70.0
                    score -= (health.avgLatencyMs / 25.0)
                }
                if (!health.healthy) score -= 100.0
                score
            }
        )

        val chosen = ranked.first()
        val fallback = ranked.getOrNull(1) ?: registry.firstOrNull { it.modelId != chosen.modelId }
        val estCost = estimateCostUsd(chosen, request.estimatedInputTokens, expectedOutputTokens)
        val modeNote = if (needsCapable) "complex task capability" else "lightweight fast-path"
        val healthNote = if (!getHealthRecord(chosen.modelId).healthy) " (degraded fallback)" else ""

        val decision = ModelRoutingDecision(
            selectedModelId = chosen.modelId,
            selectedSparkModel = chosen.sparkModel,
            fallbackModelId = fallback?.modelId,
            honoredUserLock = false,
            estimatedCostUsd = estCost,
            estimatedTotalTokens = request.estimatedInputTokens + expectedOutputTokens,
            reason = "Auto-routed to ${chosen.displayName} for $modeNote$healthNote."
        )
        _lastDecisionFlow.value = decision
        return decision
    }

    fun clearForTest() {
        healthByModel.clear()
        registry.forEach { healthByModel[it.modelId] = ModelHealthRecord(modelId = it.modelId) }
        _lastDecisionFlow.value = null
        _tokenAccountingFlow.value = healthByModel.toMap()
    }
}
