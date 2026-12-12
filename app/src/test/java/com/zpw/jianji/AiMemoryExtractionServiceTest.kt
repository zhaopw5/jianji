package com.zpw.jianji

import com.zpw.jianji.core.ai.AiClient
import com.zpw.jianji.core.ai.AiConnection
import com.zpw.jianji.core.ai.AiMemoryExtractionService
import com.zpw.jianji.core.ai.AiMemoryKind
import com.zpw.jianji.core.ai.AiProtocol
import com.zpw.jianji.core.ai.MemoryExtractionResult
import com.zpw.jianji.core.ai.SavedConnection
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiMemoryExtractionServiceTest {
    private fun saved(server: MockWebServer) =
        SavedConnection(AiConnection(server.url("/v1").toString(), "memory-model", AiProtocol.CHAT_COMPLETIONS), "test-key")

    private fun chatBody(content: String): String = JSONObject()
        .put("choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", content))))
        .toString()

    @Test fun extractsCandidateLists() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(
                MockResponse().setHeader("Content-Type", "application/json")
                    .setBody(chatBody("""{"user":["喜欢先看结论"],"memory":["正在做简记 App"]}"""))
            )
            val service = AiMemoryExtractionService(AiClient(allowHttpForTests = true), allowHttpForTests = true)
            val result = service.extract(saved(server), "我喜欢先看结论", "好的，以后先给结论。")
            assertTrue(result is MemoryExtractionResult.Success)
            val candidates = (result as MemoryExtractionResult.Success).candidates
            assertEquals(AiMemoryKind.USER, candidates[0].kind)
            assertEquals("喜欢先看结论", candidates[0].text)
            assertEquals(AiMemoryKind.MEMORY, candidates[1].kind)
            val body = server.takeRequest().body.readUtf8()
            assertTrue(body.contains("extract_memory_candidates"))
            assertTrue(body.contains("我喜欢先看结论"))
            assertTrue(!body.contains("test-key"))
        }
    }

    @Test fun invalidJsonReturnsFailure() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody("not json")))
            val service = AiMemoryExtractionService(AiClient(allowHttpForTests = true), allowHttpForTests = true)
            val result = service.extract(saved(server), "问题", "回答")
            assertTrue(result is MemoryExtractionResult.Failure)
        }
    }
}
