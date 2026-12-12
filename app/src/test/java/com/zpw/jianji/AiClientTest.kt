package com.zpw.jianji

import com.zpw.jianji.core.ai.*
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.json.JSONObject
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiClientTest {
    @Test fun modelListUsesModelsEndpointAndFiltersInvalidIds() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
                "{\"data\":[{\"id\":\"deepseek-chat\"},{\"id\":\"deepseek-reasoner\"},{\"id\":\"\"}]}"
            ))
            val client = AiClient(allowHttpForTests = true)
            val models = client.modelsCall(server.url("/v1").toString(), "test-key").execute().let { client.readModels(it) }
            assertEquals(listOf("deepseek-chat", "deepseek-reasoner"), models)
            val request = server.takeRequest()
            assertEquals("/v1/models", request.path)
            assertEquals("Bearer test-key", request.getHeader("Authorization"))
        }
    }

    @Test fun modelListCanBeRequestedWithoutKey() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("{\"data\":[{\"id\":\"local-model\"}]}"))
            val client = AiClient(allowHttpForTests = true)
            val models = client.modelsCall(server.url("/v1").toString(), "").execute().let { client.readModels(it) }
            assertEquals(listOf("local-model"), models)
            assertNull(server.takeRequest().getHeader("Authorization"))
        }
    }

    @Test fun modelListFromRootUsesModelsAndHandlesMissingEndpoint() {
        MockWebServer().use { server ->
            val client = AiClient(allowHttpForTests = true)
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("{\"data\":[{\"id\":\"m\"}]}"))
            assertEquals(listOf("m"), client.modelsCall(server.url("/").toString(), "key").execute().let { client.readModels(it) })
            assertEquals("/models", server.takeRequest().path)
            server.enqueue(MockResponse().setResponseCode(404))
            assertThrows(IOException::class.java) { client.modelsCall(server.url("/v1").toString(), "key").execute().let { client.readModels(it) } }
        }
    }

    @Test fun chatCompletionsUsesMessagesAndReadsDone() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}\n\ndata: [DONE]\n\n"))
            val client = AiClient(allowHttpForTests = true)
            val call = client.newCall(AiConnection(server.url("/v1").toString(), "allowed-model", AiProtocol.CHAT_COMPLETIONS), "test-key", listOf(ChatTurn("user", "问候")))
            assertEquals("你好", client.readReply(call.execute()))
            val request = server.takeRequest()
            assertEquals("/v1/chat/completions", request.path)
            val body = JSONObject(request.body.readUtf8())
            assertEquals("问候", body.getJSONArray("messages").getJSONObject(0).getString("content"))
            assertFalse(body.has("input")); assertTrue(body.getBoolean("stream"))
        }
    }
    @Test fun nullDeltaIsNotRenderedAsNullText() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "data: {\"choices\":[{\"delta\":{\"content\":null}}]}\n\n" +
                    "data: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}\n\ndata: [DONE]\n\n"
            ))
            val client = AiClient(allowHttpForTests = true)
            val call = client.newCall(AiConnection(server.url("/v1").toString(), "m", AiProtocol.CHAT_COMPLETIONS), "test-key", listOf(ChatTurn("user", "hi")))
            assertEquals("你好", client.readReply(call.execute()))
        }
    }

    @Test fun jsonResponsesAndFailuresAreHandledWithoutEchoingSecrets() {
        MockWebServer().use { server ->
            val client = AiClient(allowHttpForTests = true)
            fun call() = client.newCall(AiConnection(server.url("/v1").toString(), "m", AiProtocol.RESPONSES), "test-key", listOf(ChatTurn("user", "hi")))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody("{\"status\":\"completed\",\"output\":[{\"content\":[{\"type\":\"output_text\",\"text\":\"完整回复\"}]}]}"))
            assertEquals("完整回复", client.readReply(call().execute()))
            server.enqueue(MockResponse().setResponseCode(401).setBody("test-key secret body"))
            val error = assertThrows(IOException::class.java) { client.readReply(call().execute()) }
            assertTrue(error.message!!.contains("401")); assertFalse(error.message!!.contains("test-key"))
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"type\":\"response.failed\",\"error\":{\"message\":\"secret body\"}}\n\n"))
            assertThrows(IOException::class.java) { client.readReply(call().execute()) }
        }
    }
    @Test fun oversizedBodyAndCancelledCallFail() {
        MockWebServer().use { server ->
            val client = AiClient(allowHttpForTests = true)
            fun call() = client.newCall(AiConnection(server.url("/v1").toString(), "m", AiProtocol.RESPONSES), "test-key", listOf(ChatTurn("user", "hi")))
            server.enqueue(MockResponse().setBody("a".repeat(2 * 1024 * 1024 + 1)))
            assertThrows(IOException::class.java) { client.readReply(call().execute()) }
            val cancelled = call(); cancelled.cancel()
            assertThrows(IOException::class.java) { cancelled.execute() }
        }
    }
    @Test fun responsesSseAndRequest() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"type\":\"response.output_text.delta\",\n data-invalid\n data-invalid\n\"delta\":\"你好\"}\n\n".replace("\n data-invalid", "").replace("\n\"delta", "\ndata: \"delta") + "data: {\"type\":\"response.completed\",\"response\":{\"status\":\"completed\",\"output\":[]}}\n\n"))
            val client = AiClient(allowHttpForTests = true)
            val call = client.newCall(AiConnection(server.url("/").toString(), "model", AiProtocol.RESPONSES), "test-key", listOf(ChatTurn("user", "你好")))
            assertEquals("你好", client.readReply(call.execute()))
            val request = server.takeRequest()
            assertEquals("/v1/responses", request.path)
            assertEquals("Bearer test-key", request.getHeader("Authorization"))
            assertTrue(request.body.readUtf8().contains("\"store\":false"))
        }
    }
    @Test fun truncatedAndRedirectFail() {
        MockWebServer().use { server ->
            val client = AiClient(allowHttpForTests = true)
            for (response in listOf(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"content\":\"partial\"}}]}\n\n"), MockResponse().setResponseCode(302).setHeader("Location", "https://example.com"))) {
                server.enqueue(response)
                val call = client.newCall(AiConnection(server.url("/").toString(), "m", AiProtocol.CHAT_COMPLETIONS), "key", listOf(ChatTurn("user", "hello")))
                try { client.readReply(call.execute()); fail("Must reject") } catch (expected: IOException) { assertFalse(expected.message!!.contains("partial")) }
            }
            assertEquals(2, server.requestCount)
        }
    }
}
