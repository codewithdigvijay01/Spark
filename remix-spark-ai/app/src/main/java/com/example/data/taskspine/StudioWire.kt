package com.example.data.taskspine

import com.example.data.taskspine.SparkTaskSpineClient.StudioHttpException
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.UUID
import javax.net.ssl.SSLException

/** Only host, route template, status, media class and a correlation ID may enter diagnostics.
 * Never interpolate bodies, query parameters, task IDs, redirect locations or exception text.
 */
internal object StudioWire {
    private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")
    private val media = setOf("application/json", "text/html", "application/xhtml+xml", "text/plain",
        "text/event-stream", "application/zip", "image/png", "application/octet-stream",
        "application/vnd.android.package-archive")
    fun request(url: String) = Request.Builder().url(url)
        .header("X-Request-ID", UUID.randomUUID().toString())
        .header("Cache-Control", "no-store")

    private fun endpoint(request: Request): String {
        val path = request.url.encodedPath
        val template = when (path) {
            "/v1/tasks", "/v1/models", "/v1/chat", "/v1/chat/status" -> path
            else -> when {
                path.startsWith("/v1/github") -> "/v1/github/…"
                path.endsWith("/events") -> "/v1/tasks/:id/events"
                else -> "/v1/tasks/:id"
            }
        }
        return request.method + " " + request.url.host + template
    }
    private fun id(request: Request, response: Response? = null) =
        listOf(response?.header("X-Request-ID"), request.header("X-Request-ID"))
            .filterNotNull().firstOrNull { it.matches(uuid) } ?: "unavailable"

    fun network(request: Request, e: IOException): StudioHttpException {
        val detail = when (e) {
            is SocketTimeoutException, is java.io.InterruptedIOException -> "Connection timed out."
            is UnknownHostException -> "Cannot resolve the API host."
            is SSLException -> "Secure connection failed. Check the server certificate."
            else -> "Connection interrupted."
        }
        return StudioHttpException(0, "$detail ${endpoint(request)} · no HTTP response · ID ${id(request)}")
    }

    fun trace(response: Response): String {
        val type = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
            ?.takeIf { it in media } ?: if (response.header("Content-Type") == null) "missing" else "other"
        return "${endpoint(response.request)} · HTTP ${response.code} · $type · ID ${id(response.request,response)}"
    }

    fun check(response: Response, expected: String) {
        val type = response.header("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
        val html = type == "text/html" || type == "application/xhtml+xml"
        val status = response.code
        if ((status == 200 || (status == 201 && response.request.method == "POST")) && type == expected) return
        val detail = when {
            status in 300..399 -> {
                val target = response.header("Location")?.let { response.request.url.resolve(it) }
                val origin = response.request.url
                val kind = when {
                    target == null -> "unknown"
                    target.host != origin.host || target.scheme != origin.scheme || target.port != origin.port -> "cross-origin"
                    else -> "same-origin"
                }
                "Blocked $kind redirect. Check the API origin and sign-in gateway."
            }
            status == 404 -> "API route missing. Check the server origin and version."
            html -> "Received a web page. Check for a preview, sign-in page or proxy."
            status == 401 -> "Firebase session rejected. Check the project and sign in again."
            status == 403 -> "Access denied. Check the Firebase UID invitation and feature policy."
            status == 429 -> "Rate limited. Wait before retrying."
            status == 408 || status == 504 -> "Server request timed out."
            status == 409 -> "Workspace changed. Refresh before retrying."
            status == 413 -> "Request too large. Reduce the input."
            status == 402 -> "Operation blocked by the spending limit."
            status in 500..599 -> {
                val code = if (type == "application/json") runCatching {
                    JSONObject(response.peekBody(8192L).string()).optString("code")
                }.getOrNull() else null
                when (code) {
                    "PROVIDER_ACCESS" -> "Provider access denied. Check server credentials and policy."
                    "PROVIDER", "MODEL", "PROVIDER_UNAVAILABLE" -> "Model provider unavailable."
                    "WORKER" -> "Worker offline or paused."
                    "ACCESS" -> "Workspace permissions could not be verified."
                    else -> "Server or upstream unavailable."
                }
            }
            status in 200..299 -> "Unexpected response. Expected $expected."
            else -> "Request rejected. Check the input and server configuration."
        }
        throw StudioHttpException(status, "$detail ${trace(response)}")
    }

    class Packet(val data: ByteArray, val trace: String) {
        fun json(route: String): JSONObject {
            val value = try { JSONObject(data.toString(Charsets.UTF_8)) } catch (_: Exception) { null }
            val matches = value != null && when (route) {
                "tasks" -> value.optJSONArray("tasks") != null
                "models" -> value.optJSONArray("models") != null && value.opt("worker") is Boolean
                "chat/status" -> value.opt("chat") is Boolean && value.optJSONArray("models") != null
                "POST/chat" -> value.opt("text") is String && value.opt("model") is String
                else -> true
            }
            if (!matches || value == null) throw StudioHttpException(200, "Unexpected API JSON. $trace")
            return value
        }
    }
}
