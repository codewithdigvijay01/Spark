package com.example

import com.example.data.taskspine.SparkTaskSpineClient
import com.example.data.taskspine.SparkTaskSpineClient.StudioHttpException
import com.example.data.taskspine.StudioWire
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StudioWireTest {
    private val request = StudioWire.request("https://api.example.org/v1/tasks?token=private-text")
        .header("Authorization", "Bearer private-text").build()

    private fun response(status: Int, type: String, body: String = "private-text"): Response =
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("private-text")
            .header("Location","https://sign-in.example.org/private-text")
            .header("X-Request-ID","private-text")
            .header("Content-Type",type).body(body.toResponseBody(null)).build()

    @Test fun wrongOriginNeverReachesBearerAuth() {
        val invalid = listOf("https://workspace.preview.chatgpt.site", "https://preview.chatgpt.site",
            "https://studio.example.org/console/#access","https://studio.example.org/console/",
            "https://studio.example.org/v1", "http://studio.example.org","https://user:pass@example.org")
        for (value in invalid) assertNull(value, SparkTaskSpineClient.validatedStudioUrl(value))
        assertTrue(SparkTaskSpineClient.setupIssue(invalid.first()).contains("preview blocked"))
        assertEquals("https://api.example.org", SparkTaskSpineClient.validatedStudioUrl("https://api.example.org/"))
    }

    @Test fun statusAndContentClassAreActionableAndPrivate() {
        for ((status,type,hint) in listOf(
            Triple(200,"text/html","web page"), Triple(302,"text/html","cross-origin"),
            Triple(401,"application/json","Firebase"), Triple(403,"application/json","invitation"),
            Triple(404,"text/html","route missing"), Triple(429,"application/json","Rate limited"),
            Triple(503,"application/json","Provider access"), Triple(504,"application/json","timed out")
        )) {
            response(status,type,"""{"error":"private-text","code":"PROVIDER_ACCESS"}""").use {
                val failure=assertThrows(StudioHttpException::class.java){ StudioWire.check(it,"application/json") }
                val text=failure.message.orEmpty()
                assertEquals(status,failure.code)
                for (expected in listOf(hint,"GET api.example.org/v1/tasks","HTTP $status",type,request.header("X-Request-ID")!!))
                    assertTrue(text, text.contains(expected))
                assertFalse(text.contains("private-text"))
            }
        }
        val timeout=StudioWire.network(request,SocketTimeoutException("private-text"))
        assertTrue(timeout.message!!.contains("timed out"))
        assertFalse(timeout.message!!.contains("private-text"))
        assertTrue(StudioWire.network(request,UnknownHostException()).message!!.contains("resolve"))
    }

    @Test fun malformedJsonAndWrongStreamDoNotCountAsSuccess() {
        response(200,"application/json; charset=utf-8").use {
            StudioWire.check(it,"application/json")
            assertThrows(StudioHttpException::class.java){ StudioWire.check(it,"text/event-stream") }
            val trace=StudioWire.trace(it)
            for (body in listOf("<html>private-text", "{}", """{"tasks":"private-text"}""")) {
                val err=assertThrows(StudioHttpException::class.java){ StudioWire.Packet(body.toByteArray(),trace).json("tasks") }
                assertFalse(err.message!!.contains("private-text"))
            }
            val packet=StudioWire.Packet("""{"tasks":[]}""".toByteArray(),trace)
            assertEquals(0,packet.json("tasks").getJSONArray("tasks").length())
            assertThrows(StudioHttpException::class.java){ packet.json("models") }
            assertThrows(StudioHttpException::class.java){ packet.json("chat/status") }
        }
        response(200,"text/event-stream").use { StudioWire.check(it,"text/event-stream") }
        response(201,"application/json").newBuilder().request(request.newBuilder()
            .post("".toRequestBody(null)).build()).build()
            .use { StudioWire.check(it,"application/json") }
    }

    @Test fun productionClientRejectsRedirectEvenOnSameOrigin() {
        val accessor=SparkTaskSpineClient::class.java.getDeclaredMethod("getStudioClient")
        accessor.isAccessible=true
        val client=accessor.invoke(SparkTaskSpineClient) as OkHttpClient
        assertFalse(client.followRedirects)
        assertFalse(client.followSslRedirects)
        val hits=AtomicInteger()
        ServerSocket(0,2,InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout=5000
            val serving=thread(isDaemon=true) {
                server.accept().use { socket ->
                    hits.incrementAndGet()
                    socket.soTimeout=5000
                    val reader=socket.getInputStream().bufferedReader()
                    while (!reader.readLine().isNullOrEmpty()) Unit
                    val raw="HTTP/1.1 302 Found\r\nLocation: /console/\r\nContent-Type: text/html\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                    socket.getOutputStream().write(raw.toByteArray())
                }
            }
            val local=StudioWire.request("http://127.0.0.1:${server.localPort}/v1/models").build()
            client.newCall(local).execute().use { response ->
                assertEquals(302,response.code)
                val failure=assertThrows(StudioHttpException::class.java){ StudioWire.check(response,"application/json") }
                assertTrue(failure.message!!.contains("same-origin"))
            }
            serving.join(5000)
            assertEquals(1,hits.get())
        }
    }
}
