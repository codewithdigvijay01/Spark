package com.example.data.ultrapro

import android.content.Context
import com.example.data.coding.CodingLogRedactor
import com.example.data.coding.CodingProjectZipManager
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class PolicyScopeLevel {
    USER,
    PROJECT,
    FILE,
    DOMAIN,
    TOOL
}

enum class PolicyOperationRisk(val requiresExplicitConfirmation: Boolean) {
    SAFE_READ(false),
    PROJECT_WRITE(false),
    RUNTIME_OR_PACKAGE_INSTALL(true),
    EXTERNAL_NETWORK_ACTION(true),
    DESTRUCTIVE_OPERATION(true),
    EXTERNAL_PUBLICATION(true),
    PERMISSION_ESCALATION(true),
    SENSITIVE_DATA_TRANSFER(true)
}

enum class PolicyDecisionStatus {
    ALLOWED,
    REQUIRES_APPROVAL,
    DENIED
}

data class PolicyPermissionGrant(
    val grantId: String = UUID.randomUUID().toString(),
    val userId: String,
    val scopeLevel: PolicyScopeLevel,
    val resourceTarget: String,
    val toolScope: String,
    val grantedAtMs: Long = System.currentTimeMillis(),
    val expiresAtMs: Long? = null, // null = persistent until revoked
    val revoked: Boolean = false,
    val revokedAtMs: Long? = null,
    val reason: String = ""
) {
    fun isActiveAt(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (revoked) return false
        if (expiresAtMs != null && nowMs >= expiresAtMs) return false
        return true
    }
}

data class PolicyValidationRequest(
    val userId: String = "local_user",
    val projectId: String? = null,
    val filePath: String? = null,
    val domain: String? = null,
    val toolId: String,
    val actionSummary: String,
    val risk: PolicyOperationRisk = PolicyOperationRisk.SAFE_READ,
    val isTemporarySessionOnly: Boolean = false
)

data class PolicyValidationDecision(
    val status: PolicyDecisionStatus,
    val reason: String,
    val matchedGrantId: String? = null,
    val requiresAdditionalConfirmation: Boolean = false,
    val blockedReasonCode: String? = null,
    val auditEventId: String
)

data class PolicyAuditRecord(
    val eventId: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val userId: String,
    val projectId: String? = null,
    val toolId: String,
    val resourceTarget: String,
    val risk: PolicyOperationRisk,
    val decision: PolicyDecisionStatus,
    val detail: String
)

/**
 * MODULE 10 (P0) — Spark Trust & Policy Engine.
 * Centralized least-privilege authorization layer: every tool execution passes through policy
 * validation, domain allowlists, scoped grants with expiry/revocation, secret redaction, and
 * durable audit logging. Never assumes access to one resource grants access to all user data.
 */
object SparkTrustPolicyEngine {

    private const val STORE_FILE = "spark_trust_policy_state.json"
    private const val MAX_AUDIT_RECORDS = 500

    private val grantsMap = ConcurrentHashMap<String, PolicyPermissionGrant>()
    private val domainAllowlist = ConcurrentHashMap.newKeySet<String>().apply {
        add("local-preview")
        add("developer.android.com")
        add("kotlinlang.org")
        add("docs.python.org")
        add("react.dev")
        add("developer.mozilla.org")
        add("docs.flutter.dev")
        add("gradle.org")
    }
    private val auditHistory = ArrayList<PolicyAuditRecord>()

    private val _grantsFlow = MutableStateFlow<List<PolicyPermissionGrant>>(emptyList())
    val grantsFlow: StateFlow<List<PolicyPermissionGrant>> = _grantsFlow.asStateFlow()

    private val _auditFlow = MutableStateFlow<List<PolicyAuditRecord>>(emptyList())
    val auditFlow: StateFlow<List<PolicyAuditRecord>> = _auditFlow.asStateFlow()

    @Volatile
    private var loadedFromDisk = false

    fun ensureLoaded(context: Context?) {
        if (loadedFromDisk || context == null) return
        synchronized(this) {
            if (loadedFromDisk) return
            val file = File(context.applicationContext.filesDir, STORE_FILE)
            if (file.exists()) {
                runCatching {
                    val root = JSONObject(file.readText())
                    val gArr = root.optJSONArray("grants") ?: JSONArray()
                    for (i in 0 until gArr.length()) {
                        val o = gArr.optJSONObject(i) ?: continue
                        val grant = PolicyPermissionGrant(
                            grantId = o.optString("grantId"),
                            userId = o.optString("userId", "local_user"),
                            scopeLevel = runCatching { PolicyScopeLevel.valueOf(o.optString("scopeLevel")) }
                                .getOrDefault(PolicyScopeLevel.TOOL),
                            resourceTarget = o.optString("resourceTarget"),
                            toolScope = o.optString("toolScope"),
                            grantedAtMs = o.optLong("grantedAtMs"),
                            expiresAtMs = if (o.has("expiresAtMs") && !o.isNull("expiresAtMs")) o.optLong("expiresAtMs") else null,
                            revoked = o.optBoolean("revoked", false),
                            revokedAtMs = if (o.has("revokedAtMs") && !o.isNull("revokedAtMs")) o.optLong("revokedAtMs") else null,
                            reason = o.optString("reason")
                        )
                        if (grant.grantId.isNotBlank()) {
                            grantsMap[grant.grantId] = grant
                        }
                    }
                    val dArr = root.optJSONArray("domains") ?: JSONArray()
                    for (i in 0 until dArr.length()) {
                        val d = dArr.optString(i).trim().lowercase()
                        if (d.isNotBlank() && isSafePublicOrSandboxDomain(d)) {
                            domainAllowlist.add(d)
                        }
                    }
                    val aArr = root.optJSONArray("audit") ?: JSONArray()
                    for (i in 0 until aArr.length()) {
                        val o = aArr.optJSONObject(i) ?: continue
                        auditHistory += PolicyAuditRecord(
                            eventId = o.optString("eventId"),
                            timestampMs = o.optLong("timestampMs"),
                            userId = o.optString("userId"),
                            projectId = o.optString("projectId").takeIf { it.isNotBlank() },
                            toolId = o.optString("toolId"),
                            resourceTarget = o.optString("resourceTarget"),
                            risk = runCatching { PolicyOperationRisk.valueOf(o.optString("risk")) }
                                .getOrDefault(PolicyOperationRisk.SAFE_READ),
                            decision = runCatching { PolicyDecisionStatus.valueOf(o.optString("decision")) }
                                .getOrDefault(PolicyDecisionStatus.DENIED),
                            detail = o.optString("detail")
                        )
                    }
                    publishFlowsLocked()
                }
            }
            loadedFromDisk = true
        }
    }

    fun allowDomain(context: Context?, rawDomainOrUrl: String): Result<String> {
        val host = extractNormalizedHost(rawDomainOrUrl)
            ?: return Result.failure(IllegalArgumentException("Invalid domain or URL"))
        if (!isSafePublicOrSandboxDomain(host)) {
            return Result.failure(SecurityException("Blocked private, loopback, or metadata host: $host"))
        }
        domainAllowlist.add(host)
        persist(context)
        return Result.success(host)
    }

    fun revokeDomain(context: Context?, rawDomainOrUrl: String): Boolean {
        val host = extractNormalizedHost(rawDomainOrUrl) ?: return false
        val removed = domainAllowlist.remove(host)
        if (removed) persist(context)
        return removed
    }

    fun getAllowedDomains(): Set<String> = domainAllowlist.toSet()

    fun isDomainAllowed(rawDomainOrUrl: String): Boolean {
        val host = extractNormalizedHost(rawDomainOrUrl) ?: return false
        if (!isSafePublicOrSandboxDomain(host)) return false
        return domainAllowlist.any { allowed ->
            host == allowed || host.endsWith(".$allowed")
        }
    }

    fun grantPermission(
        context: Context?,
        userId: String = "local_user",
        scopeLevel: PolicyScopeLevel,
        resourceTarget: String,
        toolScope: String,
        ttlMs: Long? = null,
        reason: String = "Explicit user approval"
    ): PolicyPermissionGrant {
        ensureLoaded(context)
        val now = System.currentTimeMillis()
        val normalizedTarget = normalizeResourceTarget(scopeLevel, resourceTarget)
        val grant = PolicyPermissionGrant(
            userId = userId,
            scopeLevel = scopeLevel,
            resourceTarget = normalizedTarget,
            toolScope = toolScope.trim().lowercase(),
            grantedAtMs = now,
            expiresAtMs = ttlMs?.let { now + it.coerceAtLeast(1_000L) },
            reason = redactSensitive(reason)
        )
        synchronized(this) {
            grantsMap[grant.grantId] = grant
            recordAuditLocked(
                PolicyAuditRecord(
                    userId = userId,
                    projectId = if (scopeLevel == PolicyScopeLevel.PROJECT) normalizedTarget else null,
                    toolId = grant.toolScope,
                    resourceTarget = normalizedTarget,
                    risk = PolicyOperationRisk.PERMISSION_ESCALATION,
                    decision = PolicyDecisionStatus.ALLOWED,
                    detail = "Granted ${scopeLevel.name} scope for '$normalizedTarget'${ttlMs?.let { " (TTL ${it / 1000}s)" } ?: ""}"
                )
            )
            publishFlowsLocked()
        }
        persist(context)
        return grant
    }

    fun revokeGrant(context: Context?, grantId: String, reason: String = "Revoked by user"): Boolean {
        ensureLoaded(context)
        val existing = grantsMap[grantId] ?: return false
        val updated = existing.copy(revoked = true, revokedAtMs = System.currentTimeMillis())
        synchronized(this) {
            grantsMap[grantId] = updated
            recordAuditLocked(
                PolicyAuditRecord(
                    userId = existing.userId,
                    projectId = if (existing.scopeLevel == PolicyScopeLevel.PROJECT) existing.resourceTarget else null,
                    toolId = existing.toolScope,
                    resourceTarget = existing.resourceTarget,
                    risk = PolicyOperationRisk.PERMISSION_ESCALATION,
                    decision = PolicyDecisionStatus.DENIED,
                    detail = "Revoked grant $grantId: ${redactSensitive(reason)}"
                )
            )
            publishFlowsLocked()
        }
        persist(context)
        return true
    }

    /**
     * Central policy gate called before EVERY tool or module action.
     * Enforces:
     * 1. Path confinement & secret-file exclusion on file targets.
     * 2. SSRF / scheme / domain allowlist checks on web targets.
     * 3. Scoped least-privilege grants (a grant for Project A never authorizes Project B).
     * 4. Mandatory explicit confirmation for destructive, external-publication, escalation, or
     *    sensitive-transfer actions.
     */
    fun validate(
        context: Context?,
        request: PolicyValidationRequest,
        nowMs: Long = System.currentTimeMillis()
    ): PolicyValidationDecision {
        ensureLoaded(context)
        val sanitizedSummary = redactSensitive(request.actionSummary)
        val normalizedTool = request.toolId.trim().lowercase()

        // 1. File path safety & secret-file guard
        if (!request.filePath.isNullOrBlank()) {
            val normalizedPath = runCatching {
                CodingProjectZipManager.validateAndNormalizeEntryPath(request.filePath)
            }.getOrNull()
            if (normalizedPath == null) {
                return finishDecision(
                    context = context,
                    request = request,
                    resourceTarget = request.filePath,
                    status = PolicyDecisionStatus.DENIED,
                    reason = "Blocked unsafe file path outside project workspace boundary.",
                    blockedReasonCode = "PATH_TRAVERSAL_BLOCKED"
                )
            }
            if (CodingProjectZipManager.isExcludedSecretOrTempPath(normalizedPath)) {
                return finishDecision(
                    context = context,
                    request = request,
                    resourceTarget = normalizedPath,
                    status = PolicyDecisionStatus.DENIED,
                    reason = "Access to protected secret/credential file '$normalizedPath' is blocked by Trust & Policy.",
                    blockedReasonCode = "SECRET_FILE_PROTECTED"
                )
            }
        }

        // 2. Domain / URL SSRF & allowlist check
        if (!request.domain.isNullOrBlank()) {
            val rawUrl = request.domain.trim()
            if (rawUrl.startsWith("javascript:", true) ||
                rawUrl.startsWith("file:", true) ||
                rawUrl.startsWith("data:", true)
            ) {
                return finishDecision(
                    context = context,
                    request = request,
                    resourceTarget = rawUrl,
                    status = PolicyDecisionStatus.DENIED,
                    reason = "Blocked unsafe URI scheme in browser/network request.",
                    blockedReasonCode = "UNSAFE_URI_SCHEME"
                )
            }
            val host = extractNormalizedHost(rawUrl)
            if (host == null || !isSafePublicOrSandboxDomain(host)) {
                return finishDecision(
                    context = context,
                    request = request,
                    resourceTarget = rawUrl,
                    status = PolicyDecisionStatus.DENIED,
                    reason = "Blocked private, loopback, or metadata host (${host ?: rawUrl}).",
                    blockedReasonCode = "SSRF_HOST_BLOCKED"
                )
            }
            if (!isDomainAllowed(host)) {
                val matchedDomainGrant = findMatchingGrant(
                    userId = request.userId,
                    scopeLevel = PolicyScopeLevel.DOMAIN,
                    resourceTarget = host,
                    toolScope = normalizedTool,
                    nowMs = nowMs
                )
                if (matchedDomainGrant == null) {
                    return finishDecision(
                        context = context,
                        request = request,
                        resourceTarget = host,
                        status = PolicyDecisionStatus.REQUIRES_APPROVAL,
                        reason = "Domain '$host' is not on the allowlist. Explicit approval required before access.",
                        requiresAdditionalConfirmation = true,
                        blockedReasonCode = "DOMAIN_APPROVAL_REQUIRED"
                    )
                }
            }
        }

        // 3. Safe read / workspace-local project write within project boundary
        if (request.risk == PolicyOperationRisk.SAFE_READ) {
            return finishDecision(
                context = context,
                request = request,
                resourceTarget = request.filePath ?: request.projectId ?: request.domain ?: normalizedTool,
                status = PolicyDecisionStatus.ALLOWED,
                reason = "Read-only scoped action approved: $sanitizedSummary"
            )
        }

        if (request.risk == PolicyOperationRisk.PROJECT_WRITE && !request.projectId.isNullOrBlank()) {
            return finishDecision(
                context = context,
                request = request,
                resourceTarget = request.filePath ?: request.projectId,
                status = PolicyDecisionStatus.ALLOWED,
                reason = "Workspace-confined write approved for project ${request.projectId}"
            )
        }

        // 4. High-risk / external / destructive / sensitive actions require exact least-privilege grant
        val target = when {
            !request.filePath.isNullOrBlank() -> request.filePath
            !request.domain.isNullOrBlank() -> extractNormalizedHost(request.domain) ?: request.domain
            !request.projectId.isNullOrBlank() -> request.projectId
            else -> normalizedTool
        }
        val expectedScope = when {
            !request.filePath.isNullOrBlank() -> PolicyScopeLevel.FILE
            !request.domain.isNullOrBlank() -> PolicyScopeLevel.DOMAIN
            !request.projectId.isNullOrBlank() -> PolicyScopeLevel.PROJECT
            else -> PolicyScopeLevel.TOOL
        }

        val matchingGrant = findMatchingGrant(
            userId = request.userId,
            scopeLevel = expectedScope,
            resourceTarget = target,
            toolScope = normalizedTool,
            nowMs = nowMs
        ) ?: findMatchingGrant(
            userId = request.userId,
            scopeLevel = PolicyScopeLevel.TOOL,
            resourceTarget = target,
            toolScope = normalizedTool,
            nowMs = nowMs
        )

        if (matchingGrant != null) {
            return finishDecision(
                context = context,
                request = request,
                resourceTarget = target,
                status = PolicyDecisionStatus.ALLOWED,
                reason = "Authorized by active ${matchingGrant.scopeLevel.name} grant (${matchingGrant.grantId.take(8)}).",
                matchedGrantId = matchingGrant.grantId
            )
        }

        val needsExtraConfirm = request.risk in setOf(
            PolicyOperationRisk.DESTRUCTIVE_OPERATION,
            PolicyOperationRisk.EXTERNAL_PUBLICATION,
            PolicyOperationRisk.PERMISSION_ESCALATION,
            PolicyOperationRisk.SENSITIVE_DATA_TRANSFER,
            PolicyOperationRisk.EXTERNAL_NETWORK_ACTION,
            PolicyOperationRisk.RUNTIME_OR_PACKAGE_INSTALL
        )

        return finishDecision(
            context = context,
            request = request,
            resourceTarget = target,
            status = PolicyDecisionStatus.REQUIRES_APPROVAL,
            reason = "Explicit user approval required for ${request.risk.name.lowercase().replace('_', ' ')}: $sanitizedSummary",
            requiresAdditionalConfirmation = needsExtraConfirm,
            blockedReasonCode = "EXPLICIT_APPROVAL_REQUIRED"
        )
    }

    fun redactSensitive(text: String): String {
        val base = CodingLogRedactor.redact(text)
        return base
            .replace(Regex("(?i)(bearer\\s+)[A-Za-z0-9._~+/=-]{12,}"), "$1[REDACTED]")
            .replace(Regex("(?i)(password|passwd|secret|client_secret|refresh_token|access_token)\\s*[:=]\\s*[^\\s,;\"']+"), "$1=[REDACTED]")
            .replace(Regex("\\b(ghp_[A-Za-z0-9]{16,}|sk-[A-Za-z0-9]{16,}|AIza[0-9A-Za-z_-]{20,})\\b"), "[REDACTED_CREDENTIAL]")
    }

    fun extractNormalizedHost(rawDomainOrUrl: String): String? {
        val trimmed = rawDomainOrUrl.trim()
        if (trimmed.isBlank()) return null
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        return runCatching {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase()
            if (scheme == "local-preview") return "local-preview"
            if (scheme != "http" && scheme != "https") return null
            uri.host?.lowercase()?.trimEnd('.')?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    fun isSafePublicOrSandboxDomain(host: String): Boolean {
        val lower = host.lowercase().trim()
        if (lower == "local-preview") return true
        if (lower == "localhost" || lower.endsWith(".localhost") || lower.endsWith(".local") || lower.endsWith(".internal")) {
            return false
        }
        if (lower == "169.254.169.254" || lower == "metadata.google.internal" || lower == "::1" || lower == "0.0.0.0") {
            return false
        }
        // Check literal IPv4 ranges without DNS lookup
        val ipv4Match = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(lower)
        if (ipv4Match != null) {
            val octets = (1..4).map { ipv4Match.groupValues[it].toIntOrNull() ?: 999 }
            if (octets.any { it !in 0..255 }) return false
            val (a, b, _, _) = octets
            if (a == 10 || a == 127 || a == 0) return false
            if (a == 169 && b == 254) return false
            if (a == 172 && b in 16..31) return false
            if (a == 192 && b == 168) return false
            if (a == 100 && b in 64..127) return false
            return true
        }
        // Check literal IPv6 private/loopback
        if (lower.contains(":")) {
            val addr = runCatching { InetAddress.getByName(lower) }.getOrNull() ?: return false
            if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress) {
                return false
            }
        }
        return lower.contains(".") && Regex("^[a-z0-9.-]+$").matches(lower)
    }

    private fun findMatchingGrant(
        userId: String,
        scopeLevel: PolicyScopeLevel,
        resourceTarget: String,
        toolScope: String,
        nowMs: Long
    ): PolicyPermissionGrant? {
        val normalizedTarget = normalizeResourceTarget(scopeLevel, resourceTarget)
        return grantsMap.values.firstOrNull { grant ->
            grant.userId == userId &&
                grant.scopeLevel == scopeLevel &&
                grant.isActiveAt(nowMs) &&
                (grant.toolScope == toolScope || grant.toolScope == "*") &&
                grant.resourceTarget == normalizedTarget
        }
    }

    private fun normalizeResourceTarget(scopeLevel: PolicyScopeLevel, target: String): String {
        val trimmed = target.trim()
        return when (scopeLevel) {
            PolicyScopeLevel.DOMAIN -> extractNormalizedHost(trimmed) ?: trimmed.lowercase()
            PolicyScopeLevel.FILE -> runCatching {
                CodingProjectZipManager.validateAndNormalizeEntryPath(trimmed)
            }.getOrDefault(trimmed)
            else -> trimmed
        }
    }

    private fun finishDecision(
        context: Context?,
        request: PolicyValidationRequest,
        resourceTarget: String,
        status: PolicyDecisionStatus,
        reason: String,
        matchedGrantId: String? = null,
        requiresAdditionalConfirmation: Boolean = false,
        blockedReasonCode: String? = null
    ): PolicyValidationDecision {
        val record = PolicyAuditRecord(
            userId = request.userId,
            projectId = request.projectId,
            toolId = request.toolId,
            resourceTarget = redactSensitive(resourceTarget),
            risk = request.risk,
            decision = status,
            detail = redactSensitive(reason)
        )
        synchronized(this) {
            recordAuditLocked(record)
            publishFlowsLocked()
        }
        persist(context)
        return PolicyValidationDecision(
            status = status,
            reason = record.detail,
            matchedGrantId = matchedGrantId,
            requiresAdditionalConfirmation = requiresAdditionalConfirmation,
            blockedReasonCode = blockedReasonCode,
            auditEventId = record.eventId
        )
    }

    private fun recordAuditLocked(record: PolicyAuditRecord) {
        auditHistory.add(record)
        while (auditHistory.size > MAX_AUDIT_RECORDS) {
            auditHistory.removeAt(0)
        }
    }

    private fun publishFlowsLocked() {
        _grantsFlow.value = grantsMap.values.sortedByDescending { it.grantedAtMs }
        _auditFlow.value = auditHistory.toList().reversed()
    }

    private fun persist(context: Context?) {
        if (context == null) return
        runCatching {
            val root = JSONObject().apply {
                put("grants", JSONArray().apply {
                    grantsMap.values.forEach { g ->
                        put(JSONObject().apply {
                            put("grantId", g.grantId)
                            put("userId", g.userId)
                            put("scopeLevel", g.scopeLevel.name)
                            put("resourceTarget", g.resourceTarget)
                            put("toolScope", g.toolScope)
                            put("grantedAtMs", g.grantedAtMs)
                            if (g.expiresAtMs != null) put("expiresAtMs", g.expiresAtMs)
                            put("revoked", g.revoked)
                            if (g.revokedAtMs != null) put("revokedAtMs", g.revokedAtMs)
                            put("reason", g.reason)
                        })
                    }
                })
                put("domains", JSONArray().apply { domainAllowlist.forEach { put(it) } })
                put("audit", JSONArray().apply {
                    synchronized(this@SparkTrustPolicyEngine) {
                        auditHistory.takeLast(150).forEach { a ->
                            put(JSONObject().apply {
                                put("eventId", a.eventId)
                                put("timestampMs", a.timestampMs)
                                put("userId", a.userId)
                                put("projectId", a.projectId ?: "")
                                put("toolId", a.toolId)
                                put("resourceTarget", a.resourceTarget)
                                put("risk", a.risk.name)
                                put("decision", a.decision.name)
                                put("detail", a.detail)
                            })
                        }
                    }
                })
            }
            val file = File(context.applicationContext.filesDir, STORE_FILE)
            val tmp = File(context.applicationContext.filesDir, "$STORE_FILE.tmp")
            tmp.writeText(root.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(root.toString())
                tmp.delete()
            }
        }
    }

    fun clearForTest(context: Context? = null) {
        synchronized(this) {
            grantsMap.clear()
            auditHistory.clear()
            domainAllowlist.clear()
            domainAllowlist.addAll(
                listOf(
                    "local-preview",
                    "developer.android.com",
                    "kotlinlang.org",
                    "docs.python.org",
                    "react.dev",
                    "developer.mozilla.org",
                    "docs.flutter.dev",
                    "gradle.org"
                )
            )
            loadedFromDisk = true
            publishFlowsLocked()
        }
        context?.let { File(it.applicationContext.filesDir, STORE_FILE).delete() }
    }
}
