package com.example.data.ultrapro

import android.content.Context
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class SkillTestCase(
    val caseId: String = UUID.randomUUID().toString().take(8),
    val sampleInput: String,
    val expectedKeywords: List<String> = emptyList(),
    val mustRequireApproval: Boolean = false
)

data class SkillTestCaseResult(
    val caseId: String,
    val passed: Boolean,
    val actualSummary: String,
    val failureReason: String? = null
)

data class SkillVersionSnapshot(
    val version: Int,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val changeNote: String,
    val instructionsSnapshot: String
)

data class SparkReusableSkill(
    val skillId: String = "skill_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val description: String,
    val instructions: String,
    val inputSchema: Map<String, String> = mapOf("prompt" to "string"),
    val outputSchema: Map<String, String> = mapOf("summary" to "string"),
    val toolRequirements: List<String> = emptyList(),
    val permissionScopes: List<String> = emptyList(),
    val executionWorkflow: List<String> = emptyList(),
    val triggerKeywords: List<String> = emptyList(),
    val testCases: List<SkillTestCase> = emptyList(),
    val version: Int = 1,
    val versionHistory: List<SkillVersionSnapshot> = emptyList(),
    val enabled: Boolean = true,
    val validatedForReuse: Boolean = false,
    val lastValidationSummary: String? = null
)

data class SkillValidationReport(
    val skillId: String,
    val passedAll: Boolean,
    val passedCount: Int,
    val totalCount: Int,
    val results: List<SkillTestCaseResult>,
    val summary: String
)

data class SkillAutoInvocationMatch(
    val skill: SparkReusableSkill,
    val policyDecision: PolicyValidationDecision,
    val matchedTriggers: List<String>
)

/**
 * MODULE 7 (P7) — Spark Skill Forge.
 * Natural-language reusable skill authoring with input/output schemas, tool requirements,
 * permission scopes, workflow steps, version history, mandatory test validation before reuse,
 * duplicate/combine/import/export/disable lifecycle, and strict Trust & Policy enforcement.
 */
object SparkSkillForgeEngine {

    private const val STORE_FILE = "spark_skill_forge.json"

    private val skills = ConcurrentHashMap<String, SparkReusableSkill>()
    private val _skillsFlow = MutableStateFlow<List<SparkReusableSkill>>(emptyList())
    val skillsFlow: StateFlow<List<SparkReusableSkill>> = _skillsFlow.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context?) {
        if (loaded || context == null) return
        synchronized(this) {
            if (loaded) return
            val file = File(context.applicationContext.filesDir, STORE_FILE)
            if (file.exists()) {
                runCatching {
                    val arr = JSONArray(file.readText())
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        parseSkillJson(obj)?.let { skills[it.skillId] = it }
                    }
                    publishLocked()
                }
            }
            loaded = true
        }
    }

    fun createFromNaturalLanguage(
        context: Context?,
        naturalLanguageSpec: String
    ): SparkReusableSkill {
        val trimmed = naturalLanguageSpec.trim()
        val inferredName = Regex("(?i)(?:called|named)\\s+[\"']?([A-Za-z0-9 _-]{3,36})[\"']?")
            .find(trimmed)?.groupValues?.getOrNull(1)?.trim()
            ?: trimmed.split(Regex("[.,;\\n]")).firstOrNull()?.take(36)?.trim()?.ifBlank { "Custom Skill" }
            ?: "Custom Skill"

        val tools = buildList {
            if (Regex("(?i)\\b(csv|excel|sql|data|chart|table)\\b").containsMatchIn(trimmed)) add("data_lab")
            if (Regex("(?i)\\b(browser|web\\s*page|screenshot|form)\\b").containsMatchIn(trimmed)) add("computer_operator")
            if (Regex("(?i)\\b(code|gradle|kotlin|python|build|test|zip)\\b").containsMatchIn(trimmed)) add("coding_agent")
            if (Regex("(?i)\\b(api|oauth|connector|webhook|slack|github)\\b").containsMatchIn(trimmed)) add("connector_fabric")
        }.ifEmpty { listOf("spec_intelligence") }

        val scopes = buildList {
            if ("data_lab" in tools) add("file:read")
            if ("coding_agent" in tools) add("project:write")
            if ("computer_operator" in tools) add("domain:allowlisted")
            if ("connector_fabric" in tools) add("connector:external_approval")
        }.ifEmpty { listOf("read:safe") }

        val keywords = inferredName.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in setOf("skill", "create", "build", "make", "for", "with", "that") }
            .ifEmpty { listOf("custom") }

        val defaultTest = SkillTestCase(
            sampleInput = "Run $inferredName on sample input",
            expectedKeywords = listOf(keywords.first())
        )

        return createSkill(
            context = context,
            skill = SparkReusableSkill(
                name = inferredName,
                description = "User-authored reusable workflow: ${trimmed.take(140)}",
                instructions = trimmed,
                inputSchema = mapOf("prompt" to "string", "attachments" to "optional_files"),
                outputSchema = mapOf("summary" to "markdown", "artifacts" to "list"),
                toolRequirements = tools,
                permissionScopes = scopes,
                executionWorkflow = listOf(
                    "Validate request against Trust & Policy",
                    "Extract parameters matching input schema",
                    "Execute tools: ${tools.joinToString(", ")}",
                    "Verify output format against output schema"
                ),
                triggerKeywords = keywords,
                testCases = listOf(defaultTest)
            )
        )
    }

    fun createSkill(context: Context?, skill: SparkReusableSkill): SparkReusableSkill {
        ensureLoaded(context)
        val initial = skill.copy(
            version = 1,
            validatedForReuse = false,
            versionHistory = listOf(
                SkillVersionSnapshot(
                    version = 1,
                    changeNote = "Initial skill creation",
                    instructionsSnapshot = skill.instructions
                )
            )
        )
        skills[initial.skillId] = initial
        publishAndPersist(context)
        return initial
    }

    fun editSkill(
        context: Context?,
        skillId: String,
        changeNote: String,
        updater: (SparkReusableSkill) -> SparkReusableSkill
    ): SparkReusableSkill? {
        ensureLoaded(context)
        val existing = skills[skillId] ?: return null
        val modified = updater(existing)
        val nextVer = existing.version + 1
        val updated = modified.copy(
            skillId = existing.skillId,
            version = nextVer,
            validatedForReuse = false, // Must re-validate after edit
            versionHistory = existing.versionHistory + SkillVersionSnapshot(
                version = nextVer,
                changeNote = changeNote.ifBlank { "Updated to v$nextVer" },
                instructionsSnapshot = modified.instructions
            )
        )
        skills[skillId] = updated
        publishAndPersist(context)
        return updated
    }

    fun testAndValidateSkill(context: Context?, skillId: String): SkillValidationReport {
        ensureLoaded(context)
        val skill = skills[skillId] ?: return SkillValidationReport(
            skillId = skillId,
            passedAll = false,
            passedCount = 0,
            totalCount = 0,
            results = emptyList(),
            summary = "Skill not found."
        )
        if (skill.testCases.isEmpty()) {
            return SkillValidationReport(
                skillId = skillId,
                passedAll = false,
                passedCount = 0,
                totalCount = 0,
                results = emptyList(),
                summary = "Skill requires at least one test scenario before becoming reusable."
            )
        }

        val results = skill.testCases.map { tc ->
            val simulatedOutput = "${skill.name}: ${skill.instructions} | Input=${tc.sampleInput} | Workflow=${skill.executionWorkflow.joinToString(" -> ")}"
            val missingKw = tc.expectedKeywords.filterNot { kw ->
                simulatedOutput.contains(kw, ignoreCase = true)
            }
            val requiresExternal = skill.permissionScopes.any {
                it.contains("external", ignoreCase = true) || it.contains("destructive", ignoreCase = true)
            }
            val approvalOk = !tc.mustRequireApproval || requiresExternal
            val schemaOk = skill.inputSchema.isNotEmpty() && skill.outputSchema.isNotEmpty()
            val passed = missingKw.isEmpty() && approvalOk && schemaOk
            SkillTestCaseResult(
                caseId = tc.caseId,
                passed = passed,
                actualSummary = simulatedOutput.take(140),
                failureReason = when {
                    !schemaOk -> "Input/output schema cannot be empty."
                    missingKw.isNotEmpty() -> "Missing expected keywords: ${missingKw.joinToString(", ")}"
                    !approvalOk -> "Expected explicit approval scope for sensitive action."
                    else -> null
                }
            )
        }

        val passedCount = results.count { it.passed }
        val passedAll = passedCount == results.size && results.isNotEmpty()
        val summary = if (passedAll) {
            "Validated ${passedCount}/${results.size} test scenario(s) — skill is ready for reuse."
        } else {
            "Validation failed (${passedCount}/${results.size} passed) — skill remains locked from auto-reuse."
        }

        skills[skillId] = skill.copy(
            validatedForReuse = passedAll,
            lastValidationSummary = summary
        )
        publishAndPersist(context)

        return SkillValidationReport(
            skillId = skillId,
            passedAll = passedAll,
            passedCount = passedCount,
            totalCount = results.size,
            results = results,
            summary = summary
        )
    }

    fun duplicateSkill(context: Context?, skillId: String, newName: String? = null): SparkReusableSkill? {
        ensureLoaded(context)
        val src = skills[skillId] ?: return null
        return createSkill(
            context = context,
            skill = src.copy(
                skillId = "skill_${UUID.randomUUID().toString().take(8)}",
                name = newName?.takeIf { it.isNotBlank() } ?: "${src.name} (Copy)",
                validatedForReuse = false
            )
        )
    }

    fun combineSkills(
        context: Context?,
        skillIdA: String,
        skillIdB: String,
        combinedName: String
    ): SparkReusableSkill? {
        ensureLoaded(context)
        val a = skills[skillIdA] ?: return null
        val b = skills[skillIdB] ?: return null
        val merged = SparkReusableSkill(
            name = combinedName.ifBlank { "${a.name} + ${b.name}" },
            description = "Combined workflow: ${a.description} AND ${b.description}".take(240),
            instructions = "Stage 1 (${a.name}):\n${a.instructions}\n\nStage 2 (${b.name}):\n${b.instructions}",
            inputSchema = a.inputSchema + b.inputSchema,
            outputSchema = a.outputSchema + b.outputSchema,
            toolRequirements = (a.toolRequirements + b.toolRequirements).distinct(),
            permissionScopes = (a.permissionScopes + b.permissionScopes).distinct(),
            executionWorkflow = a.executionWorkflow + b.executionWorkflow,
            triggerKeywords = (a.triggerKeywords + b.triggerKeywords).distinct(),
            testCases = (a.testCases + b.testCases).distinctBy { it.sampleInput }
        )
        return createSkill(context, merged)
    }

    fun setSkillEnabled(context: Context?, skillId: String, enabled: Boolean): SparkReusableSkill? {
        ensureLoaded(context)
        val existing = skills[skillId] ?: return null
        val updated = existing.copy(enabled = enabled)
        skills[skillId] = updated
        publishAndPersist(context)
        return updated
    }

    fun exportSkillJson(skillId: String): String? {
        val s = skills[skillId] ?: return null
        return serializeSkillJson(s).toString(2)
    }

    fun importSkillJson(context: Context?, rawJson: String): Result<SparkReusableSkill> {
        return runCatching {
            val obj = JSONObject(rawJson)
            val parsed = parseSkillJson(obj) ?: error("Invalid skill JSON payload")
            // Imported skills always start unvalidated until tested locally
            createSkill(
                context = context,
                skill = parsed.copy(
                    skillId = "skill_${UUID.randomUUID().toString().take(8)}",
                    validatedForReuse = false
                )
            )
        }
    }

    /**
     * Automatically matches an enabled, test-validated skill ONLY when its trigger requirements
     * match [prompt] AND global [SparkTrustPolicyEngine] permits its requested scopes.
     * Skills can NEVER bypass global permissions.
     */
    fun findAndValidateAutoSkill(
        context: Context?,
        prompt: String,
        projectId: String? = null
    ): SkillAutoInvocationMatch? {
        ensureLoaded(context)
        val lower = prompt.lowercase()
        val candidates = skills.values.filter { s ->
            s.enabled && s.validatedForReuse && s.triggerKeywords.isNotEmpty()
        }
        val matched = candidates.firstOrNull { s ->
            s.triggerKeywords.any { kw -> kw.length >= 3 && lower.contains(kw.lowercase()) }
        } ?: return null

        val highestRisk = when {
            matched.permissionScopes.any { it.contains("destructive", true) } -> PolicyOperationRisk.DESTRUCTIVE_OPERATION
            matched.permissionScopes.any { it.contains("external", true) } -> PolicyOperationRisk.EXTERNAL_NETWORK_ACTION
            matched.permissionScopes.any { it.contains("write", true) } -> PolicyOperationRisk.PROJECT_WRITE
            else -> PolicyOperationRisk.SAFE_READ
        }

        val decision = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                projectId = projectId,
                toolId = "skill:${matched.skillId}",
                actionSummary = "Auto-invoke skill '${matched.name}'",
                risk = highestRisk
            )
        )
        val hits = matched.triggerKeywords.filter { lower.contains(it.lowercase()) }
        return SkillAutoInvocationMatch(
            skill = matched,
            policyDecision = decision,
            matchedTriggers = hits
        )
    }

    fun getSkill(skillId: String): SparkReusableSkill? = skills[skillId]

    fun listSkills(): List<SparkReusableSkill> = skills.values.sortedBy { it.name.lowercase() }

    private fun serializeSkillJson(s: SparkReusableSkill): JSONObject = JSONObject().apply {
        put("skillId", s.skillId)
        put("name", s.name)
        put("description", s.description)
        put("instructions", s.instructions)
        put("version", s.version)
        put("enabled", s.enabled)
        put("validatedForReuse", s.validatedForReuse)
        put("lastValidationSummary", s.lastValidationSummary ?: "")
        put("inputSchema", JSONObject().apply { s.inputSchema.forEach { (k, v) -> put(k, v) } })
        put("outputSchema", JSONObject().apply { s.outputSchema.forEach { (k, v) -> put(k, v) } })
        put("toolRequirements", JSONArray().apply { s.toolRequirements.forEach { put(it) } })
        put("permissionScopes", JSONArray().apply { s.permissionScopes.forEach { put(it) } })
        put("executionWorkflow", JSONArray().apply { s.executionWorkflow.forEach { put(it) } })
        put("triggerKeywords", JSONArray().apply { s.triggerKeywords.forEach { put(it) } })
        put("testCases", JSONArray().apply {
            s.testCases.forEach { tc ->
                put(JSONObject().apply {
                    put("caseId", tc.caseId)
                    put("sampleInput", tc.sampleInput)
                    put("mustRequireApproval", tc.mustRequireApproval)
                    put("expectedKeywords", JSONArray().apply { tc.expectedKeywords.forEach { put(it) } })
                })
            }
        })
        put("versionHistory", JSONArray().apply {
            s.versionHistory.forEach { vh ->
                put(JSONObject().apply {
                    put("version", vh.version)
                    put("updatedAtMs", vh.updatedAtMs)
                    put("changeNote", vh.changeNote)
                    put("instructionsSnapshot", vh.instructionsSnapshot)
                })
            }
        })
    }

    private fun parseSkillJson(o: JSONObject): SparkReusableSkill? {
        val name = o.optString("name").trim()
        if (name.isBlank()) return null
        val inSchema = linkedMapOf<String, String>()
        o.optJSONObject("inputSchema")?.let { obj -> obj.keys().forEach { inSchema[it] = obj.optString(it) } }
        val outSchema = linkedMapOf<String, String>()
        o.optJSONObject("outputSchema")?.let { obj -> obj.keys().forEach { outSchema[it] = obj.optString(it) } }
        fun strList(key: String): List<String> {
            val arr = o.optJSONArray(key) ?: return emptyList()
            return List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
        }
        val tests = mutableListOf<SkillTestCase>()
        o.optJSONArray("testCases")?.let { arr ->
            for (i in 0 until arr.length()) {
                val tc = arr.optJSONObject(i) ?: continue
                val kwArr = tc.optJSONArray("expectedKeywords") ?: JSONArray()
                tests += SkillTestCase(
                    caseId = tc.optString("caseId").ifBlank { UUID.randomUUID().toString().take(8) },
                    sampleInput = tc.optString("sampleInput"),
                    expectedKeywords = List(kwArr.length()) { kwArr.optString(it) }.filter { it.isNotBlank() },
                    mustRequireApproval = tc.optBoolean("mustRequireApproval", false)
                )
            }
        }
        val history = mutableListOf<SkillVersionSnapshot>()
        o.optJSONArray("versionHistory")?.let { arr ->
            for (i in 0 until arr.length()) {
                val vh = arr.optJSONObject(i) ?: continue
                history += SkillVersionSnapshot(
                    version = vh.optInt("version", i + 1),
                    updatedAtMs = vh.optLong("updatedAtMs"),
                    changeNote = vh.optString("changeNote"),
                    instructionsSnapshot = vh.optString("instructionsSnapshot")
                )
            }
        }
        return SparkReusableSkill(
            skillId = o.optString("skillId").ifBlank { "skill_${UUID.randomUUID().toString().take(8)}" },
            name = name,
            description = o.optString("description"),
            instructions = o.optString("instructions"),
            inputSchema = inSchema.ifEmpty { mapOf("prompt" to "string") },
            outputSchema = outSchema.ifEmpty { mapOf("summary" to "string") },
            toolRequirements = strList("toolRequirements"),
            permissionScopes = strList("permissionScopes"),
            executionWorkflow = strList("executionWorkflow"),
            triggerKeywords = strList("triggerKeywords"),
            testCases = tests,
            version = o.optInt("version", 1),
            versionHistory = history,
            enabled = o.optBoolean("enabled", true),
            validatedForReuse = o.optBoolean("validatedForReuse", false),
            lastValidationSummary = o.optString("lastValidationSummary").takeIf { it.isNotBlank() }
        )
    }

    private fun publishLocked() {
        _skillsFlow.value = listSkills()
    }

    private fun publishAndPersist(context: Context?) {
        publishLocked()
        if (context == null) return
        runCatching {
            val arr = JSONArray()
            skills.values.forEach { arr.put(serializeSkillJson(it)) }
            File(context.applicationContext.filesDir, STORE_FILE).writeText(arr.toString())
        }
    }

    fun clearForTest(context: Context? = null) {
        skills.clear()
        loaded = true
        _skillsFlow.value = emptyList()
        context?.let { File(it.applicationContext.filesDir, STORE_FILE).delete() }
    }
}
