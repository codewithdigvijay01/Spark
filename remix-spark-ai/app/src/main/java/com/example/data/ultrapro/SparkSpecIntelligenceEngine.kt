package com.example.data.ultrapro

import java.util.Locale

enum class RequirementPriority(val label: String) {
    CRITICAL("Critical"),
    HIGH("High"),
    MEDIUM("Medium"),
    LOW("Low")
}

enum class RequirementStatus(val label: String) {
    PENDING("Pending"),
    IN_PROGRESS("In Progress"),
    IMPLEMENTED("Implemented"),
    VERIFIED("Verified"),
    BLOCKED("Blocked")
}

data class SparkRequirement(
    val id: String,
    val description: String,
    val priority: RequirementPriority,
    val dependencies: List<String> = emptyList(),
    val targetModules: List<String> = emptyList(),
    val status: RequirementStatus = RequirementStatus.PENDING,
    val acceptanceCriteria: String,
    val verificationTest: String,
    val mappedFiles: List<String> = emptyList(),
    val completionEvidence: String? = null
)

data class SpecIssueFinding(
    val kind: String, // MISSING | DUPLICATE | CONTRADICTION
    val summary: String,
    val relatedRequirementIds: List<String> = emptyList()
)

data class SparkSpecMap(
    val originalUserRequest: String,
    val requirements: List<SparkRequirement>,
    val missingRequirements: List<SpecIssueFinding> = emptyList(),
    val duplicateInstructions: List<SpecIssueFinding> = emptyList(),
    val contradictions: List<SpecIssueFinding> = emptyList(),
    val coveragePercent: Int = 0,
    val unimplementedRequirementIds: List<String> = emptyList(),
    val finalCoverageSummary: String = ""
)

/**
 * MODULE 2 (P3) — Spark Spec Intelligence.
 * Converts natural-language requests into structured, traceable requirements while keeping the
 * original user request as the immutable source of truth. Detects duplicates, contradictions,
 * and missing requirements, maps requirements to files, and computes pre-completion coverage.
 */
object SparkSpecIntelligenceEngine {

    private val CONTRADICTION_PAIRS: List<Triple<Regex, Regex, String>> = listOf(
        Triple(
            Regex("(?i)\\b(dark\\s+mode\\s+only|only\\s+dark\\s+theme)\\b"),
            Regex("(?i)\\b(light\\s+mode\\s+only|only\\s+light\\s+theme)\\b"),
            "Conflicting theme constraints: both 'dark mode only' and 'light mode only' requested."
        ),
        Triple(
            Regex("(?i)\\b(no\\s+database|without\\s+database|stateless\\s+only)\\b"),
            Regex("(?i)\\b(sqlite|postgres|room\\s+database|persist\\s+to\\s+database)\\b"),
            "Conflicting persistence constraints: both no-database and database storage requested."
        ),
        Triple(
            Regex("(?i)\\b(offline\\s+only|no\\s+network|no\\s+internet)\\b"),
            Regex("(?i)\\b(live\\s+api|web\\s+search|cloud\\s+sync|oauth)\\b"),
            "Conflicting connectivity constraints: offline-only conflicts with live external network features."
        ),
        Triple(
            Regex("(?i)\\b(no\\s+tests|skip\\s+tests)\\b"),
            Regex("(?i)\\b(unit\\s+tests|full\\s+test\\s+coverage|automated\\s+tests)\\b"),
            "Conflicting testing constraints: both skipping tests and requiring automated tests requested."
        )
    )

    fun extractSpec(originalRequest: String): SparkSpecMap {
        val rawClauses = splitIntoActionableClauses(originalRequest)
        val seenNormalized = LinkedHashMap<String, String>() // normalized -> first REQ id
        val duplicates = mutableListOf<SpecIssueFinding>()
        val requirements = mutableListOf<SparkRequirement>()

        rawClauses.forEach { clause ->
            val norm = normalizeForDedup(clause)
            if (norm.length < 3) return@forEach
            val existingId = seenNormalized[norm]
            if (existingId != null) {
                duplicates += SpecIssueFinding(
                    kind = "DUPLICATE",
                    summary = "Duplicate instruction skipped (matches $existingId): \"$clause\"",
                    relatedRequirementIds = listOf(existingId)
                )
                return@forEach
            }
            val reqId = String.format(Locale.US, "REQ-%02d", requirements.size + 1)
            seenNormalized[norm] = reqId
            val priority = inferPriority(clause, requirements.size)
            val modules = inferTargetModules(clause)
            val deps = inferDependencies(clause, requirements)
            requirements += SparkRequirement(
                id = reqId,
                description = clause,
                priority = priority,
                dependencies = deps,
                targetModules = modules,
                status = RequirementStatus.PENDING,
                acceptanceCriteria = buildAcceptanceCriteria(clause, modules),
                verificationTest = buildVerificationTestName(reqId, modules)
            )
        }

        if (requirements.isEmpty() && originalRequest.isNotBlank()) {
            val trimmed = originalRequest.trim()
            val modules = inferTargetModules(trimmed)
            requirements += SparkRequirement(
                id = "REQ-01",
                description = trimmed,
                priority = RequirementPriority.CRITICAL,
                targetModules = modules,
                acceptanceCriteria = buildAcceptanceCriteria(trimmed, modules),
                verificationTest = buildVerificationTestName("REQ-01", modules)
            )
        }

        val contradictions = detectContradictions(originalRequest, requirements)
        val missing = detectMissingRequirements(originalRequest, requirements)
        val unimplemented = requirements.map { it.id }

        return SparkSpecMap(
            originalUserRequest = originalRequest,
            requirements = requirements,
            missingRequirements = missing,
            duplicateInstructions = duplicates,
            contradictions = contradictions,
            coveragePercent = 0,
            unimplementedRequirementIds = unimplemented,
            finalCoverageSummary = "Extracted ${requirements.size} requirement(s); ${unimplemented.size} pending verification."
        )
    }

    fun mapFilesAndVerifyCoverage(
        spec: SparkSpecMap,
        projectFiles: Map<String, String>,
        passedTests: Boolean,
        executionEvidence: String = ""
    ): SparkSpecMap {
        val filePaths = projectFiles.keys.toList()
        val updatedReqs = spec.requirements.map { req ->
            val matched = matchFilesForRequirement(req, projectFiles)
            val hasEvidence = matched.isNotEmpty() || executionEvidence.isNotBlank()
            val nextStatus = when {
                hasEvidence && passedTests -> RequirementStatus.VERIFIED
                hasEvidence -> RequirementStatus.IMPLEMENTED
                else -> RequirementStatus.PENDING
            }
            val evidence = when (nextStatus) {
                RequirementStatus.VERIFIED -> "Verified across ${matched.ifEmpty { filePaths.take(2) }.joinToString(", ")}" +
                    if (executionEvidence.isNotBlank()) " ($executionEvidence)" else ""
                RequirementStatus.IMPLEMENTED -> "Mapped to ${matched.joinToString(", ")}; awaiting passing verification."
                else -> null
            }
            req.copy(
                status = nextStatus,
                mappedFiles = matched,
                completionEvidence = evidence
            )
        }

        val completedCount = updatedReqs.count {
            it.status == RequirementStatus.IMPLEMENTED || it.status == RequirementStatus.VERIFIED
        }
        val coverage = if (updatedReqs.isEmpty()) 100 else ((completedCount * 100) / updatedReqs.size)
        val unimplemented = updatedReqs
            .filter { it.status == RequirementStatus.PENDING || it.status == RequirementStatus.BLOCKED }
            .map { it.id }

        val summary = buildString {
            append("Spec coverage: $completedCount/${updatedReqs.size} ($coverage%).")
            if (unimplemented.isNotEmpty()) {
                append(" Unimplemented: ${unimplemented.joinToString(", ")}.")
            }
            if (spec.contradictions.isNotEmpty()) {
                append(" ${spec.contradictions.size} contradiction(s) flagged.")
            }
        }

        return spec.copy(
            requirements = updatedReqs,
            coveragePercent = coverage,
            unimplementedRequirementIds = unimplemented,
            finalCoverageSummary = summary
        )
    }

    private fun splitIntoActionableClauses(text: String): List<String> {
        val lines = text
            .replace("\r\n", "\n")
            .split("\n")
            .map { it.trim().removePrefix("-").removePrefix("*").removePrefix("•").trim() }
            .map { it.replace(Regex("^\\d+[.)]\\s*"), "").trim() }
            .filter { it.isNotBlank() }

        val result = mutableListOf<String>()
        lines.forEach { line ->
            val parts = if (line.length > 75 && (line.contains(" and ") || line.contains(";"))) {
                line.split(Regex("(?:;|\\band\\b(?=\\s+(?:add|build|create|support|include|ensure|make|fix|test|export|verify|implement)))", RegexOption.IGNORE_CASE))
            } else {
                listOf(line)
            }
            parts.map { it.trim().trimEnd('.') }.filter { it.length >= 4 }.forEach { result += it }
        }
        return result.take(20)
    }

    private fun normalizeForDedup(clause: String): String {
        return clause.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun inferPriority(clause: String, index: Int): RequirementPriority {
        val lower = clause.lowercase()
        return when {
            lower.contains("must") || lower.contains("critical") || lower.contains("security") ||
                lower.contains("auth") || index == 0 -> RequirementPriority.CRITICAL
            lower.contains("test") || lower.contains("export") || lower.contains("fix") ||
                lower.contains("api") -> RequirementPriority.HIGH
            lower.contains("optional") || lower.contains("nice to have") -> RequirementPriority.LOW
            else -> RequirementPriority.MEDIUM
        }
    }

    private fun inferTargetModules(clause: String): List<String> {
        val lower = clause.lowercase()
        val mods = mutableListOf<String>()
        if (Regex("\\b(ui|button|theme|layout|page|html|css|screen|responsive|dark|light)\\b").containsMatchIn(lower)) mods += "UI"
        if (Regex("\\b(api|backend|server|endpoint|controller|auth|login)\\b").containsMatchIn(lower)) mods += "Backend"
        if (Regex("\\b(sql|database|csv|excel|pdf|chart|analytics|data)\\b").containsMatchIn(lower)) mods += "Data"
        if (Regex("\\b(test|verify|qa|audit|check)\\b").containsMatchIn(lower)) mods += "Testing"
        if (Regex("\\b(browser|web page|screenshot|form|navigate|click)\\b").containsMatchIn(lower)) mods += "Browser"
        if (Regex("\\b(android|gradle|kotlin|compose|manifest|apk)\\b").containsMatchIn(lower)) mods += "Android"
        if (Regex("\\b(zip|export|package|readme)\\b").containsMatchIn(lower)) mods += "Packaging"
        if (mods.isEmpty()) mods += "Core"
        return mods.distinct()
    }

    private fun inferDependencies(clause: String, existing: List<SparkRequirement>): List<String> {
        if (existing.isEmpty()) return emptyList()
        val lower = clause.lowercase()
        val deps = mutableListOf<String>()
        if (lower.contains("test") || lower.contains("verify") || lower.contains("export") || lower.contains("package")) {
            deps += existing.first().id
        }
        if (lower.contains("chart") || lower.contains("report")) {
            existing.firstOrNull { "Data" in it.targetModules }?.let { deps += it.id }
        }
        return deps.distinct()
    }

    private fun detectContradictions(
        fullRequest: String,
        requirements: List<SparkRequirement>
    ): List<SpecIssueFinding> {
        val findings = mutableListOf<SpecIssueFinding>()
        CONTRADICTION_PAIRS.forEach { (patA, patB, msg) ->
            if (patA.containsMatchIn(fullRequest) && patB.containsMatchIn(fullRequest)) {
                val related = requirements
                    .filter { patA.containsMatchIn(it.description) || patB.containsMatchIn(it.description) }
                    .map { it.id }
                findings += SpecIssueFinding(kind = "CONTRADICTION", summary = msg, relatedRequirementIds = related)
            }
        }
        return findings
    }

    private fun detectMissingRequirements(
        fullRequest: String,
        requirements: List<SparkRequirement>
    ): List<SpecIssueFinding> {
        val lower = fullRequest.lowercase()
        val missing = mutableListOf<SpecIssueFinding>()
        val isAppOrSite = Regex("\\b(build|create|develop)\\b.*\\b(app|website|api|project|system)\\b").containsMatchIn(lower)
        if (isAppOrSite && requirements.none { "Testing" in it.targetModules }) {
            missing += SpecIssueFinding(
                kind = "MISSING",
                summary = "No explicit verification/testing criteria specified — Spark will auto-attach smoke tests."
            )
        }
        if (Regex("\\b(login|auth|signup|payment)\\b").containsMatchIn(lower) &&
            !Regex("\\b(encrypt|secure|hash|oauth|token|policy|permission)\\b").containsMatchIn(lower)
        ) {
            missing += SpecIssueFinding(
                kind = "MISSING",
                summary = "Authentication/sensitive flow mentioned without explicit security policy — Trust & Policy defaults will be enforced."
            )
        }
        return missing
    }

    private fun buildAcceptanceCriteria(clause: String, modules: List<String>): String {
        return "Deliver '${clause.take(72)}' in ${modules.joinToString("/")} with clean validation and zero syntax errors."
    }

    private fun buildVerificationTestName(reqId: String, modules: List<String>): String {
        val mod = modules.firstOrNull()?.lowercase() ?: "core"
        return "verify_${reqId.lowercase().replace('-', '_')}_$mod"
    }

    private fun matchFilesForRequirement(
        req: SparkRequirement,
        projectFiles: Map<String, String>
    ): List<String> {
        val tokens = req.description.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 4 && it !in setOf("with", "that", "this", "from", "have", "make", "build", "create") }
            .distinct()

        val matched = projectFiles.entries.filter { (path, content) ->
            val lowerPath = path.lowercase()
            val lowerContent = content.lowercase()
            val moduleHit = req.targetModules.any { mod ->
                when (mod) {
                    "UI" -> lowerPath.endsWith(".html") || lowerPath.endsWith(".css") || lowerPath.endsWith(".tsx") || lowerPath.contains("activity")
                    "Android" -> lowerPath.endsWith(".kt") || lowerPath.endsWith(".kts") || lowerPath.endsWith(".xml")
                    "Testing" -> lowerPath.contains("test")
                    "Data" -> lowerPath.endsWith(".sql") || lowerPath.endsWith(".csv") || lowerPath.endsWith(".json") || lowerPath.endsWith(".py")
                    "Packaging" -> lowerPath.endsWith("readme.md") || lowerPath.endsWith(".gradle.kts")
                    else -> false
                }
            }
            val tokenHit = tokens.any { tok -> lowerPath.contains(tok) || lowerContent.contains(tok) }
            moduleHit || tokenHit
        }.map { it.key }

        return matched.take(6)
    }
}
