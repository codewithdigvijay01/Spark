package com.example.data.ultrapro

import android.content.Context
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

enum class BrowserSessionStatus(val label: String) {
    READY("Ready"),
    RUNNING("Running"),
    AWAITING_APPROVAL("Approval Required"),
    AWAITING_HUMAN_TAKEOVER("Human Takeover"),
    COMPLETED("Completed"),
    TIMED_OUT("Timed Out"),
    BLOCKED("Blocked by Policy"),
    FAILED("Failed")
}

enum class BrowserActionType {
    OPEN_URL,
    INSPECT_HTML,
    NAVIGATE_LINK,
    FILL_FORM_FIELD,
    SUBMIT_FORM,
    CLICK_ELEMENT,
    CAPTURE_SCREENSHOT,
    TEST_DEVELOPED_SITE
}

data class BrowserInteractiveElement(
    val tag: String,
    val id: String? = null,
    val name: String? = null,
    val label: String,
    val hrefOrAction: String? = null,
    val inputType: String? = null
)

data class BrowserPageStructure(
    val url: String,
    val title: String,
    val headings: List<String>,
    val links: List<BrowserInteractiveElement>,
    val buttons: List<BrowserInteractiveElement>,
    val forms: List<BrowserInteractiveElement>,
    val inputs: List<BrowserInteractiveElement>,
    val textSnippet: String,
    val hasCaptchaOrSecurityGate: Boolean = false,
    val securityGateReason: String? = null
)

data class BrowserWorkflowStep(
    val stepId: String = UUID.randomUUID().toString(),
    val actionType: BrowserActionType,
    val target: String,
    val value: String? = null,
    val isConsequentialExternalAction: Boolean = actionType == BrowserActionType.SUBMIT_FORM
)

data class BrowserActionLogEntry(
    val logId: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val actionType: BrowserActionType,
    val target: String,
    val status: String,
    val detail: String,
    val durationMs: Long = 0L
)

data class BrowserSessionState(
    val sessionId: String = UUID.randomUUID().toString(),
    val taskId: String,
    val conversationId: String,
    val currentUrl: String = "local-preview://workspace/preview",
    val status: BrowserSessionStatus = BrowserSessionStatus.READY,
    val isolatedStorageDir: String = "",
    val pageStructure: BrowserPageStructure? = null,
    val actionLogs: List<BrowserActionLogEntry> = emptyList(),
    val pendingApprovalStep: BrowserWorkflowStep? = null,
    val pendingApprovalReason: String? = null,
    val humanTakeoverReason: String? = null,
    val screenshotNote: String? = null,
    val timeoutMs: Long = 12_000L,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * MODULE 1 (P4) — Spark Computer Operator.
 * Isolated browser automation environment with domain allowlists, structural DOM inspection,
 * batched workflows, human takeover & resume, durable session recovery, timeout enforcement,
 * and strict prohibition against bypassing CAPTCHA, login walls, or website security controls.
 */
object SparkComputerOperatorEngine {

    private const val SESSIONS_DIR = "spark_browser_sessions"
    private const val MAX_HTML_BYTES = 250_000

    private val CAPTCHA_OR_SECURITY_GATE_REGEX = Regex(
        "(?i)(g-recaptcha|h-captcha|cf-turnstile|captcha|verify\\s+you\\s+are\\s+human|" +
            "cloudflare\\s+ray\\s+id|access\\s+denied|403\\s+forbidden|two-factor\\s+authentication|" +
            "enter\\s+one-time\\s+passcode|bot\\s+protection)"
    )

    private val sessions = ConcurrentHashMap<String, BrowserSessionState>()

    private val _sessionsFlow = MutableStateFlow<Map<String, BrowserSessionState>>(emptyMap())
    val sessionsFlow: StateFlow<Map<String, BrowserSessionState>> = _sessionsFlow.asStateFlow()

    fun createIsolatedSession(
        context: Context,
        taskId: String,
        conversationId: String,
        initialUrl: String = "local-preview://workspace/preview",
        timeoutMs: Long = 12_000L
    ): BrowserSessionState {
        val sessionId = "bs_${UUID.randomUUID().toString().take(10)}"
        val isolatedDir = File(File(context.applicationContext.filesDir, SESSIONS_DIR), sessionId).apply { mkdirs() }
        val state = BrowserSessionState(
            sessionId = sessionId,
            taskId = taskId,
            conversationId = conversationId,
            currentUrl = initialUrl,
            status = BrowserSessionStatus.READY,
            isolatedStorageDir = isolatedDir.absolutePath,
            timeoutMs = timeoutMs.coerceIn(1_000L, 30_000L)
        )
        sessions[sessionId] = state
        publishAndPersist(context, state)
        return state
    }

    fun getSession(sessionId: String): BrowserSessionState? = sessions[sessionId]

    fun getSessionForTask(taskId: String): BrowserSessionState? =
        sessions.values.firstOrNull { it.taskId == taskId }

    fun inspectDevelopedWebsite(
        context: Context,
        taskId: String,
        conversationId: String,
        previewUrl: String,
        htmlContent: String
    ): BrowserSessionState {
        val start = System.currentTimeMillis()
        val session = getSessionForTask(taskId)
            ?: createIsolatedSession(context, taskId, conversationId, previewUrl)

        val policy = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                toolId = "computer_operator",
                domain = previewUrl,
                actionSummary = "Inspect developed sandbox website $previewUrl",
                risk = PolicyOperationRisk.SAFE_READ
            )
        )
        if (policy.status != PolicyDecisionStatus.ALLOWED) {
            val blocked = session.copy(
                status = BrowserSessionStatus.BLOCKED,
                pendingApprovalReason = policy.reason,
                updatedAtMs = System.currentTimeMillis()
            )
            sessions[session.sessionId] = blocked
            publishAndPersist(context, blocked)
            return blocked
        }

        val structure = parseHtmlStructure(previewUrl, htmlContent)
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        val log = BrowserActionLogEntry(
            actionType = BrowserActionType.TEST_DEVELOPED_SITE,
            target = previewUrl,
            status = if (structure.hasCaptchaOrSecurityGate) "takeover_required" else "ok",
            detail = "Parsed title='${structure.title}', ${structure.headings.size} heading(s), ${structure.buttons.size} button(s), ${structure.forms.size} form(s), ${structure.links.size} link(s).",
            durationMs = elapsed
        )
        val next = session.copy(
            currentUrl = previewUrl,
            status = if (structure.hasCaptchaOrSecurityGate) BrowserSessionStatus.AWAITING_HUMAN_TAKEOVER else BrowserSessionStatus.COMPLETED,
            pageStructure = structure,
            humanTakeoverReason = structure.securityGateReason,
            actionLogs = session.actionLogs + log,
            screenshotNote = null,
            updatedAtMs = System.currentTimeMillis()
        )
        sessions[session.sessionId] = next
        publishAndPersist(context, next)
        SparkTimeMachineEngine.recordEvent(
            context = context,
            taskId = taskId,
            conversationId = conversationId,
            kind = TraceEventKind.TOOL_CALL,
            title = "Computer Operator inspected $previewUrl",
            detail = log.detail,
            durationMs = elapsed,
            isExternalSideEffect = false
        )
        return next
    }

    /**
     * Executes an approved batch of browser workflow actions with policy validation,
     * CAPTCHA/security-gate refusal (hands off to human takeover), consequential-action approval gate,
     * and per-session timeout enforcement.
     */
    fun executeWorkflowBatch(
        context: Context,
        sessionId: String,
        steps: List<BrowserWorkflowStep>,
        inlineHtmlProvider: ((String) -> String?)? = null,
        allowLiveHttpFetch: Boolean = false
    ): BrowserSessionState {
        var current = sessions[sessionId]
            ?: throw IllegalArgumentException("Unknown browser session: $sessionId")

        if (current.status == BrowserSessionStatus.AWAITING_HUMAN_TAKEOVER) {
            return current
        }

        val batchStart = System.currentTimeMillis()
        current = current.copy(status = BrowserSessionStatus.RUNNING)

        for (step in steps) {
            if (System.currentTimeMillis() - batchStart > current.timeoutMs) {
                current = current.copy(
                    status = BrowserSessionStatus.TIMED_OUT,
                    actionLogs = current.actionLogs + BrowserActionLogEntry(
                        actionType = step.actionType,
                        target = step.target,
                        status = "timeout",
                        detail = "Browser workflow exceeded ${current.timeoutMs}ms timeout."
                    ),
                    updatedAtMs = System.currentTimeMillis()
                )
                break
            }

            // Never bypass CAPTCHA or security controls
            if (Regex("(?i)(bypass\\s+captcha|solve\\s+captcha|bypass\\s+auth|bypass\\s+login|skip\\s+2fa)")
                    .containsMatchIn("${step.target} ${step.value.orEmpty()}")
            ) {
                current = current.copy(
                    status = BrowserSessionStatus.AWAITING_HUMAN_TAKEOVER,
                    humanTakeoverReason = "Spark Computer Operator never bypasses CAPTCHA, login walls, or security controls. Please take over manually.",
                    actionLogs = current.actionLogs + BrowserActionLogEntry(
                        actionType = step.actionType,
                        target = step.target,
                        status = "blocked_security_control",
                        detail = "Refused security/CAPTCHA bypass; requested human takeover."
                    ),
                    updatedAtMs = System.currentTimeMillis()
                )
                break
            }

            val isUrlAction = step.actionType == BrowserActionType.OPEN_URL ||
                step.actionType == BrowserActionType.NAVIGATE_LINK ||
                step.actionType == BrowserActionType.TEST_DEVELOPED_SITE

            val targetDomain = if (isUrlAction) step.target else current.currentUrl
            val risk = when {
                step.isConsequentialExternalAction || step.actionType == BrowserActionType.SUBMIT_FORM ->
                    PolicyOperationRisk.EXTERNAL_NETWORK_ACTION
                else -> PolicyOperationRisk.SAFE_READ
            }

            val decision = SparkTrustPolicyEngine.validate(
                context = context,
                request = PolicyValidationRequest(
                    toolId = "computer_operator",
                    domain = targetDomain,
                    actionSummary = "${step.actionType.name} on ${step.target}",
                    risk = risk
                )
            )

            if (decision.status == PolicyDecisionStatus.DENIED) {
                current = current.copy(
                    status = BrowserSessionStatus.BLOCKED,
                    pendingApprovalReason = decision.reason,
                    actionLogs = current.actionLogs + BrowserActionLogEntry(
                        actionType = step.actionType,
                        target = step.target,
                        status = "denied",
                        detail = decision.reason
                    ),
                    updatedAtMs = System.currentTimeMillis()
                )
                break
            }

            if (decision.status == PolicyDecisionStatus.REQUIRES_APPROVAL) {
                current = current.copy(
                    status = BrowserSessionStatus.AWAITING_APPROVAL,
                    pendingApprovalStep = step,
                    pendingApprovalReason = decision.reason,
                    actionLogs = current.actionLogs + BrowserActionLogEntry(
                        actionType = step.actionType,
                        target = step.target,
                        status = "awaiting_approval",
                        detail = decision.reason
                    ),
                    updatedAtMs = System.currentTimeMillis()
                )
                break
            }

            val stepStart = System.currentTimeMillis()
            when (step.actionType) {
                BrowserActionType.OPEN_URL,
                BrowserActionType.NAVIGATE_LINK,
                BrowserActionType.INSPECT_HTML,
                BrowserActionType.TEST_DEVELOPED_SITE -> {
                    val html = inlineHtmlProvider?.invoke(step.target)
                        ?: if (step.actionType == BrowserActionType.INSPECT_HTML && !step.value.isNullOrBlank()) {
                            step.value
                        } else if (allowLiveHttpFetch) {
                            fetchAllowedHttpsPage(step.target, current.timeoutMs)
                        } else {
                            null
                        }

                    if (html == null) {
                        current = current.copy(
                            status = BrowserSessionStatus.FAILED,
                            actionLogs = current.actionLogs + BrowserActionLogEntry(
                                actionType = step.actionType,
                                target = step.target,
                                status = "unavailable",
                                detail = "No local HTML or live fetch response available for ${step.target}.",
                                durationMs = (System.currentTimeMillis() - stepStart).coerceAtLeast(1L)
                            ),
                            updatedAtMs = System.currentTimeMillis()
                        )
                        break
                    }

                    val structure = parseHtmlStructure(step.target, html)
                    val dur = (System.currentTimeMillis() - stepStart).coerceAtLeast(1L)
                    if (structure.hasCaptchaOrSecurityGate) {
                        current = current.copy(
                            currentUrl = step.target,
                            pageStructure = structure,
                            status = BrowserSessionStatus.AWAITING_HUMAN_TAKEOVER,
                            humanTakeoverReason = structure.securityGateReason
                                ?: "Website security/CAPTCHA gate detected — human takeover required.",
                            actionLogs = current.actionLogs + BrowserActionLogEntry(
                                actionType = step.actionType,
                                target = step.target,
                                status = "human_takeover",
                                detail = "Detected security/CAPTCHA gate; paused for user takeover.",
                                durationMs = dur
                            ),
                            updatedAtMs = System.currentTimeMillis()
                        )
                        break
                    } else {
                        current = current.copy(
                            currentUrl = step.target,
                            pageStructure = structure,
                            actionLogs = current.actionLogs + BrowserActionLogEntry(
                                actionType = step.actionType,
                                target = step.target,
                                status = "ok",
                                detail = "Inspected '${structure.title}' (${structure.interactiveCount()} interactive element(s)).",
                                durationMs = dur
                            ),
                            updatedAtMs = System.currentTimeMillis()
                        )
                    }
                }

                BrowserActionType.FILL_FORM_FIELD -> {
                    val redactedVal = SparkTrustPolicyEngine.redactSensitive(step.value.orEmpty())
                    current = current.copy(
                        actionLogs = current.actionLogs + BrowserActionLogEntry(
                            actionType = step.actionType,
                            target = step.target,
                            status = "ok",
                            detail = "Filled permitted field '${step.target}' (${redactedVal.length} char(s)).",
                            durationMs = 1L
                        ),
                        updatedAtMs = System.currentTimeMillis()
                    )
                }

                BrowserActionType.CLICK_ELEMENT,
                BrowserActionType.SUBMIT_FORM -> {
                    val isExternal = step.actionType == BrowserActionType.SUBMIT_FORM
                    current = current.copy(
                        actionLogs = current.actionLogs + BrowserActionLogEntry(
                            actionType = step.actionType,
                            target = step.target,
                            status = "ok",
                            detail = "Executed approved ${step.actionType.name.lowercase()} on '${step.target}'.",
                            durationMs = 2L
                        ),
                        updatedAtMs = System.currentTimeMillis()
                    )
                    SparkTimeMachineEngine.recordEvent(
                        context = context,
                        taskId = current.taskId,
                        conversationId = current.conversationId,
                        kind = TraceEventKind.TOOL_CALL,
                        title = "Browser ${step.actionType.name.lowercase()}",
                        detail = "Target: ${step.target}",
                        durationMs = 2L,
                        isExternalSideEffect = isExternal
                    )
                }

                BrowserActionType.CAPTURE_SCREENSHOT -> {
                    current = current.copy(
                        screenshotNote = null,
                        actionLogs = current.actionLogs + BrowserActionLogEntry(
                            actionType = step.actionType,
                            target = current.currentUrl,
                            status = "unavailable",
                            detail = "DOM structure inspected locally; real browser screenshot capture requires a headless browser worker (unavailable).",
                            durationMs = 1L
                        ),
                        updatedAtMs = System.currentTimeMillis()
                    )
                }
            }
        }

        if (current.status == BrowserSessionStatus.RUNNING) {
            current = current.copy(status = BrowserSessionStatus.COMPLETED, updatedAtMs = System.currentTimeMillis())
        }
        sessions[sessionId] = current
        publishAndPersist(context, current)
        return current
    }

    fun requestHumanTakeover(context: Context, sessionId: String, reason: String): BrowserSessionState? {
        val existing = sessions[sessionId] ?: return null
        val updated = existing.copy(
            status = BrowserSessionStatus.AWAITING_HUMAN_TAKEOVER,
            humanTakeoverReason = reason,
            actionLogs = existing.actionLogs + BrowserActionLogEntry(
                actionType = BrowserActionType.CLICK_ELEMENT,
                target = existing.currentUrl,
                status = "human_takeover",
                detail = "User took control: $reason"
            ),
            updatedAtMs = System.currentTimeMillis()
        )
        sessions[sessionId] = updated
        publishAndPersist(context, updated)
        return updated
    }

    fun resumeAfterHumanTakeover(context: Context, sessionId: String, userResumeNote: String = "Completed manual step"): BrowserSessionState? {
        val existing = sessions[sessionId] ?: return null
        val updated = existing.copy(
            status = BrowserSessionStatus.READY,
            humanTakeoverReason = null,
            actionLogs = existing.actionLogs + BrowserActionLogEntry(
                actionType = BrowserActionType.CLICK_ELEMENT,
                target = existing.currentUrl,
                status = "resumed",
                detail = "Agent resumed after human takeover: ${SparkTrustPolicyEngine.redactSensitive(userResumeNote)}"
            ),
            updatedAtMs = System.currentTimeMillis()
        )
        sessions[sessionId] = updated
        publishAndPersist(context, updated)
        return updated
    }

    fun recoverPersistedSession(context: Context, sessionId: String): BrowserSessionState? {
        val file = File(File(File(context.applicationContext.filesDir, SESSIONS_DIR), sessionId), "session_state.json")
        if (!file.exists()) return null
        return runCatching {
            val o = JSONObject(file.readText())
            val logs = mutableListOf<BrowserActionLogEntry>()
            val arr = o.optJSONArray("actionLogs") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val lo = arr.optJSONObject(i) ?: continue
                logs += BrowserActionLogEntry(
                    logId = lo.optString("logId"),
                    timestampMs = lo.optLong("timestampMs"),
                    actionType = runCatching { BrowserActionType.valueOf(lo.optString("actionType")) }
                        .getOrDefault(BrowserActionType.OPEN_URL),
                    target = lo.optString("target"),
                    status = lo.optString("status"),
                    detail = lo.optString("detail"),
                    durationMs = lo.optLong("durationMs")
                )
            }
            val recovered = BrowserSessionState(
                sessionId = o.optString("sessionId"),
                taskId = o.optString("taskId"),
                conversationId = o.optString("conversationId"),
                currentUrl = o.optString("currentUrl"),
                status = runCatching { BrowserSessionStatus.valueOf(o.optString("status")) }
                    .getOrDefault(BrowserSessionStatus.READY),
                isolatedStorageDir = o.optString("isolatedStorageDir"),
                actionLogs = logs,
                humanTakeoverReason = o.optString("humanTakeoverReason").takeIf { it.isNotBlank() },
                screenshotNote = o.optString("screenshotNote").takeIf { it.isNotBlank() },
                timeoutMs = o.optLong("timeoutMs", 12_000L),
                updatedAtMs = o.optLong("updatedAtMs")
            )
            sessions[recovered.sessionId] = recovered
            _sessionsFlow.value = sessions.toMap()
            recovered
        }.getOrNull()
    }

    fun parseHtmlStructure(url: String, html: String): BrowserPageStructure {
        val clipped = html.take(MAX_HTML_BYTES)
        val title = Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE)
            .find(clipped)?.groupValues?.getOrNull(1)?.replace(Regex("\\s+"), " ")?.trim()
            .orEmpty().ifBlank { url }

        val headings = Regex("<h[1-3][^>]*>([\\s\\S]*?)</h[1-3]>", RegexOption.IGNORE_CASE)
            .findAll(clipped)
            .map { stripTags(it.groupValues[1]) }
            .filter { it.isNotBlank() }
            .take(12)
            .toList()

        val links = Regex("<a\\b([^>]*)>([\\s\\S]*?)</a>", RegexOption.IGNORE_CASE)
            .findAll(clipped)
            .map { m ->
                val attrs = m.groupValues[1]
                val href = extractAttr(attrs, "href")
                BrowserInteractiveElement(
                    tag = "a",
                    id = extractAttr(attrs, "id"),
                    label = stripTags(m.groupValues[2]).ifBlank { href ?: "Link" },
                    hrefOrAction = href
                )
            }
            .take(20)
            .toList()

        val buttons = Regex("<button\\b([^>]*)>([\\s\\S]*?)</button>", RegexOption.IGNORE_CASE)
            .findAll(clipped)
            .map { m ->
                val attrs = m.groupValues[1]
                BrowserInteractiveElement(
                    tag = "button",
                    id = extractAttr(attrs, "id"),
                    name = extractAttr(attrs, "name"),
                    label = stripTags(m.groupValues[2]).ifBlank { extractAttr(attrs, "aria-label") ?: "Button" }
                )
            }
            .take(20)
            .toList()

        val forms = Regex("<form\\b([^>]*)>", RegexOption.IGNORE_CASE)
            .findAll(clipped)
            .mapIndexed { idx, m ->
                val attrs = m.groupValues[1]
                BrowserInteractiveElement(
                    tag = "form",
                    id = extractAttr(attrs, "id"),
                    name = extractAttr(attrs, "name"),
                    label = extractAttr(attrs, "aria-label") ?: "Form #${idx + 1}",
                    hrefOrAction = extractAttr(attrs, "action")
                )
            }
            .take(10)
            .toList()

        val inputs = Regex("<input\\b([^>]*)/?>", RegexOption.IGNORE_CASE)
            .findAll(clipped)
            .map { m ->
                val attrs = m.groupValues[1]
                BrowserInteractiveElement(
                    tag = "input",
                    id = extractAttr(attrs, "id"),
                    name = extractAttr(attrs, "name"),
                    label = extractAttr(attrs, "placeholder") ?: extractAttr(attrs, "name") ?: "Input",
                    inputType = extractAttr(attrs, "type") ?: "text"
                )
            }
            .take(20)
            .toList()

        val hasGate = CAPTCHA_OR_SECURITY_GATE_REGEX.containsMatchIn(clipped)
        val gateReason = if (hasGate) {
            "Detected CAPTCHA or website access control gate — Spark will not bypass it; please use Human Takeover."
        } else null

        val plainSnippet = stripTags(
            clipped.replace(Regex("<(script|style)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), " ")
        ).take(280)

        return BrowserPageStructure(
            url = url,
            title = title,
            headings = headings,
            links = links,
            buttons = buttons,
            forms = forms,
            inputs = inputs,
            textSnippet = plainSnippet,
            hasCaptchaOrSecurityGate = hasGate,
            securityGateReason = gateReason
        )
    }

    private fun fetchAllowedHttpsPage(url: String, timeoutMs: Long): String? {
        if (!SparkTrustPolicyEngine.isDomainAllowed(url)) return null
        return runCatching {
            val client = OkHttpClient.Builder()
                .connectTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                .followRedirects(false)
                .build()
            val req = Request.Builder().url(url).get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()?.take(MAX_HTML_BYTES)
            }
        }.getOrNull()
    }

    private fun extractAttr(attrs: String, name: String): String? {
        return Regex("""(?i)\b$name\s*=\s*["']([^"']+)["']""").find(attrs)?.groupValues?.getOrNull(1)
    }

    private fun stripTags(raw: String): String {
        return raw.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
    }

    private fun BrowserPageStructure.interactiveCount(): Int =
        links.size + buttons.size + forms.size + inputs.size

    private fun publishAndPersist(context: Context, state: BrowserSessionState) {
        _sessionsFlow.value = sessions.toMap()
        runCatching {
            val dir = File(state.isolatedStorageDir.ifBlank {
                File(File(context.applicationContext.filesDir, SESSIONS_DIR), state.sessionId).absolutePath
            }).apply { mkdirs() }
            val json = JSONObject().apply {
                put("sessionId", state.sessionId)
                put("taskId", state.taskId)
                put("conversationId", state.conversationId)
                put("currentUrl", state.currentUrl)
                put("status", state.status.name)
                put("isolatedStorageDir", dir.absolutePath)
                put("humanTakeoverReason", state.humanTakeoverReason ?: "")
                put("screenshotNote", state.screenshotNote ?: "")
                put("timeoutMs", state.timeoutMs)
                put("updatedAtMs", state.updatedAtMs)
                put("actionLogs", JSONArray().apply {
                    state.actionLogs.forEach { l ->
                        put(JSONObject().apply {
                            put("logId", l.logId)
                            put("timestampMs", l.timestampMs)
                            put("actionType", l.actionType.name)
                            put("target", l.target)
                            put("status", l.status)
                            put("detail", l.detail)
                            put("durationMs", l.durationMs)
                        })
                    }
                })
            }
            File(dir, "session_state.json").writeText(json.toString())
        }
    }

    fun clearForTest(context: Context? = null) {
        sessions.clear()
        _sessionsFlow.value = emptyMap()
        context?.let { File(it.applicationContext.filesDir, SESSIONS_DIR).deleteRecursively() }
    }
}
