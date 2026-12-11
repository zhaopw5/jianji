package com.zpw.jianji

import com.zpw.jianji.core.ai.*
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotePolishServiceTest {
    private val sourceText = "今天去了超市，买了牛奶。顺便想到周末可以读论文。"
    private val contractJson = """{"title":"周末安排","body":"今天去了超市，买了牛奶。\n\n- 周末读论文"}"""

    private fun entry(text: String = sourceText) =
        PreviewEntry("note-1", null, blocks = listOf(DocumentBlock.Text(text)), locked = false)

    private fun saved(server: MockWebServer) =
        SavedConnection(AiConnection(server.url("/v1").toString(), "polish-model", AiProtocol.CHAT_COMPLETIONS), "test-secret-key")

    private fun chatBody(content: String): String = JSONObject().put(
        "choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", content)))
    ).toString()

    private fun service() = NotePolishService(AiClient(allowHttpForTests = true), allowHttpForTests = true)

    @Test fun refineSendsPreviousResultAndInstruction() = runBlocking {
        MockWebServer().use { server ->
            val refined = """{"title":"周末安排","body":"买牛奶。"}"""
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(refined)))
            val result = service().refine(
                saved(server), entry(),
                consentConfirmed = true,
                previous = com.zpw.jianji.core.ai.PolishedNote("周末", "买牛奶；周末读论文。"),
                instruction = "字数还是太多了，再短一点",
                condense = true
            )
            assertTrue(result is PolishResult.Success)
            val body = server.takeRequest().body.readUtf8()
            assertTrue(body.contains("refine_condense"))
            assertTrue(body.contains("字数还是太多了，再短一点"))
            assertTrue(body.contains("previousBody"))
        }
    }

    @Test fun condenseUsesCondenseTaskAndReturnsShorterBody() = runBlocking {
        MockWebServer().use { server ->
            val condensed = """{"title":"周末安排","body":"买牛奶；周末读论文。"}"""
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(condensed)))
            val result = service().condense(saved(server), entry(), consentConfirmed = true)
            assertTrue(result is PolishResult.Success)
            assertEquals("买牛奶；周末读论文。", (result as PolishResult.Success).note.body)
            val body = server.takeRequest().body.readUtf8()
            assertTrue(body.contains("condense_note"))
            assertTrue(body.contains("笔记精简器"))
        }
    }

    @Test fun returnsPolishedTitleAndBodyAndSendsOnlyBodyText() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(contractJson)))
            val result = service().polish(saved(server), entry(), consentConfirmed = true)
            assertTrue(result is PolishResult.Success)
            val note = (result as PolishResult.Success).note
            assertEquals("周末安排", note.title)
            assertTrue(note.body.contains("周末读论文"))
            val request = server.takeRequest()
            assertEquals("/v1/chat/completions", request.path)
            val body = request.body.readUtf8()
            assertTrue(body.contains("polish_note"))
            assertTrue(body.contains("今天去了超市"))
            assertFalse(body.contains("test-secret-key"))
        }
    }

    @Test fun invalidJsonFailsWithoutSaving() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody("not json")))
            val result = service().polish(saved(server), entry(), consentConfirmed = true)
            assertTrue(result is PolishResult.Failure)
            assertEquals(OrganizeFailureCode.INVALID_JSON, (result as PolishResult.Failure).code)
        }
    }

    @Test fun rejectsDiaryAndEncryptedAndChecklist() = runBlocking {
        MockWebServer().use { server ->
            val diary = PreviewEntry("d", java.time.LocalDate.now(), blocks = listOf(DocumentBlock.Text(sourceText)))
            val locked = PreviewEntry("l", null, blocks = listOf(DocumentBlock.Text(sourceText)), locked = true)
            val checklist = PreviewEntry("c", null, blocks = listOf(DocumentBlock.Checklist()))
            assertEquals(OrganizeFailureCode.NOT_ORDINARY_NOTE, (service().polish(saved(server), diary, true) as PolishResult.Failure).code)
            assertEquals(OrganizeFailureCode.ENCRYPTED_RECORD, (service().polish(saved(server), locked, true) as PolishResult.Failure).code)
            assertEquals(OrganizeFailureCode.NOT_ORDINARY_NOTE, (service().polish(saved(server), checklist, true) as PolishResult.Failure).code)
        }
    }
}
