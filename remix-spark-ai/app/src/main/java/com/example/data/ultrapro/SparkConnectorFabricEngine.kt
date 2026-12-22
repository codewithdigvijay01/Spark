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

enum class ConnectorProtocol(val label: String) {
    OAUTH2("OAuth 2.0"),
    REST_API("REST API"),
    MCP("MCP Tool Server"),
    OPENAPI("OpenAPI Schema")
}

enum class ConnectorHealthStatus(val label: String) {
    HEALTHY("Healthy"),
    DEGRADED("Degraded"),
    UNVERIFIED("Unverified"),
    DISABLED("Disabled")
}

data class ConnectorToolDescriptor(
    val toolId: String,
    val name: String,
    val description: String,
    val httpMethod: String = "GET",
    val pathOrAction: String = "/",
    val requiredScopes: List<String> = emptyList(),
    val isSensitiveOrMutating: Boolean = httpMethod.uppercase() != "GET"
)

data class SparkConnectorDefinition(
    val connectorId: String = "conn_${UUID.randomUUID().toString().take(8)}",
    val name: String,
    val protocol: ConnectorProtocol,
    val baseUrl: String,
    val version: String = "1.0.0",
    val minSparkVersion: String = "1.0.0",
    val secretReferenceKey: String? = null, // Name of secret in AI Studio Secrets / Vault — NEVER raw secret!
    val grantedScopes: List<String> = emptyList(),
    val tools: List<ConnectorToolDescriptor> = emptyList(),
    val health: ConnectorHealthStatus = ConnectorHealthStatus.UNVERIFIED,
    val lastHealthCheckMs: Long = 0L,
    val enabled: Boolean = true
)

data class ConnectorExecutionLog(
    val logId: String = UUID.randomUUID().toString(),
    val timestampMs: Long = System.currentTimeMillis(),
    val connectorId: String,
    val toolId: String,
    val status: String,
    val detail: String
)

data class ConnectorInvocationResult(
    val executed: Boolean,
    val requiresApproval: Boolean,
    val policyDecision: PolicyValidationDecision,
    val outputSummary: String
)

/**
 * MODULE 9 (P9) — Spark Connector Fabric.
 * Modular external integration registry for OAuth, REST API, MCP, and OpenAPI 3.x schema imports.
 * Enforces least-privilege scopes, secret-reference hygiene (rejects raw credentials), version
 * compatibility checks, health tracking, and Trust & Policy approval gates. Never auto-executes
 * all available connectors.
 */
object SparkConnectorFabricEngine {

    const val CURRENT_SPARK_PLATFORM_VERSION = "2.0.0"
    private const val STORE_FILE = "spark_connector_fabric.json"

    private val connectors = ConcurrentHashMap<String, SparkConnectorDefinition>()
    private val logs = mutableListOf<ConnectorExecutionLog>()

    private val _connectorsFlow = MutableStateFlow<List<SparkConnectorDefinition>>(emptyList())
    val connectorsFlow: StateFlow<List<SparkConnectorDefinition>> = _connectorsFlow.asStateFlow()

    private val _logsFlow = MutableStateFlow<List<ConnectorExecutionLog>>(emptyList())
    val logsFlow: StateFlow<List<ConnectorExecutionLog>> = _logsFlow.asStateFlow()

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
                        val o = arr.optJSONObject(i) ?: continue
                        parseConnectorJson(o)?.let { connectors[it.connectorId] = it }
                    }
                    publishFlowsLocked()
                }
            }
            loaded = true
        }
    }

    fun registerConnector(
        context: Context?,
        definition: SparkConnectorDefinition
    ): Result<SparkConnectorDefinition> {
        ensureLoaded(context)
        val host = SparkTrustPolicyEngine.extractNormalizedHost(definition.baseUrl)
            ?: return Result.failure(IllegalArgumentException("Connector baseUrl must be a valid http/https URL."))
        if (!SparkTrustPolicyEngine.isSafePublicOrSandboxDomain(host)) {
            return Result.failure(SecurityException("Blocked private, loopback, or metadata connector host: $host"))
        }
        // Reject raw API keys/tokens passed into secretReferenceKey (only env/secret identifier names allowed)
        if (!definition.secretReferenceKey.isNullOrBlank()) {
            val key = definition.secretReferenceKey.trim()
            if (!Regex("^[A-Z][A-Z0-9_]{2,63}$").matches(key)) {
                return Result.failure(
                    SecurityException("secretReferenceKey must be an environment/vault key name (e.g. GITHUB_TOKEN), never a raw secret.")
                )
            }
        }
        if (!isVersionCompatible(definition.minSparkVersion, CURRENT_SPARK_PLATFORM_VERSION)) {
            return Result.failure(
                IllegalStateException("Connector requires Spark >= ${definition.minSparkVersion}, current is $CURRENT_SPARK_PLATFORM_VERSION.")
            )
        }

        connectors[definition.connectorId] = definition
        publishAndPersist(context)
        return Result.success(definition)
    }

    /**
     * Parses an OpenAPI 3.x JSON document and registers its endpoints as least-privilege tools.
     */
    fun importOpenApiSchema(
        context: Context?,
        openApiJson: String,
        secretReferenceKey: String? = null
    ): Result<SparkConnectorDefinition> {
        return runCatching {
            val root = JSONObject(openApiJson)
            val info = root.optJSONObject("info") ?: JSONObject()
            val title = info.optString("title", "Imported OpenAPI Connector").ifBlank { "Imported OpenAPI Connector" }
            val version = info.optString("version", "1.0.0").ifBlank { "1.0.0" }
            val servers = root.optJSONArray("servers")
            val baseUrl = servers?.optJSONObject(0)?.optString("url")
                ?.takeIf { it.isNotBlank() }
                ?: error("OpenAPI schema must include at least one servers[0].url")

            val pathsObj = root.optJSONObject("paths") ?: JSONObject()
            val tools = mutableListOf<ConnectorToolDescriptor>()
            pathsObj.keys().forEach { path ->
                val pathItem = pathsObj.optJSONObject(path) ?: return@forEach
                listOf("get", "post", "put", "patch", "delete").forEach { method ->
                    val op = pathItem.optJSONObject(method) ?: return@forEach
                    val opId = op.optString("operationId")
                        .ifBlank { "${method}_${path.replace(Regex("[^a-zA-Z0-9]+"), "_").trim('_')}" }
                    val summary = op.optString("summary", op.optString("description", "${method.uppercase()} $path"))
                    val isMutating = method != "get"
                    tools += ConnectorToolDescriptor(
                        toolId = opId,
                        name = opId,
                        description = summary,
                        httpMethod = method.uppercase(),
                        pathOrAction = path,
                        requiredScopes = listOf(if (isMutating) "api:write" else "api:read"),
                        isSensitiveOrMutating = isMutating
                    )
                }
            }

            val def = SparkConnectorDefinition(
                name = title,
                protocol = ConnectorProtocol.OPENAPI,
                baseUrl = baseUrl,
                version = version,
                secretReferenceKey = secretReferenceKey,
                grantedScopes = listOf("api:read"),
                tools = tools,
                health = ConnectorHealthStatus.HEALTHY,
                lastHealthCheckMs = System.currentTimeMillis()
            )
            registerConnector(context, def).getOrThrow()
        }
    }

    fun checkConnectorHealth(context: Context?, connectorId: String): ConnectorHealthStatus {
        ensureLoaded(context)
        val existing = connectors[connectorId] ?: return ConnectorHealthStatus.DISABLED
        val status = when {
            !existing.enabled -> ConnectorHealthStatus.DISABLED
            !isVersionCompatible(existing.minSparkVersion, CURRENT_SPARK_PLATFORM_VERSION) -> ConnectorHealthStatus.DEGRADED
            SparkTrustPolicyEngine.extractNormalizedHost(existing.baseUrl) == null -> ConnectorHealthStatus.DEGRADED
            existing.tools.isEmpty() -> ConnectorHealthStatus.UNVERIFIED
            else -> ConnectorHealthStatus.HEALTHY
        }
        connectors[connectorId] = existing.copy(
            health = status,
            lastHealthCheckMs = System.currentTimeMillis()
        )
        publishAndPersist(context)
        return status
    }

    /**
     * Discovers ONLY relevant enabled connector tools matching a prompt — never auto-executes all connectors.
     */
    fun discoverRelevantToolsForPrompt(prompt: String): List<Pair<SparkConnectorDefinition, ConnectorToolDescriptor>> {
        val lower = prompt.lowercase()
        val matches = mutableListOf<Pair<SparkConnectorDefinition, ConnectorToolDescriptor>>()
        connectors.values
            .filter { it.enabled && it.health != ConnectorHealthStatus.DISABLED }
            .forEach { conn ->
                conn.tools.forEach { tool ->
                    val hit = lower.contains(conn.name.lowercase()) ||
                        lower.contains(tool.name.lowercase()) ||
                        tool.description.lowercase().split(Regex("[^a-z0-9]+"))
                            .any { it.length >= 4 && lower.contains(it) }
                    if (hit) {
                        matches += conn to tool
                    }
                }
            }
        return matches.take(5)
    }

    /**
     * Validates least-privilege scopes & Trust & Policy before executing any connector tool.
     * Mutating/sensitive tools always require explicit user approval.
     */
    fun invokeTool(
        context: Context?,
        connectorId: String,
        toolId: String,
        parametersSummary: String = ""
    ): ConnectorInvocationResult {
        ensureLoaded(context)
        val conn = connectors[connectorId]
        val tool = conn?.tools?.firstOrNull { it.toolId == toolId }
        if (conn == null || tool == null || !conn.enabled) {
            val denied = SparkTrustPolicyEngine.validate(
                context = context,
                request = PolicyValidationRequest(
                    toolId = "connector:$connectorId:$toolId",
                    actionSummary = "Unavailable connector tool",
                    risk = PolicyOperationRisk.EXTERNAL_NETWORK_ACTION
                )
            )
            return ConnectorInvocationResult(
                executed = false,
                requiresApproval = false,
                policyDecision = denied.copy(status = PolicyDecisionStatus.DENIED, reason = "Connector or tool not enabled."),
                outputSummary = "Connector tool is unavailable or disabled."
            )
        }

        val missingScopes = tool.requiredScopes.filterNot { it in conn.grantedScopes }
        val risk = when {
            tool.isSensitiveOrMutating || missingScopes.isNotEmpty() -> PolicyOperationRisk.EXTERNAL_NETWORK_ACTION
            else -> PolicyOperationRisk.SAFE_READ
        }

        val decision = SparkTrustPolicyEngine.validate(
            context = context,
            request = PolicyValidationRequest(
                toolId = "connector:${conn.connectorId}:${tool.toolId}",
                domain = conn.baseUrl,
                actionSummary = "${tool.httpMethod} ${tool.pathOrAction} (${SparkTrustPolicyEngine.redactSensitive(parametersSummary)})",
                risk = risk
            )
        )

        if (decision.status != PolicyDecisionStatus.ALLOWED) {
            appendLog(
                connectorId = conn.connectorId,
                toolId = tool.toolId,
                status = decision.status.name.lowercase(),
                detail = decision.reason
            )
            return ConnectorInvocationResult(
                executed = false,
                requiresApproval = decision.status == PolicyDecisionStatus.REQUIRES_APPROVAL,
                policyDecision = decision,
                outputSummary = decision.reason
            )
        }

        val summary = "Prepared authorized ${conn.protocol.label} call: ${tool.httpMethod} ${conn.baseUrl.trimEnd('/')}${tool.pathOrAction}" +
            (conn.secretReferenceKey?.let { " (auth via secret ref `$it`)" } ?: "")
        appendLog(
            connectorId = conn.connectorId,
            toolId = tool.toolId,
            status = "authorized",
            detail = summary
        )
        return ConnectorInvocationResult(
            executed = true,
            requiresApproval = false,
            policyDecision = decision,
            outputSummary = summary
        )
    }

    fun isVersionCompatible(minRequired: String, current: String): Boolean {
        val reqParts = minRequired.split(".").map { it.toIntOrNull() ?: 0 }
        val curParts = current.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(reqParts.size, curParts.size)) {
            val r = reqParts.getOrElse(i) { 0 }
            val c = curParts.getOrElse(i) { 0 }
            if (c > r) return true
            if (c < r) return false
        }
        return true
    }

    fun listConnectors(): List<SparkConnectorDefinition> = connectors.values.sortedBy { it.name.lowercase() }

    private fun appendLog(connectorId: String, toolId: String, status: String, detail: String) {
        synchronized(this) {
            logs += ConnectorExecutionLog(
                connectorId = connectorId,
                toolId = toolId,
                status = status,
                detail = SparkTrustPolicyEngine.redactSensitive(detail)
            )
            if (logs.size > 200) logs.removeAt(0)
            _logsFlow.value = logs.toList().reversed()
        }
    }

    private fun parseConnectorJson(o: JSONObject): SparkConnectorDefinition? {
        val name = o.optString("name").trim()
        val baseUrl = o.optString("baseUrl").trim()
        if (name.isBlank() || baseUrl.isBlank()) return null
        val scopesArr = o.optJSONArray("grantedScopes") ?: JSONArray()
        val scopes = List(scopesArr.length()) { scopesArr.optString(it) }.filter { it.isNotBlank() }
        val toolsArr = o.optJSONArray("tools") ?: JSONArray()
        val tools = mutableListOf<ConnectorToolDescriptor>()
        for (i in 0 until toolsArr.length()) {
            val t = toolsArr.optJSONObject(i) ?: continue
            val reqArr = t.optJSONArray("requiredScopes") ?: JSONArray()
            tools += ConnectorToolDescriptor(
                toolId = t.optString("toolId"),
                name = t.optString("name"),
                description = t.optString("description"),
                httpMethod = t.optString("httpMethod", "GET"),
                pathOrAction = t.optString("pathOrAction", "/"),
                requiredScopes = List(reqArr.length()) { reqArr.optString(it) }.filter { it.isNotBlank() },
                isSensitiveOrMutating = t.optBoolean("isSensitiveOrMutating", false)
            )
        }
        return SparkConnectorDefinition(
            connectorId = o.optString("connectorId"),
            name = name,
            protocol = runCatching { ConnectorProtocol.valueOf(o.optString("protocol")) }
                .getOrDefault(ConnectorProtocol.REST_API),
            baseUrl = baseUrl,
            version = o.optString("version", "1.0.0"),
            minSparkVersion = o.optString("minSparkVersion", "1.0.0"),
            secretReferenceKey = o.optString("secretReferenceKey").takeIf { it.isNotBlank() },
            grantedScopes = scopes,
            tools = tools,
            health = runCatching { ConnectorHealthStatus.valueOf(o.optString("health")) }
                .getOrDefault(ConnectorHealthStatus.UNVERIFIED),
            lastHealthCheckMs = o.optLong("lastHealthCheckMs"),
            enabled = o.optBoolean("enabled", true)
        )
    }

    private fun publishFlowsLocked() {
        _connectorsFlow.value = listConnectors()
        _logsFlow.value = logs.toList().reversed()
    }

    private fun publishAndPersist(context: Context?) {
        synchronized(this) { publishFlowsLocked() }
        if (context == null) return
        runCatching {
            val arr = JSONArray()
            connectors.values.forEach { c ->
                arr.put(JSONObject().apply {
                    put("connectorId", c.connectorId)
                    put("name", c.name)
                    put("protocol", c.protocol.name)
                    put("baseUrl", c.baseUrl)
                    put("version", c.version)
                    put("minSparkVersion", c.minSparkVersion)
                    put("secretReferenceKey", c.secretReferenceKey ?: "")
                    put("grantedScopes", JSONArray().apply { c.grantedScopes.forEach { put(it) } })
                    put("health", c.health.name)
                    put("lastHealthCheckMs", c.lastHealthCheckMs)
                    put("enabled", c.enabled)
                    put("tools", JSONArray().apply {
                        c.tools.forEach { t ->
                            put(JSONObject().apply {
                                put("toolId", t.toolId)
                                put("name", t.name)
                                put("description", t.description)
                                put("httpMethod", t.httpMethod)
                                put("pathOrAction", t.pathOrAction)
                                put("isSensitiveOrMutating", t.isSensitiveOrMutating)
                                put("requiredScopes", JSONArray().apply { t.requiredScopes.forEach { put(it) } })
                            })
                        }
                    })
                })
            }
            File(context.applicationContext.filesDir, STORE_FILE).writeText(arr.toString())
        }
    }

    fun clearForTest(context: Context? = null) {
        synchronized(this) {
            connectors.clear()
            logs.clear()
            loaded = true
            publishFlowsLocked()
        }
        context?.let { File(it.applicationContext.filesDir, STORE_FILE).delete() }
    }
}
