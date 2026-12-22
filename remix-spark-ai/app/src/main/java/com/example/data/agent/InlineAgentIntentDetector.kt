package com.example.data.agent

import com.example.data.coding.CodingLanguage
import com.example.data.engine.IntentDetectionService
import com.example.data.engine.PerMessageWebOverride
import com.example.data.engine.RequestIntent
import com.example.data.engine.ResearchDepthTier
import com.example.data.engine.WebSearchControlPolicy
import com.example.data.engine.WebSearchPolicyDecision
import com.example.data.engine.WebSearchPolicyInput
import com.example.data.gemini.ResolvedInlineAttachment
import com.example.ui.screens.main.SelectedTool

enum class InlineAgentTaskKind {
    GENERAL_CHAT,
    CODING_BUILD,
    CODING_FOLLOW_UP,
    ZIP_INSPECTION_AND_MODIFY,
    ADAPTIVE_RESEARCH,
    COMPUTER_OPERATOR,
    DATA_ANALYSIS,
    SKILL_FORGE,
    EVALUATION_LAB,
    CONNECTOR_ACTION
}

enum class DetectedTechStack(
    val id: String,
    val displayName: String,
    val codingLanguage: CodingLanguage,
    val supportsLiveWebPreview: Boolean
) {
    HTML_CSS_JS("html_css_js", "HTML / CSS / JS", CodingLanguage.HTML_JS_CSS, true),
    TYPESCRIPT("typescript", "TypeScript", CodingLanguage.TYPESCRIPT, true),
    REACT("react", "React", CodingLanguage.TYPESCRIPT, true),
    NEXT_JS("nextjs", "Next.js", CodingLanguage.TYPESCRIPT, true),
    VUE("vue", "Vue", CodingLanguage.TYPESCRIPT, true),
    PYTHON("python", "Python", CodingLanguage.PYTHON, false),
    KOTLIN("kotlin", "Kotlin", CodingLanguage.KOTLIN, false),
    ANDROID("android", "Android", CodingLanguage.KOTLIN, false),
    JAVA("java", "Java", CodingLanguage.JAVA, false),
    FLUTTER_DART("flutter_dart", "Flutter / Dart", CodingLanguage.DART_FLUTTER, false),
    C_CPP("c_cpp", "C / C++", CodingLanguage.JAVA, false),
    SQL("sql", "SQL", CodingLanguage.JAVASCRIPT, false),
    JSON_YAML_SHELL("json_yaml_shell", "JSON / YAML / Shell", CodingLanguage.JAVASCRIPT, false),
    GENERAL("general", "General", CodingLanguage.HTML_JS_CSS, true)
}

data class InlineAgentIntentResult(
    val taskKind: InlineAgentTaskKind,
    val detectedStack: DetectedTechStack,
    val requestsPackageInstall: Boolean,
    val requiresWebPreview: Boolean,
    val webSearchDecision: WebSearchPolicyDecision,
    val inferredProjectTitle: String,
    val reason: String,
    val taskCategory: BuildTaskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
    val taskScope: BuildTaskScope = BuildTaskScope.NEW_PROJECT,
    val requestsRuntimeInstall: Boolean = false,
    val isVisualUiRefinement: Boolean = false,
    val techDecisionRationale: String? = null
) {
    val isAgenticCoding: Boolean
        get() = taskKind == InlineAgentTaskKind.CODING_BUILD ||
            taskKind == InlineAgentTaskKind.CODING_FOLLOW_UP ||
            taskKind == InlineAgentTaskKind.ZIP_INSPECTION_AND_MODIFY

    val isUltraProSpecialized: Boolean
        get() = taskKind == InlineAgentTaskKind.COMPUTER_OPERATOR ||
            taskKind == InlineAgentTaskKind.DATA_ANALYSIS ||
            taskKind == InlineAgentTaskKind.SKILL_FORGE ||
            taskKind == InlineAgentTaskKind.EVALUATION_LAB ||
            taskKind == InlineAgentTaskKind.CONNECTOR_ACTION

    val isInlineOrchestrated: Boolean
        get() = isAgenticCoding || isUltraProSpecialized
}

object InlineAgentIntentDetector {

    private val PURE_CONCEPTUAL_OR_EXPLAIN_REGEX = Regex(
        "(?i)^\\s*(explain|what\\s+is|what\\s+are|define|difference\\s+between|how\\s+does|" +
            "compare\\s+the\\s+concepts|why\\s+does|who\\s+invented|history\\s+of|meaning\\s+of|" +
            "tell\\s+me\\s+a\\s+joke|who\\s+is|where\\s+is|capital\\s+of)\\b"
    )

    private val CODING_ACTION_VERBS = Regex(
        "(?i)\\b(build|create|make|develop|code|write|generate|design|implement|fix|debug|" +
            "refactor|optimize|add|update|modify|convert|scaffold|program|script|clone|redesign|" +
            "improve|upgrade|inspect|audit|repair|patch|resolve|compile|deploy|package|banao|likho)\\b"
    )

    private val CODING_DOMAIN_NOUNS = Regex(
        "(?i)\\b(app|website|web\\s*app|webpage|landing\\s+page|portfolio|dashboard|calculator|" +
            "todo|to-do|timer|game|quiz|form|login\\s+page|signup|component|widget|button|navbar|" +
            "api|backend|server|endpoint|rest\\s*api|fastapi|flask|django|express|node\\.?js|" +
            "react|next\\.?js|vue|tailwind|html|css|javascript|typescript|python|kotlin|" +
            "jetpack\\s+compose|android|java|flutter|dart|c\\+\\+|cpp|sql|sqlite|postgres|database|" +
            "schema|migration|query|yaml|json|dockerfile|bash|shell\\s+script|regex|function|class|module|" +
            "zip|codebase|repository|repo|project|bug|error|stack\\s*trace|exception|unit\\s+test|" +
            "gradle|apk|aab|readme|documentation|dependency|runtime|venv|pip|npm)\\b"
    )

    private val FOLLOW_UP_EDIT_SIGNALS = Regex(
        "(?i)\\b(change|make\\s+the|make\\s+it|add\\s+a|add\\s+dark\\s+mode|dark\\s+mode|light\\s+theme|" +
            "update\\s+the|fix\\s+that|fix\\s+this|fix\\s+the|rename|move\\s+the|move\\s+this|remove\\s+the|" +
            "style\\s+the|responsive|button\\s+color|buttons\\s+smaller|smaller\\s+buttons|primary\\s+color|" +
            "font|spacing|animation|section\\s+upward|export|also\\s+add|now\\s+add|can\\s+you\\s+add|" +
            "instead\\s+use|turn\\s+it\\s+into|improve\\s+the\\s+spacing)\\b"
    )

    private val VISUAL_UI_REFINEMENT_REGEX = Regex(
        "(?i)\\b(make\\s+the\\s+buttons?\\s+smaller|improve\\s+the\\s+spacing|move\\s+this\\s+section|" +
            "move\\s+.*\\s+upward|light\\s+theme|dark\\s+mode|premium\\s+animation|ui\\s+redesign|" +
            "redesign\\s+the\\s+ui|alignment|padding|layout\\s+issue|button\\s+color|typography)\\b"
    )

    private val PACKAGE_INSTALL_REGEX = Regex(
        "(?i)\\b(install|npm\\s+install|pip\\s+install|yarn\\s+add|pnpm\\s+add|add\\s+package|" +
            "add\\s+dependency|use\\s+library|with\\s+axios|with\\s+pandas|with\\s+numpy|" +
            "with\\s+fastapi|with\\s+express|with\\s+tailwindcss|resolve\\s+python\\s+dependenc)\\b"
    )

    private val RUNTIME_INSTALL_REGEX = Regex(
        "(?i)\\b(install\\s+(an?\\s+)?(approved\\s+)?(python|node\\.?js|jdk|java|flutter|dart|gradle|c\\+\\+)\\s*(runtime|environment|sdk|toolchain|venv)?|" +
            "set\\s*up\\s+python\\s+(runtime|environment|venv)|provision\\s+python)\\b"
    )

    private val RESEARCH_EXPLICIT_REGEX = Regex(
        "(?i)\\b(research|latest\\s+news|today'?s\\s+news|current\\s+price|best\\s+laptop|" +
            "best\\s+phone|best\\s+pc|compare\\s+prices|release\\s+date|stock\\s+price|" +
            "search\\s+the\\s+web|search\\s+online|latest\\s+version|weather\\s+in|headlines)\\b"
    )

    fun classify(
        prompt: String,
        attachments: List<ResolvedInlineAttachment> = emptyList(),
        hasActiveProjectInConversation: Boolean = false,
        globalWebSearchEnabled: Boolean = false,
        perMessageOverride: PerMessageWebOverride = PerMessageWebOverride.AUTO,
        explicitResearchTier: ResearchDepthTier? = null,
        selectedTool: SelectedTool? = null,
        parentalWebAllowed: Boolean = true
    ): InlineAgentIntentResult {
        val trimmed = prompt.trim()
        val hasZipAttachment = attachments.any {
            it.mimeType.equals("application/zip", ignoreCase = true) ||
                it.mimeType.equals("application/x-zip-compressed", ignoreCase = true) ||
                it.name.lowercase().endsWith(".zip")
        }
        val hasSourceCodeAttachment = attachments.any { att ->
            val lower = att.name.lowercase()
            lower.endsWith(".html") || lower.endsWith(".css") || lower.endsWith(".js") ||
                lower.endsWith(".ts") || lower.endsWith(".tsx") || lower.endsWith(".py") ||
                lower.endsWith(".kt") || lower.endsWith(".java") || lower.endsWith(".dart") ||
                lower.endsWith(".sql") || lower.endsWith(".json") || lower.endsWith(".yaml") ||
                lower.endsWith(".yml") || lower.endsWith(".sh") || lower.endsWith(".gradle") ||
                lower.endsWith(".kts")
        }

        val baseRequestIntent = IntentDetectionService.detectIntent(
            userQuery = trimmed,
            attachments = attachments,
            selectedTool = selectedTool,
            explicitWebSearch = perMessageOverride == PerMessageWebOverride.FORCE_ON
        )
        val webDecision = WebSearchControlPolicy.resolve(
            WebSearchPolicyInput(
                globalWebSearchEnabled = globalWebSearchEnabled,
                perMessageOverride = perMessageOverride,
                deepThinkEnabled = false,
                explicitResearchTier = explicitResearchTier,
                selectedTool = selectedTool,
                userQuery = trimmed,
                detectedIntent = baseRequestIntent,
                parentalWebAllowed = parentalWebAllowed
            )
        )

        val stack = detectTechStack(trimmed, attachments)
        val requestsRuntime = RUNTIME_INSTALL_REGEX.containsMatchIn(trimmed)
        val requestsPkgInstall = requestsRuntime || PACKAGE_INSTALL_REGEX.containsMatchIn(trimmed)
        val isVisualRefinement = VISUAL_UI_REFINEMENT_REGEX.containsMatchIn(trimmed)
        val projectTitle = inferProjectTitle(trimmed, stack)
        val category = detectTaskCategory(trimmed, stack, hasSourceCodeAttachment)
        val rationale = buildTechDecisionRationale(stack, category)

        if (!hasZipAttachment && !hasSourceCodeAttachment && WebSearchControlPolicy.isSimpleGreetingOrMath(trimmed)) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.GENERAL_CHAT,
                detectedStack = DetectedTechStack.GENERAL,
                requestsPackageInstall = false,
                requiresWebPreview = false,
                webSearchDecision = webDecision,
                inferredProjectTitle = projectTitle,
                reason = "Simple greeting or arithmetic",
                taskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
                taskScope = BuildTaskScope.NEW_PROJECT
            )
        }

        if (hasZipAttachment) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.ZIP_INSPECTION_AND_MODIFY,
                detectedStack = stack,
                requestsPackageInstall = requestsPkgInstall,
                requiresWebPreview = stack.supportsLiveWebPreview,
                webSearchDecision = webDecision,
                inferredProjectTitle = projectTitle,
                reason = "ZIP archive attached in conversation",
                taskCategory = category,
                taskScope = BuildTaskScope.UPLOADED_ZIP_PROJECT,
                requestsRuntimeInstall = requestsRuntime,
                isVisualUiRefinement = isVisualRefinement,
                techDecisionRationale = rationale
            )
        }

        val hasDataAttachment = attachments.any { att ->
            val n = att.name.lowercase()
            n.endsWith(".csv") || n.endsWith(".tsv") || n.endsWith(".xlsx") ||
                n.endsWith(".pdf") || n.endsWith(".sql") ||
                (n.endsWith(".json") && Regex("(?i)\\b(analyz|stat|chart|trend|clean|duplicate|sql|query|compare)\\b").containsMatchIn(trimmed))
        }
        val isDataAnalysisRequest = hasDataAttachment ||
            Regex("(?i)\\b(analyze\\s+(this|my|the)\\s+(csv|excel|xlsx|dataset|data|json|pdf|table)|run\\s+sql\\s+on|statistical\\s+analysis|detect\\s+trends?\\s+in|clean\\s+(this|my)\\s+(csv|dataset))\\b")
                .containsMatchIn(trimmed)
        if (isDataAnalysisRequest) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.DATA_ANALYSIS,
                detectedStack = DetectedTechStack.SQL,
                requestsPackageInstall = false,
                requiresWebPreview = false,
                webSearchDecision = webDecision,
                inferredProjectTitle = "Data Intelligence Analysis",
                reason = "Data Intelligence Lab analysis detected",
                taskCategory = BuildTaskCategory.DATABASE_WORK,
                taskScope = BuildTaskScope.SINGLE_FILE
            )
        }

        val isEvaluationLabRequest = Regex("(?i)\\b(run\\s+(spark\\s+)?(evaluation|eval|benchmark|regression\\s+suite)|spark\\s+evaluation\\s+lab|evaluate\\s+spark\\s+(quality|models?|performance))\\b")
            .containsMatchIn(trimmed)
        if (isEvaluationLabRequest) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.EVALUATION_LAB,
                detectedStack = DetectedTechStack.GENERAL,
                requestsPackageInstall = false,
                requiresWebPreview = false,
                webSearchDecision = webDecision,
                inferredProjectTitle = "Spark Evaluation Benchmark",
                reason = "Evaluation Lab benchmark requested",
                taskCategory = BuildTaskCategory.BUILD_AND_DEPLOY,
                taskScope = BuildTaskScope.EXISTING_SAVED_PROJECT
            )
        }

        val isSkillForgeRequest = Regex("(?i)\\b(create|forge|build|make|define)\\s+(a\\s+)?(reusable\\s+)?(agent\\s+)?skill\\b|\\bskill\\s+forge\\b")
            .containsMatchIn(trimmed)
        if (isSkillForgeRequest) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.SKILL_FORGE,
                detectedStack = DetectedTechStack.GENERAL,
                requestsPackageInstall = false,
                requiresWebPreview = false,
                webSearchDecision = webDecision,
                inferredProjectTitle = "Skill Forge Workflow",
                reason = "Reusable agent skill creation detected",
                taskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
                taskScope = BuildTaskScope.NEW_PROJECT
            )
        }

        val isComputerOperatorRequest = Regex("(?i)\\b(open\\s+and\\s+inspect|inspect\\s+(web\\s*page|website|url|https?://)|browser\\s+(automation|workflow|operator|session)|test\\s+(developed|my)\\s+website\\s+in\\s+browser)\\b")
            .containsMatchIn(trimmed)
        if (isComputerOperatorRequest) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.COMPUTER_OPERATOR,
                detectedStack = DetectedTechStack.HTML_CSS_JS,
                requestsPackageInstall = false,
                requiresWebPreview = true,
                webSearchDecision = webDecision,
                inferredProjectTitle = "Computer Operator Session",
                reason = "Isolated browser automation / inspection detected",
                taskCategory = BuildTaskCategory.WEBSITE_DEVELOPMENT,
                taskScope = BuildTaskScope.EXISTING_SAVED_PROJECT
            )
        }

        val isConnectorRequest = Regex("(?i)\\b(import\\s+openapi|register\\s+(api|mcp|oauth)\\s+connector|connector\\s+fabric|discover\\s+connector\\s+tools)\\b")
            .containsMatchIn(trimmed)
        if (isConnectorRequest) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.CONNECTOR_ACTION,
                detectedStack = DetectedTechStack.JSON_YAML_SHELL,
                requestsPackageInstall = false,
                requiresWebPreview = false,
                webSearchDecision = webDecision,
                inferredProjectTitle = "Connector Fabric Action",
                reason = "Connector Fabric tool/schema integration detected",
                taskCategory = BuildTaskCategory.BACKEND_DEVELOPMENT,
                taskScope = BuildTaskScope.EXISTING_SAVED_PROJECT
            )
        }

        val hasCodingVerb = CODING_ACTION_VERBS.containsMatchIn(trimmed)
        val hasCodingNoun = CODING_DOMAIN_NOUNS.containsMatchIn(trimmed)
        val looksExplicitResearch = (RESEARCH_EXPLICIT_REGEX.containsMatchIn(trimmed) ||
            baseRequestIntent in setOf(
                RequestIntent.LIVE_NEWS,
                RequestIntent.ONLINE_PRICE_RESEARCH,
                RequestIntent.PRODUCT_RESEARCH,
                RequestIntent.WEB_SEARCH
            )) && !(hasCodingVerb && hasCodingNoun)

        if (looksExplicitResearch && !hasSourceCodeAttachment) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.ADAPTIVE_RESEARCH,
                detectedStack = DetectedTechStack.GENERAL,
                requestsPackageInstall = false,
                requiresWebPreview = false,
                webSearchDecision = webDecision,
                inferredProjectTitle = projectTitle,
                reason = "Research / live information query",
                taskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
                taskScope = BuildTaskScope.NEW_PROJECT
            )
        }

        val isPureConceptual = PURE_CONCEPTUAL_OR_EXPLAIN_REGEX.containsMatchIn(trimmed) &&
            !hasSourceCodeAttachment &&
            !Regex("(?i)\\b(write|build|create|code|generate|fix|debug|implement|install|analyze|evaluate|inspect|forge)\\b").containsMatchIn(trimmed)
        if (isPureConceptual) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.GENERAL_CHAT,
                detectedStack = stack,
                requestsPackageInstall = false,
                requiresWebPreview = false,
                webSearchDecision = webDecision,
                inferredProjectTitle = projectTitle,
                reason = "Conceptual explanation or general question",
                taskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
                taskScope = BuildTaskScope.NEW_PROJECT
            )
        }

        if (hasActiveProjectInConversation &&
            (FOLLOW_UP_EDIT_SIGNALS.containsMatchIn(trimmed) || isVisualRefinement || (hasCodingVerb && !looksExplicitResearch))
        ) {
            val scope = if (category == BuildTaskCategory.BUG_FIXING || isVisualRefinement) {
                BuildTaskScope.BUG_OR_IMPROVEMENT
            } else {
                BuildTaskScope.EXISTING_SAVED_PROJECT
            }
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.CODING_FOLLOW_UP,
                detectedStack = stack,
                requestsPackageInstall = requestsPkgInstall,
                requiresWebPreview = stack.supportsLiveWebPreview,
                webSearchDecision = webDecision,
                inferredProjectTitle = projectTitle,
                reason = "Follow-up modification on active conversation project",
                taskCategory = category,
                taskScope = scope,
                requestsRuntimeInstall = requestsRuntime,
                isVisualUiRefinement = isVisualRefinement,
                techDecisionRationale = rationale
            )
        }

        val isDirectCodingBuild = hasSourceCodeAttachment ||
            requestsRuntime ||
            (hasCodingVerb && hasCodingNoun) ||
            Regex("(?i)\\b(write\\s+(a|an|me)\\s+(python|kotlin|java|js|javascript|typescript|sql|bash|html|react)|fix\\s+(this|the|my)\\s+(code|bug|error|script|gradle)|debug\\s+(this|my))\\b")
                .containsMatchIn(trimmed) ||
            Regex("(?i)^(build|create|make|code|develop)\\s+(a|an|me)\\s+").containsMatchIn(trimmed)

        if (isDirectCodingBuild) {
            val scope = when {
                hasSourceCodeAttachment && attachments.size == 1 -> BuildTaskScope.SINGLE_FILE
                category == BuildTaskCategory.SINGLE_FILE -> BuildTaskScope.SINGLE_FILE
                category == BuildTaskCategory.BUG_FIXING -> BuildTaskScope.BUG_OR_IMPROVEMENT
                else -> BuildTaskScope.NEW_PROJECT
            }
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.CODING_BUILD,
                detectedStack = stack,
                requestsPackageInstall = requestsPkgInstall,
                requiresWebPreview = stack.supportsLiveWebPreview,
                webSearchDecision = webDecision,
                inferredProjectTitle = projectTitle,
                reason = "Automatically detected ${category.displayName} (${stack.displayName})",
                taskCategory = category,
                taskScope = scope,
                requestsRuntimeInstall = requestsRuntime,
                isVisualUiRefinement = isVisualRefinement,
                techDecisionRationale = rationale
            )
        }

        if (webDecision.shouldExecuteSearch) {
            return InlineAgentIntentResult(
                taskKind = InlineAgentTaskKind.ADAPTIVE_RESEARCH,
                detectedStack = DetectedTechStack.GENERAL,
                requestsPackageInstall = false,
                requiresWebPreview = false,
                webSearchDecision = webDecision,
                inferredProjectTitle = projectTitle,
                reason = webDecision.reason,
                taskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
                taskScope = BuildTaskScope.NEW_PROJECT
            )
        }

        return InlineAgentIntentResult(
            taskKind = InlineAgentTaskKind.GENERAL_CHAT,
            detectedStack = DetectedTechStack.GENERAL,
            requestsPackageInstall = false,
            requiresWebPreview = false,
            webSearchDecision = webDecision,
            inferredProjectTitle = projectTitle,
            reason = "Standard Spark conversation",
            taskCategory = BuildTaskCategory.GENERAL_CONVERSATION,
            taskScope = BuildTaskScope.NEW_PROJECT
        )
    }

    fun shouldStayInNormalChatDuringActiveTask(prompt: String, attachments: List<ResolvedInlineAttachment> = emptyList()): Boolean {
        val result = classify(
            prompt = prompt,
            attachments = attachments,
            hasActiveProjectInConversation = false
        )
        return result.taskKind == InlineAgentTaskKind.GENERAL_CHAT && !FOLLOW_UP_EDIT_SIGNALS.containsMatchIn(prompt)
    }

    fun detectTaskCategory(
        prompt: String,
        stack: DetectedTechStack,
        hasSingleCodeAttachment: Boolean = false
    ): BuildTaskCategory {
        val lower = prompt.lowercase()
        return when {
            Regex("\\b(bug|fix|error|crash|exception|stack\\s*trace|debug|failing\\s+test|conflict)\\b").containsMatchIn(lower) ->
                BuildTaskCategory.BUG_FIXING
            VISUAL_UI_REFINEMENT_REGEX.containsMatchIn(lower) || lower.contains("redesign") ->
                BuildTaskCategory.UI_REDESIGN
            Regex("\\b(readme|documentation|docs|docstring|api\\s+docs)\\b").containsMatchIn(lower) &&
                !lower.contains("build an app") ->
                BuildTaskCategory.DOCUMENTATION
            Regex("\\b(deploy|release\\s+build|apk|aab|ci/cd|dockerfile|packaging)\\b").containsMatchIn(lower) ->
                BuildTaskCategory.BUILD_AND_DEPLOY
            Regex("\\b(upgrade|migrate|modernize|bump\\s+version)\\b").containsMatchIn(lower) ->
                BuildTaskCategory.PROJECT_UPGRADE
            stack == DetectedTechStack.ANDROID -> BuildTaskCategory.ANDROID_DEVELOPMENT
            stack == DetectedTechStack.FLUTTER_DART -> BuildTaskCategory.FLUTTER_DEVELOPMENT
            stack == DetectedTechStack.PYTHON -> BuildTaskCategory.PYTHON_APPLICATION
            stack == DetectedTechStack.SQL || Regex("\\b(database|schema|migration|table|sqlite|postgres)\\b").containsMatchIn(lower) ->
                BuildTaskCategory.DATABASE_WORK
            Regex("\\b(backend|rest\\s*api|server|endpoint|express|fastapi|flask|spring)\\b").containsMatchIn(lower) ->
                BuildTaskCategory.BACKEND_DEVELOPMENT
            hasSingleCodeAttachment || Regex("\\b(single\\s+file|one\\s+file|script|regex|function)\\b").containsMatchIn(lower) ->
                BuildTaskCategory.SINGLE_FILE
            Regex("\\b(add\\s+feature|implement\\s+feature|support\\s+for)\\b").containsMatchIn(lower) ->
                BuildTaskCategory.FEATURE_IMPLEMENTATION
            stack.supportsLiveWebPreview -> BuildTaskCategory.WEBSITE_DEVELOPMENT
            else -> BuildTaskCategory.FEATURE_IMPLEMENTATION
        }
    }

    fun detectTechStack(
        prompt: String,
        attachments: List<ResolvedInlineAttachment> = emptyList()
    ): DetectedTechStack {
        val lower = prompt.lowercase()
        val extNames = attachments.map { it.name.lowercase() }

        return when {
            Regex("\\bnext\\.?js\\b").containsMatchIn(lower) -> DetectedTechStack.NEXT_JS
            Regex("\\breact(\\.js)?\\b|\\bjsx\\b|\\btsx\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".tsx") || it.endsWith(".jsx") } -> DetectedTechStack.REACT
            Regex("\\bvue(\\.js)?\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".vue") } -> DetectedTechStack.VUE
            Regex("\\bandroid\\b|\\bjetpack\\s+compose\\b|\\bgradle\\b|\\bapk\\b|\\baab\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".gradle") || it.endsWith(".gradle.kts") } ->
                DetectedTechStack.ANDROID
            Regex("\\bkotlin\\b|\\b\\.kts?\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".kt") || it.endsWith(".kts") } -> DetectedTechStack.KOTLIN
            Regex("\\bflutter\\b|\\bdart\\b|\\bpubspec\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".dart") } -> DetectedTechStack.FLUTTER_DART
            Regex("\\bpython\\b|\\bfastapi\\b|\\bflask\\b|\\bdjango\\b|\\bpytest\\b|\\bpandas\\b|\\bpip\\b|\\bvenv\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".py") } -> DetectedTechStack.PYTHON
            Regex("\\btypescript\\b|\\bts\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".ts") } -> DetectedTechStack.TYPESCRIPT
            Regex("\\bjava\\b|\\bspring\\s*boot\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".java") } -> DetectedTechStack.JAVA
            Regex("(?:^|\\s|\\()c\\+\\+(?=\\s|$|[.,)])|\\bcpp\\b|(?:^|\\s)g\\+\\+(?=\\s|$)|\\bgcc\\b|\\bc\\s+program\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".cpp") || it.endsWith(".c") || it.endsWith(".h") } -> DetectedTechStack.C_CPP
            Regex("\\bsql\\b|\\bsqlite\\b|\\bpostgres\\b|\\bmysql\\b|\\bdatabase\\s+schema\\b|\\bselect\\s+.*\\s+from\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".sql") } -> DetectedTechStack.SQL
            Regex("\\byaml\\b|\\byml\\b|\\bjson\\s+schema\\b|\\bbash\\b|\\bshell\\s+script\\b|\\b\\.sh\\b").containsMatchIn(lower) ||
                extNames.any { it.endsWith(".yaml") || it.endsWith(".yml") || it.endsWith(".sh") } ->
                DetectedTechStack.JSON_YAML_SHELL
            else -> DetectedTechStack.HTML_CSS_JS
        }
    }

    private fun buildTechDecisionRationale(stack: DetectedTechStack, category: BuildTaskCategory): String? {
        return when (stack) {
            DetectedTechStack.HTML_CSS_JS ->
                "Selected self-contained HTML, CSS, and vanilla JavaScript so the live sandbox preview renders immediately with zero external CDN dependencies."
            DetectedTechStack.ANDROID ->
                "Selected Kotlin + Jetpack Compose with Gradle Wrapper configuration for modern Material 3 Android structure."
            DetectedTechStack.PYTHON ->
                "Selected modular Python 3 with an isolated project requirements manifest and unittest suite."
            DetectedTechStack.FLUTTER_DART ->
                "Selected Flutter + Dart with pinned pubspec constraints and widget tests."
            DetectedTechStack.SQL ->
                "Selected portable ANSI/SQLite-compatible schema and migration scripts."
            else -> if (category == BuildTaskCategory.BACKEND_DEVELOPMENT) {
                "Selected structured ${stack.displayName} service modules with typed models and test coverage."
            } else null
        }
    }

    private fun inferProjectTitle(prompt: String, stack: DetectedTechStack): String {
        val cleaned = prompt
            .replace(Regex("(?i)^(please\\s+)?(build|create|make|develop|write|generate|design)\\s+(me\\s+)?(a|an|the)?\\s*"), "")
            .replace(Regex("[^A-Za-z0-9\\s-]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(4)
            .joinToString(" ")
        return if (cleaned.length >= 3) {
            cleaned.replaceFirstChar { it.uppercase() }
        } else {
            "${stack.displayName} App"
        }
    }
}
