package com.example.data.security

import android.content.Context
import android.util.Log
import com.example.data.engine.PersistedOrchestratorTask
import com.example.data.engine.SparkPersistentTaskOrchestrator
import com.example.data.local.SparkDatabase
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

data class ProviderHealthSnapshot(
    val providerName: String,
    val totalCalls: Int,
    val errorCount: Int,
    val rateLimitCount: Int,
    val avgLatencyMs: Long,
    val lastErrorMessage: String?
)

data class StartupRecoveryReport(
    val recoveredOrchestratorTasks: List<PersistedOrchestratorTask>,
    val recoveredStreamingMessagesCount: Int,
    val crashReportsOnDisk: Int
)

/**
 * Phase 7 — Production Reliability, Structured Diagnostics, Rate Limiting, Crash Reporting & Startup Recovery.
 *
 * Security & privacy principles:
 * - Never writes private API keys, OAuth bearer tokens, passwords, or raw email addresses to disk or Logcat.
 * - Makes zero false end-to-end encryption claims: data is encrypted in transit (HTTPS/TLS) and stored inside
 *   Android app-private sandbox files.
 */
object SparkReliabilityMonitor {

    private const val TAG = "SparkReliability"
    private const val DIAG_DIR = "spark_diagnostics"
    private const val CRASH_FILE = "crashes.jsonl"
    private const val STRUCTURED_LOG_FILE = "events.jsonl"
    private const val MAX_LOG_BYTES = 512 * 1024L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var crashHandlerInstalled = false

    private data class ProviderAccumulator(
        var totalCalls: Int = 0,
        var errorCount: Int = 0,
        var rateLimitCount: Int = 0,
        var totalLatencyMs: Long = 0L,
        var lastError: String? = null
    )

    private val providerStats = ConcurrentHashMap<String, ProviderAccumulator>()
    private val recentRequestTimestamps = ConcurrentHashMap<String, Long>()
    private val rateLimitBuckets = ConcurrentHashMap<String, MutableList<Long>>()

    private val REDACTION_PATTERNS = listOf(
        Regex("AIza[0-9A-Za-z\\-_]{20,}"),
        Regex("sk-[0-9A-Za-z]{16,}"),
        Regex("ghp_[0-9A-Za-z]{20,}"),
        Regex("(?i)Bearer\\s+[0-9A-Za-z._\\-]{6,}"),
        Regex("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}"),
        Regex("(?i)(api[_-]?key|password|passwd|secret|token|authorization)\\s*[:=]\\s*['\"]?([^\\s'\",;]{4,})['\"]?")
    )

    fun redactSensitiveText(input: String): String {
        var out = input
        REDACTION_PATTERNS.forEachIndexed { idx, regex ->
            out = when (idx) {
                REDACTION_PATTERNS.lastIndex -> regex.replace(out) { m -> "${m.groupValues[1]}=[REDACTED]" }
                4 -> regex.replace(out, "[REDACTED_EMAIL]")
                else -> regex.replace(out, "[REDACTED_SECRET]")
            }
        }
        val activePrivateStrings = runCatching {
            com.example.data.privacy.SparkPrivateSessionManager.activeSensitiveStringsSnapshot()
        }.getOrDefault(emptyList())
        activePrivateStrings.forEach { secret ->
            if (out.contains(secret, ignoreCase = false)) {
                out = out.replace(secret, "[REDACTED_PRIVATE_SESSION]")
            }
        }
        return out
    }

    fun initializeOnStartup(context: Context) {
        val appCtx = context.applicationContext
        installCrashHandler(appCtx)
        scope.launch {
            runStartupConsistencyCheck(appCtx)
        }
    }

    fun installCrashHandler(context: Context) {
        if (crashHandlerInstalled) return
        synchronized(this) {
            if (crashHandlerInstalled) return
            val appCtx = context.applicationContext
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    recordCrashReport(appCtx, thread.name, throwable)
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
            crashHandlerInstalled = true
        }
    }

    fun recordCrashReport(context: Context, threadName: String, throwable: Throwable) {
        val entry = JSONObject().apply {
            put("ts", System.currentTimeMillis())
            put("thread", threadName)
            put("exception", throwable.javaClass.name)
            put("message", redactSensitiveText(throwable.message.orEmpty().take(300)))
            put(
                "topStack",
                redactSensitiveText(
                    throwable.stackTrace.take(8).joinToString(" | ") {
                        "${it.className}.${it.methodName}:${it.lineNumber}"
                    }
                )
            )
        }
        appendJsonLine(context, CRASH_FILE, entry)
    }

    fun logStructured(
        context: Context?,
        level: String,
        component: String,
        event: String,
        fields: Map<String, String> = emptyMap()
    ) {
        val safeFields = JSONObject()
        fields.forEach { (k, v) ->
            safeFields.put(k, redactSensitiveText(v.take(240)))
        }
        val line = JSONObject().apply {
            put("ts", System.currentTimeMillis())
            put("level", level)
            put("component", component)
            put("event", event)
            put("fields", safeFields)
        }
        if (level.equals("ERROR", ignoreCase = true)) {
            Log.e(TAG, line.toString())
        } else {
            Log.d(TAG, line.toString())
        }
        if (context != null) {
            appendJsonLine(context, STRUCTURED_LOG_FILE, line)
        }
    }

    fun recordApiCall(
        providerName: String,
        latencyMs: Long,
        succeeded: Boolean,
        rateLimited: Boolean = false,
        errorMessage: String? = null
    ) {
        val acc = providerStats.computeIfAbsent(providerName) { ProviderAccumulator() }
        synchronized(acc) {
            acc.totalCalls++
            acc.totalLatencyMs += latencyMs.coerceAtLeast(0L)
            if (!succeeded) {
                acc.errorCount++
                acc.lastError = errorMessage?.let { redactSensitiveText(it.take(180)) }
            }
            if (rateLimited) {
                acc.rateLimitCount++
            }
        }
    }

    fun getProviderHealthSnapshots(): List<ProviderHealthSnapshot> =
        providerStats.entries.map { (name, acc) ->
            synchronized(acc) {
                ProviderHealthSnapshot(
                    providerName = name,
                    totalCalls = acc.totalCalls,
                    errorCount = acc.errorCount,
                    rateLimitCount = acc.rateLimitCount,
                    avgLatencyMs = if (acc.totalCalls > 0) acc.totalLatencyMs / acc.totalCalls else 0L,
                    lastErrorMessage = acc.lastError
                )
            }
        }.sortedBy { it.providerName }

    /**
     * Request deduplication guard: returns `true` if this exact [dedupeKey] was already dispatched
     * within [windowMs], preventing double-send race conditions.
     */
    fun isDuplicateRequest(dedupeKey: String, windowMs: Long = 2_500L, nowMs: Long = System.currentTimeMillis()): Boolean {
        val previous = recentRequestTimestamps[dedupeKey]
        if (previous != null && (nowMs - previous) < windowMs) {
            return true
        }
        recentRequestTimestamps[dedupeKey] = nowMs
        if (recentRequestTimestamps.size > 200) {
            val cutoff = nowMs - 60_000L
            recentRequestTimestamps.entries.removeIf { it.value < cutoff }
        }
        return false
    }

    /**
     * Sliding-window abuse & burst protection for API/tool calls.
     * Returns `true` if allowed, `false` if caller exceeded [maxRequestsPerWindow] within [windowMs].
     */
    fun tryAcquireRateLimit(
        bucketKey: String,
        maxRequestsPerWindow: Int = 20,
        windowMs: Long = 60_000L,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val bucket = rateLimitBuckets.computeIfAbsent(bucketKey) { mutableListOf() }
        synchronized(bucket) {
            val cutoff = nowMs - windowMs
            bucket.removeAll { it < cutoff }
            if (bucket.size >= maxRequestsPerWindow) {
                return false
            }
            bucket.add(nowMs)
            return true
        }
    }

    /**
     * Startup consistency & crash-recovery pass:
     * 1. Recovers any in-flight orchestrator tasks killed during an app restart into recoverable `PAUSED` tasks.
     * 2. Converts any stuck `streaming`/`sending` AI messages in Room into `interrupted` so chats never freeze on load.
     */
    suspend fun runStartupConsistencyCheck(context: Context): StartupRecoveryReport {
        val appCtx = context.applicationContext
        val recoveredTasks = runCatching {
            SparkPersistentTaskOrchestrator.recoverInterruptedTasksOnStartup(appCtx)
        }.getOrDefault(emptyList())

        runCatching {
            com.example.data.agent.InlineAgentOrchestrator.recoverCheckpointedTasks(appCtx)
        }

        val recoveredDbRows = runCatching {
            SparkDatabase.getInstance(appCtx).chatDao().markAllUnfinishedAiMessagesInterrupted()
        }.getOrDefault(0)

        val crashCount = runCatching {
            val file = File(diagDir(appCtx), CRASH_FILE)
            if (file.exists()) file.readLines().count { it.isNotBlank() } else 0
        }.getOrDefault(0)

        if (recoveredTasks.isNotEmpty() || recoveredDbRows > 0) {
            logStructured(
                context = appCtx,
                level = "INFO",
                component = "StartupRecovery",
                event = "recovered_interrupted_state",
                fields = mapOf(
                    "recoveredTasks" to recoveredTasks.size.toString(),
                    "recoveredDbRows" to recoveredDbRows.toString(),
                    "crashReports" to crashCount.toString()
                )
            )
        }

        return StartupRecoveryReport(
            recoveredOrchestratorTasks = recoveredTasks,
            recoveredStreamingMessagesCount = recoveredDbRows,
            crashReportsOnDisk = crashCount
        )
    }

    fun clearForTest(context: Context) {
        providerStats.clear()
        recentRequestTimestamps.clear()
        rateLimitBuckets.clear()
        runCatching { diagDir(context).deleteRecursively() }
    }

    private fun diagDir(context: Context): File =
        File(context.applicationContext.filesDir, DIAG_DIR).apply { mkdirs() }

    private fun appendJsonLine(context: Context, fileName: String, obj: JSONObject) {
        runCatching {
            val file = File(diagDir(context), fileName)
            if (file.exists() && file.length() > MAX_LOG_BYTES) {
                val tail = file.readLines().takeLast(200)
                file.writeText(tail.joinToString("\n") + "\n")
            }
            file.appendText(obj.toString() + "\n")
        }
    }
}
