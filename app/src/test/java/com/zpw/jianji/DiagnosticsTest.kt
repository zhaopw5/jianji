package com.zpw.jianji

import com.zpw.jianji.core.ai.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DiagnosticsTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun exportPersistsBoundsAndExpiresAndClears() {
        val file = temporary.newFile()
        var time = 1800000000000L
        val store = DiagnosticStore(file) { time }
        repeat(550) { store.append("request-$it", it.toLong(), "stage", "n=$it") }
        var exported = DiagnosticStore(file) { time }.export("test", 35)
        assertFalse(exported.contains("\trequest-0\t")); assertTrue(exported.contains("\trequest-549\t"))
        assertEquals(500, file.readLines().size)
        assertTrue(file.length() <= DiagnosticStore.MAX_BYTES)
        time += DiagnosticStore.DAYS + 1
        exported = store.export("test", 35)
        assertFalse(exported.contains("request-549")); assertTrue(exported.contains("暂无日志"))
        store.append("new", 0, "start", "")
        store.clear(); assertTrue(store.export("test", 35).contains("暂无日志"))
    }

    @Test fun failedStreamRecordsUsefulReasonWithoutSecretsOrPayloads() {
        val store = DiagnosticStore(temporary.newFile())
        MockWebServer().use { server ->
            val secret = "sk-secret-never-export"
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream; secret=$secret")
                .setBody("data: {\"type\":\"response.output_text.delta\",\"delta\":\"PRIVATE_RESPONSE\"}\n\n"))
            val trace = DiagnosticTrace(store, secret)
            val client = AiClient(allowHttpForTests = true)
            val request = client.newCall(AiConnection(server.url("/private-path-secret/v1").toString(), secret, AiProtocol.RESPONSES), secret,
                listOf(ChatTurn("user", "PRIVATE_QUESTION")), trace, true)
            val failure = assertThrows(AiFailure::class.java) { client.readReply(request.execute()) }
            assertEquals("sse_missing_completion", failure.reason)
            val exported = store.export("test", 35)
            listOf(secret, "PRIVATE_RESPONSE", "PRIVATE_QUESTION", "private-path-secret", "Authorization").forEach { assertFalse(it, exported.contains(it)) }
            listOf("status=200", "media=sse", "sse_summary", "completed=false", "sse_missing_completion", "purpose=connection_test").forEach { assertTrue(it, exported.contains(it)) }
        }
    }

    @Test fun successHttpErrorHtmlAndCancellationHaveDistinctDiagnostics() {
        val store = DiagnosticStore(temporary.newFile())
        MockWebServer().use { server ->
            val client = AiClient(allowHttpForTests = true)
            fun call() = client.newCall(AiConnection(server.url("/").toString(), "model", AiProtocol.CHAT_COMPLETIONS), "safe-key",
                listOf(ChatTurn("user", "PRIVATE")), DiagnosticTrace(store, "safe-key"))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("{\"choices\":[{\"message\":{\"content\":\"answer\"}}]}"))
            assertEquals("answer", client.readReply(call().execute()))
            server.enqueue(MockResponse().setResponseCode(401).setBody("secret server error body"))
            assertThrows(AiFailure::class.java) { client.readReply(call().execute()) }
            server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("<html>secret login page</html>"))
            assertThrows(AiFailure::class.java) { client.readReply(call().execute()) }
            val cancel = call(); cancel.cancel()
            assertThrows(IOException::class.java) { cancel.execute() }
            val result = store.export("test", 35)
            listOf("success", "http_401", "html_or_xml", "invalid_json", "cancelled").forEach { assertTrue(it, result.contains(it)) }
            listOf("answer", "PRIVATE", "secret server", "secret login", "safe-key").forEach { assertFalse(it, result.contains(it)) }
        }
    }
}
