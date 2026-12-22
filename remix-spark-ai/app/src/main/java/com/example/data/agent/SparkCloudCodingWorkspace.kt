package com.example.data.agent

import android.content.Context
import android.os.SystemClock
import com.example.data.ultrapro.SparkTrustPolicyEngine
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Authoritative 6-Phase Online Vibe Coding Timeline.
 * Phase transitions are driven strictly by real backend/orchestrator events — never simulated.
 */
enum class VibeCodingPhase(val label: String, val order: Int) {
    UNDERSTAND("Understand", 1),
    PLAN("Plan", 2),
    PREPARE("Prepare", 3),
    EXECUTE("Execute", 4),
    VERIFY("Verify", 5),
    DELIVER("Deliver", 6)
}

enum class VibeCodingPhaseStatus {
    PENDING,
    RUNNING,
    COMPLETED,
    FAILED,
    WAITING_FOR_APPROVAL,
    CANCELLED
}

data class VibeCodingPhaseRecord(
    val phase: VibeCodingPhase,
    val status: VibeCodingPhaseStatus = VibeCodingPhaseStatus.PENDING,
    val detail: String = "",
    val startedAtMonotonicMs: Long? = null,
    val finishedAtMonotonicMs: Long? = null,
    val command: String? = null,
    val exitCode: Int? = null,
    val errorMessage: String? = null
) {
    fun durationMs(nowMonotonicMs: Long = SystemClock.elapsedRealtime()): Long? {
        val start = startedAtMonotonicMs ?: return null
        val end = finishedAtMonotonicMs ?: nowMonotonicMs
        return (end - start).coerceAtLeast(0L)
    }
}

enum class CloudWorkspaceBackendStatus {
    CONFIGURED,
    UNAVAILABLE
}

data class CloudWorkspaceStatusReport(
    val status: CloudWorkspaceBackendStatus,
    val endpointHost: String? = null,
    val headline: String,
    val detail: String,
    val missingInfrastructure: List<String> = emptyList()
)

data class CloudWorkspaceCommandResult(
    val executedRemotely: Boolean,
    val backendStatus: CloudWorkspaceBackendStatus,
    val command: String,
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val previewUrl: String? = null,
    val errorMessage: String? = null,
    val durationMs: Long = 0L
)

data class CloudWorkspaceProvisionResult(
    val provisioned: Boolean,
    val backendStatus: CloudWorkspaceBackendStatus,
    val workspaceId: String? = null,
    val runtimeImage: String? = null,
    val errorMessage: String? = null
)

data class WorkspaceFileSyncPlan(
    val upsertedFiles: Map<String, String>,
    val deletedPaths: List<String>,
    val unchangedPaths: List<String>,
    val newChecksums: Map<String, String>
)

data class CloudWorkspaceFileSyncResult(
    val synced: Boolean,
    val backendStatus: CloudWorkspaceBackendStatus,
    val uploadedCount: Int = 0,
    val deletedCount: Int = 0,
    val unchangedCount: Int = 0,
    val checksums: Map<String, String> = emptyMap(),
    val errorMessage: String? = null
)

data class CloudHostedPreviewResult(
    val ready: Boolean,
    val backendStatus: CloudWorkspaceBackendStatus,
    val previewUrl: String? = null,
    val port: Int? = null,
    val errorMessage: String? = null
)

data class CloudEndpointHealthResult(
    val reachable: Boolean,
    val httpCode: Int? = null,
    val latencyMs: Long = 0L,
    val message: String
)

/**
 * Step 3 (Phase C) — Real authenticated client for Spark Online Vibe Coding cloud workspaces.
 *
 * Endpoints:
 * - GET  /health
 * - POST /v1/workspaces                           (provision isolated container/VM)
 * - PUT  /v1/workspaces/{workspaceId}/files       (SHA-256 delta file sync)
 * - POST /v1/workspaces/{workspaceId}/execute     (real shell/build/test execution)
 * - POST /v1/workspaces/{workspaceId}/preview     (provision real public HTTPS preview URL)
 *
 * Security & Honesty invariants:
 * - Attaches Firebase ID token (`Authorization: Bearer <token>`) when user is signed in.
 * - Strictly rejects non-HTTPS endpoints, private IPs, `localhost`, and `*.local` preview URLs.
 * - When no hosted backend is configured, returns [CloudWorkspaceBackendStatus.UNAVAILABLE]
 *   truthfully — NEVER simulating builds, terminal output, exit codes, or preview URLs.
 */
object SparkCloudCodingWorkspaceClient {

    private const val PREFS_NAME = "spark_cloud_coding_workspace"
    private const val KEY_ENDPOINT_URL = "workspace_backend_base_url"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()
    }

    val REQUIRED_CLOUD_INFRASTRUCTURE: List<String> = listOf(
        "Isolated cloud container/VM workspace service",
        "Persistent project filesystem & SHA-256 delta file-sync API",
        "Real package manager & shell command runner (live stdout/stderr & exit codes)",
        "Build/test runner with verified hosted HTTPS preview URL provisioning"
    )

    fun isValidPublicHttpsUrl(rawUrl: String?): Boolean {
        val clean = rawUrl?.trim().orEmpty()
        if (!clean.startsWith("https://", ignoreCase = true) || clean.length <= 10) return false
        val host = SparkTrustPolicyEngine.extractNormalizedHost(clean) ?: return false
        return host != "local-preview" && SparkTrustPolicyEngine.isSafePublicOrSandboxDomain(host)
    }

    fun getConfiguredEndpoint(context: Context): String? {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ENDPOINT_URL, null)
            ?.trim()
            .orEmpty()
        return raw.takeIf { isValidPublicHttpsUrl(it) }?.trimEnd('/')
    }

    fun setConfiguredEndpoint(context: Context, endpointUrl: String?): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val clean = endpointUrl?.trim().orEmpty()
        return if (isValidPublicHttpsUrl(clean)) {
            prefs.edit().putString(KEY_ENDPOINT_URL, clean.trimEnd('/')).apply()
            true
        } else {
            prefs.edit().remove(KEY_ENDPOINT_URL).apply()
            clean.isEmpty()
        }
    }

    fun inspectBackendStatus(context: Context): CloudWorkspaceStatusReport {
        val endpoint = getConfiguredEndpoint(context)
        return if (endpoint != null) {
            val host = runCatching { URI(endpoint).host }.getOrNull() ?: endpoint
            CloudWorkspaceStatusReport(
                status = CloudWorkspaceBackendStatus.CONFIGURED,
                endpointHost = host,
                headline = "Cloud Coding Workspace Connected",
                detail = "Remote file sync, builds, tests, and hosted previews route to $host.",
                missingInfrastructure = emptyList()
            )
        } else {
            CloudWorkspaceStatusReport(
                status = CloudWorkspaceBackendStatus.UNAVAILABLE,
                endpointHost = null,
                headline = "Cloud Execution Backend Unavailable",
                detail = "No hosted cloud container/VM execution backend is configured in this build. Code edits and local HTML WebView previews work truthfully, while real cloud package installs, builds, and server-side tests are not simulated.",
                missingInfrastructure = REQUIRED_CLOUD_INFRASTRUCTURE
            )
        }
    }

    internal fun computeDeltaFileSyncPlan(
        currentFiles: Map<String, String>,
        previousChecksums: Map<String, String>
    ): WorkspaceFileSyncPlan {
        val upserted = linkedMapOf<String, String>()
        val unchanged = mutableListOf<String>()
        val nextChecksums = linkedMapOf<String, String>()

        currentFiles.toSortedMap().forEach { (path, content) ->
            val hash = sha256Hex(content.toByteArray(Charsets.UTF_8))
            nextChecksums[path] = hash
            if (previousChecksums[path] == hash) {
                unchanged += path
            } else {
                upserted[path] = content
            }
        }

        val deleted = previousChecksums.keys
            .filter { it !in currentFiles.keys }
            .sorted()

        return WorkspaceFileSyncPlan(
            upsertedFiles = upserted,
            deletedPaths = deleted,
            unchangedPaths = unchanged,
            newChecksums = nextChecksums
        )
    }

    private suspend fun resolveBearerHeader(): String? {
        return runCatching {
            val user = Firebase.auth.currentUser ?: return null
            if (user.isAnonymous) return null
            val token = user.getIdToken(false).await()?.token ?: return null
            "Bearer $token"
        }.getOrNull()
    }

    suspend fun healthCheckEndpoint(
        candidateUrl: String
    ): CloudEndpointHealthResult = withContext(Dispatchers.IO) {
        val clean = candidateUrl.trim().trimEnd('/')
        if (!isValidPublicHttpsUrl(clean)) {
            return@withContext CloudEndpointHealthResult(
                reachable = false,
                message = "Endpoint must be a valid public HTTPS URL (private IPs and .local hosts are blocked)."
            )
        }
        val start = SystemClock.elapsedRealtime()
        runCatching {
            val builder = Request.Builder()
                .url("$clean/health")
                .header("Accept", "application/json")
                .get()
            resolveBearerHeader()?.let { builder.header("Authorization", it) }
            httpClient.newCall(builder.build()).execute().use { resp ->
                val latency = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                CloudEndpointHealthResult(
                    reachable = resp.isSuccessful,
                    httpCode = resp.code,
                    latencyMs = latency,
                    message = if (resp.isSuccessful) {
                        "Connected (HTTP ${resp.code}, ${latency}ms)"
                    } else {
                        "Endpoint returned HTTP ${resp.code}"
                    }
                )
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            CloudEndpointHealthResult(
                reachable = false,
                latencyMs = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L),
                message = "Connection failed: ${err.message ?: err.javaClass.simpleName}"
            )
        }
    }

    suspend fun provisionWorkspace(
        context: Context,
        projectId: String,
        stack: DetectedTechStack,
        initialFiles: Map<String, String> = emptyMap()
    ): CloudWorkspaceProvisionResult = withContext(Dispatchers.IO) {
        val endpoint = getConfiguredEndpoint(context)
            ?: return@withContext CloudWorkspaceProvisionResult(
                provisioned = false,
                backendStatus = CloudWorkspaceBackendStatus.UNAVAILABLE,
                errorMessage = "Cloud execution backend is not configured."
            )

        runCatching {
            val filesJson = JSONObject()
            initialFiles.forEach { (path, content) -> filesJson.put(path, content) }
            val payload = JSONObject().apply {
                put("projectId", projectId)
                put("stack", stack.name.lowercase())
                put("files", filesJson)
            }.toString()

            val builder = Request.Builder()
                .url("$endpoint/v1/workspaces")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            resolveBearerHeader()?.let { builder.header("Authorization", it) }

            httpClient.newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    CloudWorkspaceProvisionResult(
                        provisioned = false,
                        backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                        errorMessage = "Workspace provision failed (HTTP ${resp.code}): ${body.take(240)}"
                    )
                } else {
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    CloudWorkspaceProvisionResult(
                        provisioned = true,
                        backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                        workspaceId = json?.optString("workspaceId")?.takeIf { it.isNotBlank() } ?: projectId,
                        runtimeImage = json?.optString("runtimeImage")?.takeIf { it.isNotBlank() }
                    )
                }
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            CloudWorkspaceProvisionResult(
                provisioned = false,
                backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                errorMessage = "Workspace provision error: ${err.message ?: err.javaClass.simpleName}"
            )
        }
    }

    suspend fun syncWorkspaceFiles(
        context: Context,
        workspaceId: String,
        currentFiles: Map<String, String>,
        previousChecksums: Map<String, String> = emptyMap()
    ): CloudWorkspaceFileSyncResult = withContext(Dispatchers.IO) {
        val plan = computeDeltaFileSyncPlan(currentFiles, previousChecksums)
        val endpoint = getConfiguredEndpoint(context)
            ?: return@withContext CloudWorkspaceFileSyncResult(
                synced = false,
                backendStatus = CloudWorkspaceBackendStatus.UNAVAILABLE,
                errorMessage = "Cloud execution backend is not configured."
            )

        if (plan.upsertedFiles.isEmpty() && plan.deletedPaths.isEmpty()) {
            return@withContext CloudWorkspaceFileSyncResult(
                synced = true,
                backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                uploadedCount = 0,
                deletedCount = 0,
                unchangedCount = plan.unchangedPaths.size,
                checksums = plan.newChecksums
            )
        }

        runCatching {
            val filesJson = JSONObject()
            plan.upsertedFiles.forEach { (path, content) -> filesJson.put(path, content) }
            val checksumsJson = JSONObject()
            plan.upsertedFiles.keys.forEach { path ->
                plan.newChecksums[path]?.let { checksumsJson.put(path, it) }
            }
            val payload = JSONObject().apply {
                put("upsertedFiles", filesJson)
                put("checksums", checksumsJson)
                put("deletedPaths", JSONArray(plan.deletedPaths))
            }.toString()

            val builder = Request.Builder()
                .url("$endpoint/v1/workspaces/$workspaceId/files")
                .header("Accept", "application/json")
                .put(payload.toRequestBody(JSON_MEDIA_TYPE))
            resolveBearerHeader()?.let { builder.header("Authorization", it) }

            httpClient.newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    CloudWorkspaceFileSyncResult(
                        synced = false,
                        backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                        errorMessage = "File sync failed (HTTP ${resp.code}): ${body.take(240)}"
                    )
                } else {
                    CloudWorkspaceFileSyncResult(
                        synced = true,
                        backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                        uploadedCount = plan.upsertedFiles.size,
                        deletedCount = plan.deletedPaths.size,
                        unchangedCount = plan.unchangedPaths.size,
                        checksums = plan.newChecksums
                    )
                }
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            CloudWorkspaceFileSyncResult(
                synced = false,
                backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                errorMessage = "File sync error: ${err.message ?: err.javaClass.simpleName}"
            )
        }
    }

    suspend fun executeRemoteCommand(
        context: Context,
        projectId: String,
        command: String,
        filesSnapshot: Map<String, String> = emptyMap(),
        workspaceId: String = projectId
    ): CloudWorkspaceCommandResult = withContext(Dispatchers.IO) {
        val endpoint = getConfiguredEndpoint(context)
        if (endpoint == null) {
            return@withContext CloudWorkspaceCommandResult(
                executedRemotely = false,
                backendStatus = CloudWorkspaceBackendStatus.UNAVAILABLE,
                command = command,
                exitCode = null,
                stdout = "",
                stderr = "",
                previewUrl = null,
                errorMessage = "Cloud execution backend is not configured. Refusing to simulate command execution for: $command"
            )
        }

        val start = SystemClock.elapsedRealtime()
        runCatching {
            val filesJson = JSONObject()
            filesSnapshot.forEach { (path, content) -> filesJson.put(path, content) }
            val payload = JSONObject().apply {
                put("projectId", projectId)
                put("workspaceId", workspaceId)
                put("command", command)
                if (filesSnapshot.isNotEmpty()) {
                    put("files", filesJson)
                }
            }.toString()

            val builder = Request.Builder()
                .url("$endpoint/v1/workspaces/$workspaceId/execute")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            resolveBearerHeader()?.let { builder.header("Authorization", it) }

            httpClient.newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val elapsed = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                if (!resp.isSuccessful) {
                    CloudWorkspaceCommandResult(
                        executedRemotely = false,
                        backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                        command = command,
                        exitCode = resp.code,
                        stdout = "",
                        stderr = body.take(2000),
                        previewUrl = null,
                        errorMessage = "Cloud workspace returned HTTP ${resp.code}",
                        durationMs = elapsed
                    )
                } else {
                    val json = JSONObject(body)
                    val previewUrl = json.optString("previewUrl").trim()
                        .takeIf { isValidPublicHttpsUrl(it) }
                    CloudWorkspaceCommandResult(
                        executedRemotely = true,
                        backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                        command = command,
                        exitCode = json.optInt("exitCode", -1),
                        stdout = json.optString("stdout"),
                        stderr = json.optString("stderr"),
                        previewUrl = previewUrl,
                        errorMessage = json.optString("error").takeIf { it.isNotBlank() },
                        durationMs = json.optLong("durationMs", elapsed)
                    )
                }
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            CloudWorkspaceCommandResult(
                executedRemotely = false,
                backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                command = command,
                exitCode = null,
                stdout = "",
                stderr = err.message.orEmpty(),
                previewUrl = null,
                errorMessage = "Cloud workspace request failed: ${err.message ?: "network error"}",
                durationMs = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
            )
        }
    }

    suspend fun startHostedPreview(
        context: Context,
        workspaceId: String,
        port: Int = 3000,
        startCommand: String? = null
    ): CloudHostedPreviewResult = withContext(Dispatchers.IO) {
        val endpoint = getConfiguredEndpoint(context)
            ?: return@withContext CloudHostedPreviewResult(
                ready = false,
                backendStatus = CloudWorkspaceBackendStatus.UNAVAILABLE,
                errorMessage = "Cloud execution backend is not configured."
            )

        runCatching {
            val payload = JSONObject().apply {
                put("port", port)
                startCommand?.takeIf { it.isNotBlank() }?.let { put("startCommand", it) }
            }.toString()

            val builder = Request.Builder()
                .url("$endpoint/v1/workspaces/$workspaceId/preview")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            resolveBearerHeader()?.let { builder.header("Authorization", it) }

            httpClient.newCall(builder.build()).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    CloudHostedPreviewResult(
                        ready = false,
                        backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                        errorMessage = "Preview provisioning failed (HTTP ${resp.code}): ${body.take(240)}"
                    )
                } else {
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    val candidateUrl = json?.optString("previewUrl")?.trim()
                    if (!isValidPublicHttpsUrl(candidateUrl)) {
                        CloudHostedPreviewResult(
                            ready = false,
                            backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                            errorMessage = "Backend did not return a valid public HTTPS preview URL."
                        )
                    } else {
                        CloudHostedPreviewResult(
                            ready = true,
                            backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                            previewUrl = candidateUrl,
                            port = json?.optInt("port", port) ?: port
                        )
                    }
                }
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            CloudHostedPreviewResult(
                ready = false,
                backendStatus = CloudWorkspaceBackendStatus.CONFIGURED,
                errorMessage = "Preview request failed: ${err.message ?: err.javaClass.simpleName}"
            )
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Maps a live [InlineAgentTaskState] to the authoritative 6-phase Vibe Coding timeline
     * (`UNDERSTAND -> PLAN -> PREPARE -> EXECUTE -> VERIFY -> DELIVER`) using only actual task
     * events and step statuses.
     */
    fun buildSixPhaseTimeline(task: InlineAgentTaskState): List<VibeCodingPhaseRecord> {
        val steps = task.steps
        val isCancelled = task.status == InlineAgentStatus.STOPPED
        val isFailed = task.status == InlineAgentStatus.FAILED
        val isWaitingApproval = task.status == InlineAgentStatus.AWAITING_PERMISSION ||
            (task.permissionPrompt != null && task.permissionPrompt.isResolved.not())
        val isCompleted = task.status == InlineAgentStatus.COMPLETED

        fun mapStepsToStatus(phase: VibeCodingPhase, matchingSteps: List<InlineTaskStep>): VibeCodingPhaseStatus {
            if (phase == VibeCodingPhase.PREPARE && isWaitingApproval) {
                return VibeCodingPhaseStatus.WAITING_FOR_APPROVAL
            }
            if (matchingSteps.any { it.status == InlineTaskStepStatus.FAILED }) {
                return VibeCodingPhaseStatus.FAILED
            }
            if (matchingSteps.any { it.status == InlineTaskStepStatus.RUNNING }) {
                return if (isCancelled) VibeCodingPhaseStatus.CANCELLED else VibeCodingPhaseStatus.RUNNING
            }
            if (matchingSteps.isNotEmpty() && matchingSteps.all { it.status == InlineTaskStepStatus.COMPLETED || it.status == InlineTaskStepStatus.SKIPPED }) {
                return VibeCodingPhaseStatus.COMPLETED
            }
            if (isCompleted) {
                return VibeCodingPhaseStatus.COMPLETED
            }
            if (isCancelled) {
                return VibeCodingPhaseStatus.CANCELLED
            }
            return VibeCodingPhaseStatus.PENDING
        }

        val understandSteps = steps.filter { s ->
            val t = s.title.lowercase()
            t.contains("analy") || t.contains("inspect") || t.contains("understand") || t.contains("intent") || t.contains("context")
        }
        val planSteps = steps.filter { s ->
            val t = s.title.lowercase()
            t.contains("plan") || t.contains("architect") || t.contains("spec") || t.contains("design")
        }
        val prepareSteps = steps.filter { s ->
            val t = s.title.lowercase()
            t.contains("prepar") || t.contains("depend") || t.contains("env") || t.contains("setup") || t.contains("install") || t.contains("workspace")
        }
        val executeSteps = steps.filter { s ->
            val t = s.title.lowercase()
            t.contains("writ") || t.contains("edit") || t.contains("build") || t.contains("generat") || t.contains("implement") || t.contains("code") || t.contains("patch") || t.contains("creat")
        }
        val verifySteps = steps.filter { s ->
            val t = s.title.lowercase()
            t.contains("verif") || t.contains("test") || t.contains("check") || t.contains("audit") || t.contains("qa") || t.contains("debug") || t.contains("run")
        }
        val deliverSteps = steps.filter { s ->
            val t = s.title.lowercase()
            t.contains("deliver") || t.contains("packag") || t.contains("preview") || t.contains("summ") || t.contains("final") || t.contains("export")
        }

        val exec = task.executionResult
        val verifyDetail = when {
            exec == null -> verifySteps.lastOrNull()?.detail.orEmpty()
            exec.executedLocally -> exec.runtimeLabel
            exec.previewUrl != null -> "Cloud sandbox verified · Hosted preview live"
            !exec.honestLimitationNotice.isNullOrBlank() -> "Static checks only · Cloud container unavailable"
            else -> exec.runtimeLabel
        }
        val verifyStatus = when {
            exec != null && exec.detectedErrors.isNotEmpty() -> VibeCodingPhaseStatus.FAILED
            isFailed && verifySteps.any { it.status == InlineTaskStepStatus.FAILED } -> VibeCodingPhaseStatus.FAILED
            else -> mapStepsToStatus(VibeCodingPhase.VERIFY, verifySteps)
        }

        val deliverStatus = when {
            isFailed -> VibeCodingPhaseStatus.FAILED
            isCancelled -> VibeCodingPhaseStatus.CANCELLED
            isCompleted -> VibeCodingPhaseStatus.COMPLETED
            else -> mapStepsToStatus(VibeCodingPhase.DELIVER, deliverSteps)
        }

        return listOf(
            VibeCodingPhaseRecord(
                phase = VibeCodingPhase.UNDERSTAND,
                status = if (understandSteps.isEmpty() && steps.isNotEmpty()) VibeCodingPhaseStatus.COMPLETED else mapStepsToStatus(VibeCodingPhase.UNDERSTAND, understandSteps),
                detail = understandSteps.lastOrNull()?.title ?: "Intent & project files inspected"
            ),
            VibeCodingPhaseRecord(
                phase = VibeCodingPhase.PLAN,
                status = if (planSteps.isEmpty() && (executeSteps.any { it.status != InlineTaskStepStatus.PENDING } || isCompleted)) VibeCodingPhaseStatus.COMPLETED else mapStepsToStatus(VibeCodingPhase.PLAN, planSteps),
                detail = planSteps.lastOrNull()?.title ?: "${task.detectedStack.displayName} · ${task.taskScope.label}"
            ),
            VibeCodingPhaseRecord(
                phase = VibeCodingPhase.PREPARE,
                status = if (prepareSteps.isEmpty() && !isWaitingApproval && (executeSteps.any { it.status != InlineTaskStepStatus.PENDING } || isCompleted)) VibeCodingPhaseStatus.COMPLETED else mapStepsToStatus(VibeCodingPhase.PREPARE, prepareSteps),
                detail = when {
                    isWaitingApproval -> "Waiting for approval: ${task.permissionPrompt?.name ?: "dependency"}"
                    else -> prepareSteps.lastOrNull()?.title ?: "Workspace & backup snapshot prepared"
                }
            ),
            VibeCodingPhaseRecord(
                phase = VibeCodingPhase.EXECUTE,
                status = if (executeSteps.isEmpty() && task.fileChanges.isNotEmpty()) VibeCodingPhaseStatus.COMPLETED else mapStepsToStatus(VibeCodingPhase.EXECUTE, executeSteps),
                detail = if (task.fileChanges.isNotEmpty()) {
                    "Updated ${task.fileChanges.size} file(s)"
                } else {
                    executeSteps.lastOrNull()?.title ?: "Applying file changes"
                }
            ),
            VibeCodingPhaseRecord(
                phase = VibeCodingPhase.VERIFY,
                status = verifyStatus,
                detail = verifyDetail.ifBlank { "Static verification & error checks" },
                exitCode = exec?.exitCode,
                errorMessage = exec?.detectedErrors?.firstOrNull()
            ),
            VibeCodingPhaseRecord(
                phase = VibeCodingPhase.DELIVER,
                status = deliverStatus,
                detail = when {
                    isCompleted && exec?.previewUrl != null -> "Hosted preview ready"
                    isCompleted && !exec?.previewHtml.isNullOrBlank() -> "Local WebView preview & ZIP ready"
                    isCompleted -> "Project files & ZIP archive ready"
                    isFailed -> task.errorMessage ?: "Task failed"
                    isCancelled -> "Stopped by user"
                    else -> "Preparing final summary & artifacts"
                }
            )
        )
    }
}
