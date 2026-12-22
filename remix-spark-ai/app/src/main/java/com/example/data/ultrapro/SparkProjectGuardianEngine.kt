package com.example.data.ultrapro

import android.content.Context
import com.example.data.agent.DependencyAndGradleEngine
import com.example.data.agent.DependencyGraphReport
import com.example.data.agent.DetectedTechStack
import com.example.data.agent.GradleInspectionReport
import com.example.data.agent.SecurityAndDocsEngine
import com.example.data.agent.SecurityLicenseAuditReport
import com.example.data.agent.VisualQaAndTestingEngine
import com.example.data.coding.CodingTestCaseResult
import com.example.data.coding.CodingWorkspaceProject

enum class ChangeImpactLevel(val label: String) {
    TRIVIAL("Trivial (No Rebuild Needed)"),
    TARGETED("Targeted Module Impact"),
    FULL_PROJECT("Full Project Impact")
}

data class GuardianRegressionAlert(
    val severity: String, // HIGH | MEDIUM | LOW
    val filePath: String,
    val detail: String
)

data class GuardianDuplicateFinding(
    val symbolName: String,
    val files: List<String>
)

data class GuardianSecurityAdvisory(
    val packageName: String,
    val detectedVersion: String,
    val advisorySummary: String
)

data class ProjectGuardianReport(
    val projectId: String,
    val impactLevel: ChangeImpactLevel,
    val skippedFullRebuild: Boolean,
    val affectedModules: List<String>,
    val targetedTestsRun: List<CodingTestCaseResult>,
    val gradleCompatibility: GradleInspectionReport?,
    val dependencyGraph: DependencyGraphReport?,
    val securityLicenseAudit: SecurityLicenseAuditReport,
    val securityAdvisories: List<GuardianSecurityAdvisory>,
    val unusedPackages: List<String>,
    val duplicateImplementations: List<GuardianDuplicateFinding>,
    val regressionAlerts: List<GuardianRegressionAlert>,
    val releaseReady: Boolean,
    val releaseVerificationSummary: String
)

/**
 * MODULE 5 (P5) — Continuous Project Guardian.
 * Performs change-impact analysis after meaningful edits (avoiding redundant full rebuilds on
 * comment/whitespace/docs tweaks), runs targeted tests, checks build & dependency compatibility,
 * flags security advisories, unused packages, duplicate implementations, and regressions, and
 * emits a Release Verification Summary before packaging.
 */
object SparkProjectGuardianEngine {

    private val KNOWN_ADVISORIES: Map<String, Pair<Regex, String>> = mapOf(
        "lodash" to (Regex("^4\\.17\\.(?:[0-9]|1[0-9]|20)$") to "Known prototype pollution advisory in lodash < 4.17.21; upgrade to >= 4.17.21."),
        "axios" to (Regex("^0\\.(?:[0-9]|1[0-9]|2[0-7])\\.") to "Known SSRF/CSRF advisory in axios < 1.6.0; upgrade to >= 1.6.0."),
        "requests" to (Regex("^2\\.(?:[0-9]|1[0-9]|2[0-9]|30|31)\\.") to "Known redirect/cert handling advisory in requests < 2.32.0; upgrade to >= 2.32.3."),
        "log4j-core" to (Regex("^2\\.(?:[0-9]|1[0-6])\\.") to "Critical remote code execution advisory in log4j-core < 2.17.1.")
    )

    fun analyzeAndVerify(
        context: Context,
        project: CodingWorkspaceProject,
        stack: DetectedTechStack,
        changedFiles: Map<String, Pair<String, String>> = emptyMap(), // path -> (before, after)
        runFixes: Boolean = false
    ): ProjectGuardianReport {
        val impact = classifyChangeImpact(changedFiles)
        val affectedModules = identifyAffectedModules(
            if (changedFiles.isEmpty()) project.files.keys else changedFiles.keys
        )

        val securityAudit = SecurityAndDocsEngine.auditProject(project)
        val gradleReport = DependencyAndGradleEngine.inspectAndroidGradle(project)
        val (depGraph, _) = DependencyAndGradleEngine.analyzeAndResolveConflicts(context, project, applyFixes = runFixes)
        val advisories = checkKnownAdvisories(project)
        val unusedPackages = findUnusedPackages(project)
        val duplicates = detectDuplicateImplementations(project)
        val regressions = detectLikelyRegressions(changedFiles)

        val skippedFullRebuild = impact == ChangeImpactLevel.TRIVIAL
        val testResults = if (skippedFullRebuild) {
            emptyList()
        } else {
            VisualQaAndTestingEngine.generateAndRunTests(context, project, stack)
        }

        val failedTests = testResults.count { !it.passed }
        val highRegressions = regressions.count { it.severity == "HIGH" }
        val blockingConflicts = depGraph.conflictsDetected.size
        val releaseReady = securityAudit.passed &&
            advisories.isEmpty() &&
            failedTests == 0 &&
            highRegressions == 0 &&
            (gradleReport == null || gradleReport.warnings.none { it.contains("exceeds compileSdk", ignoreCase = true) })

        val summary = buildString {
            append(if (releaseReady) "Release Verification PASSED" else "Release Verification ATTENTION REQUIRED")
            append(" · Impact: ${impact.label}")
            if (skippedFullRebuild) {
                append(" · Full rebuild skipped for non-functional edit")
            } else {
                append(" · Tests: ${testResults.count { it.passed }}/${testResults.size} passed")
            }
            if (blockingConflicts > 0) append(" · $blockingConflicts dependency conflict(s)")
            if (advisories.isNotEmpty()) append(" · ${advisories.size} security advisory(ies)")
            if (unusedPackages.isNotEmpty()) append(" · ${unusedPackages.size} unused package(s)")
            if (duplicates.isNotEmpty()) append(" · ${duplicates.size} duplicate symbol(s)")
            if (regressions.isNotEmpty()) append(" · ${regressions.size} regression alert(s)")
        }

        return ProjectGuardianReport(
            projectId = project.projectId,
            impactLevel = impact,
            skippedFullRebuild = skippedFullRebuild,
            affectedModules = affectedModules,
            targetedTestsRun = testResults,
            gradleCompatibility = gradleReport,
            dependencyGraph = depGraph,
            securityLicenseAudit = securityAudit,
            securityAdvisories = advisories,
            unusedPackages = unusedPackages,
            duplicateImplementations = duplicates,
            regressionAlerts = regressions,
            releaseReady = releaseReady,
            releaseVerificationSummary = summary
        )
    }

    fun classifyChangeImpact(changedFiles: Map<String, Pair<String, String>>): ChangeImpactLevel {
        if (changedFiles.isEmpty()) return ChangeImpactLevel.TARGETED

        val hasBuildConfigChange = changedFiles.keys.any { path ->
            val l = path.lowercase()
            l.endsWith("build.gradle.kts") || l.endsWith("build.gradle") ||
                l.endsWith("settings.gradle.kts") || l.endsWith("package.json") ||
                l.endsWith("requirements.txt") || l.endsWith("pubspec.yaml") ||
                l.endsWith("androidmanifest.xml")
        }
        if (hasBuildConfigChange) return ChangeImpactLevel.FULL_PROJECT

        val allTrivial = changedFiles.entries.all { (path, pair) ->
            val lower = path.lowercase()
            if (lower.endsWith(".md") || lower.endsWith(".txt")) return@all true
            stripCommentsAndWhitespace(pair.first) == stripCommentsAndWhitespace(pair.second)
        }
        if (allTrivial) return ChangeImpactLevel.TRIVIAL

        return if (changedFiles.size > 6) ChangeImpactLevel.FULL_PROJECT else ChangeImpactLevel.TARGETED
    }

    private fun stripCommentsAndWhitespace(code: String): String {
        return code
            .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
            .replace(Regex("//[^\\n]*"), "")
            .replace(Regex("(?m)^\\s*#[^\\n]*$"), "")
            .replace(Regex("\\s+"), "")
    }

    private fun identifyAffectedModules(paths: Set<String>): List<String> {
        return paths.map { path ->
            when {
                path.startsWith("app/") -> ":app"
                path.contains("/") -> path.substringBefore("/")
                else -> "root"
            }
        }.distinct().sorted()
    }

    private fun checkKnownAdvisories(project: CodingWorkspaceProject): List<GuardianSecurityAdvisory> {
        val findings = mutableListOf<GuardianSecurityAdvisory>()
        val manifestText = project.files.entries
            .filter { (k, _) ->
                k.endsWith("package.json", true) ||
                    k.endsWith("requirements.txt", true) ||
                    k.endsWith("build.gradle.kts", true) ||
                    k.endsWith("build.gradle", true)
            }
            .joinToString("\n") { it.value.content }

        KNOWN_ADVISORIES.forEach { (pkg, pair) ->
            val (verRegex, msg) = pair
            val match = Regex("""(?i)["']?${Regex.escape(pkg)}["']?\s*(?:==|:|["']\s*:\s*["'])\s*[\^~]?([0-9]+\.[0-9]+(?:\.[0-9]+)?)""")
                .find(manifestText)
            val version = match?.groupValues?.getOrNull(1)
            if (version != null && verRegex.containsMatchIn(version)) {
                findings += GuardianSecurityAdvisory(pkg, version, msg)
            }
        }
        return findings
    }

    private fun findUnusedPackages(project: CodingWorkspaceProject): List<String> {
        val sourceCorpus = project.files.entries
            .filterNot { (k, _) ->
                k.endsWith("package.json", true) ||
                    k.endsWith("requirements.txt", true) ||
                    k.endsWith("README.md", true)
            }
            .joinToString("\n") { it.value.content }

        if (sourceCorpus.isBlank()) return emptyList()

        val declared = linkedSetOf<String>()
        project.files["requirements.txt"]?.content?.lines()?.forEach { line ->
            val t = line.trim()
            if (t.isNotBlank() && !t.startsWith("#")) {
                val pkg = t.split("==", ">=", "<=", "~=").first().trim()
                if (pkg.isNotBlank()) declared += pkg
            }
        }
        project.files["package.json"]?.content?.let { pkgJson ->
            val depBlock = Regex(""""dependencies"\s*:\s*\{([^}]*)\}""").find(pkgJson)?.groupValues?.getOrNull(1).orEmpty()
            Regex(""""([a-zA-Z0-9_@/-]+)"\s*:""").findAll(depBlock).forEach { m ->
                declared += m.groupValues[1]
            }
        }

        return declared.filter { pkg ->
            val importStem = pkg.substringAfterLast('/').replace('-', '_')
            !sourceCorpus.contains(pkg, ignoreCase = true) &&
                !sourceCorpus.contains(importStem, ignoreCase = true)
        }
    }

    private fun detectDuplicateImplementations(project: CodingWorkspaceProject): List<GuardianDuplicateFinding> {
        val symbolToFiles = linkedMapOf<String, MutableSet<String>>()
        val declRegex = Regex("""(?m)^\s*(?:(?:export|default|public|private|internal|protected|async|suspend)\s+)*(?:fun|function|def|class)\s+([A-Za-z_][A-Za-z0-9_]{3,})\b""")
        val ignoredNames = setOf("main", "init", "build", "render", "toString", "equals", "hashCode")

        project.files.forEach { (path, node) ->
            if (path.contains("test", ignoreCase = true)) return@forEach
            declRegex.findAll(node.content).forEach { m ->
                val name = m.groupValues[1]
                if (name !in ignoredNames) {
                    symbolToFiles.computeIfAbsent(name) { linkedSetOf() }.add(path)
                }
            }
        }
        return symbolToFiles.entries
            .filter { it.value.size > 1 }
            .map { GuardianDuplicateFinding(symbolName = it.key, files = it.value.toList().sorted()) }
    }

    private fun detectLikelyRegressions(
        changedFiles: Map<String, Pair<String, String>>
    ): List<GuardianRegressionAlert> {
        val alerts = mutableListOf<GuardianRegressionAlert>()
        val fnRegex = Regex("""(?m)^\s*(?:(?:export|default|public|private|internal|async|suspend)\s+)*(?:fun|function|def)\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(""")

        changedFiles.forEach { (path, pair) ->
            val (before, after) = pair
            if (before.isBlank()) return@forEach
            val beforeFns = fnRegex.findAll(before).map { it.groupValues[1] }.toSet()
            val afterFns = fnRegex.findAll(after).map { it.groupValues[1] }.toSet()
            val removed = beforeFns - afterFns
            if (removed.isNotEmpty()) {
                alerts += GuardianRegressionAlert(
                    severity = "HIGH",
                    filePath = path,
                    detail = "Removed existing function signature(s): ${removed.joinToString(", ")} — verify callers."
                )
            }
            if (Regex("""\btry\s*\{""").containsMatchIn(before) && !Regex("""\btry\s*\{""").containsMatchIn(after)) {
                alerts += GuardianRegressionAlert(
                    severity = "MEDIUM",
                    filePath = path,
                    detail = "Removed existing try/catch error-handling guard — verify exception safety."
                )
            }
            if (before.length > 100 && after.isBlank()) {
                alerts += GuardianRegressionAlert(
                    severity = "HIGH",
                    filePath = path,
                    detail = "Previously populated file became empty."
                )
            }
        }
        return alerts
    }
}
