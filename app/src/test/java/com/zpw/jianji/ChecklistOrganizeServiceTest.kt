package com.zpw.jianji

import com.zpw.jianji.core.ai.*
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.prototype.organizeSourceText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChecklistOrganizeServiceTest {
    @get:Rule val temp = TemporaryFolder()

    private val contractJson = """{"title":"科研与生活","sections":[{"title":"科研","items":[{"text":"读三篇论文"}]}],"referenceNotes":[],"uncertainItems":[]}"""
    private val sourceText = "PRIVATE 原文：明天买低脂牛奶；读三篇论文"

    private fun entry(text: String = sourceText, locked: Boolean = false, date: java.time.LocalDate? = null) =
        PreviewEntry("record-1", date, blocks = listOf(DocumentBlock.Text(text)), locked = locked)

    private fun saved(server: MockWebServer, protocol: AiProtocol) =
        SavedConnection(AiConnection(server.url("/v1").toString(), "organize-model", protocol), "test-secret-key")

    private fun service(
        client: AiClient = AiClient(allowHttpForTests = true),
        diagnostics: DiagnosticStore? = null,
        hooks: OrganizeHooks? = null
    ) = ChecklistOrganizeService(client, diagnostics, allowHttpForTests = true, hooks = hooks ?: OrganizeHooks())

    private fun observedClient(onRead: () -> Unit): AiClient = AiClient(
        OkHttpClient.Builder().addInterceptor { chain ->
            val response = chain.proceed(chain.request())
            val body = response.body ?: return@addInterceptor response
            response.newBuilder().body(ObservedBody(body, onRead)).build()
        }.build(),
        allowHttpForTests = true
    )

    private fun chatBody(content: String): String = JSONObject().put(
        "choices", JSONArray().put(JSONObject().put("message", JSONObject().put("content", content)))
    ).toString()

    private fun responsesBody(text: String): String = JSONObject().put(
        "status", "completed"
    ).put("output", JSONArray().put(JSONObject().put("content", JSONArray().put(
        JSONObject().put("type", "output_text").put("text", text)
    )))).toString()

    @Test fun refinementSendsPreviousResultAndInstruction() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(contractJson)))
            val previous = OrganizedChecklist(
                title = "待办",
                sections = listOf(OrganizedSection("生活", listOf(OrganizedItem("买牛奶")))),
                referenceNotes = emptyList(),
                uncertainItems = emptyList()
            )
            val result = service().organize(
                saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true,
                previous = previous, refineInstruction = "任务还是太多了，合并一些"
            )
            assertTrue(result is OrganizeResult.Success)
            val body = server.takeRequest().body.readUtf8()
            assertTrue(body.contains("refine_checklist"))
            assertTrue(body.contains("任务还是太多了，合并一些"))
            assertTrue(body.contains("previousSections"))
        }
    }

    @Test fun markdownFenceAroundJsonIsAccepted() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(
                chatBody("好的，整理结果如下：\n```json\n$contractJson\n```\n如需调整请告诉我。")
            ))
            val result = service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertTrue(result is OrganizeResult.Success)
            assertEquals(1, (result as OrganizeResult.Success).checklist.sections.single().items.size)
        }
    }

    @Test fun chatCompletionsSendsIndependentSystemAndUserTurns() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(contractJson)))
            val result = service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertTrue(result is OrganizeResult.Success)
            val request = server.takeRequest()
            assertEquals("/v1/chat/completions", request.path)
            assertEquals("Bearer test-secret-key", request.getHeader("Authorization"))
            val rawBody = request.body.readUtf8()
            val body = JSONObject(rawBody)
            assertFalse(body.has("instructions"))
            val messages = body.getJSONArray("messages")
            assertEquals(2, messages.length())
            assertEquals("system", messages.getJSONObject(0).getString("role"))
            assertTrue(messages.getJSONObject(0).getString("content").contains("待办整理器"))
            assertEquals("user", messages.getJSONObject(1).getString("role"))
            val user = JSONObject(messages.getJSONObject(1).getString("content"))
            assertEquals(1, user.getInt("version"))
            assertEquals("organize_checklist", user.getString("task"))
            assertEquals(sourceText, user.getString("sourceText"))
            assertFalse(rawBody.contains("<image"))
        }
    }

    @Test fun responsesUsesOrganizeInstructionsAndOnlyUserInput() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(responsesBody(contractJson)))
            val result = service().organize(saved(server, AiProtocol.RESPONSES), entry(), true)
            assertTrue(result is OrganizeResult.Success)
            val request = server.takeRequest()
            assertEquals("/v1/responses", request.path)
            val body = JSONObject(request.body.readUtf8())
            assertFalse(body.has("messages"))
            assertEquals(ChecklistOrganizeService.SYSTEM_PROMPT, body.getString("instructions"))
            assertFalse(body.getString("instructions").contains("请根据用户主动提供的聊天内容回答"))
            assertEquals(false, body.getBoolean("store"))
            val input = body.getJSONArray("input")
            assertEquals(1, input.length())
            assertEquals("user", input.getJSONObject(0).getString("role"))
            assertEquals(sourceText, JSONObject(input.getJSONObject(0).getString("content")).getString("sourceText"))
        }
    }

    @Test fun sourceTextFiltersBlankTextAndMatchesSharedExtraction() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(contractJson)))
            val blocks = listOf(
                DocumentBlock.Picture("start.jpg"),
                DocumentBlock.Text(""),
                DocumentBlock.Text("第一段"),
                DocumentBlock.Picture("middle.jpg"),
                DocumentBlock.Text("   "),
                DocumentBlock.Text("第二段"),
                DocumentBlock.Picture("end.jpg")
            )
            val entry = PreviewEntry("record-source", null, blocks = blocks)
            service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry, true)
            val raw = server.takeRequest().body.readUtf8()
            val source = JSONObject(JSONObject(raw).getJSONArray("messages").getJSONObject(1).getString("content")).getString("sourceText")
            assertEquals("第一段\n\n第二段", source)
            assertEquals(source, blocks.organizeSourceText())
        }
    }

    @Test fun invalidJsonAndUnknownFieldsAreRejected() = runBlocking {
        MockWebServer().use { server ->
            val invalid = """{"title":"x","sections":[],"referenceNotes":[],"uncertainItems":[],"completed":true}"""
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(invalid)))
            val result = service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertTrue(result is OrganizeResult.Failure)
            assertEquals(OrganizeFailureCode.SCHEMA_ERROR, (result as OrganizeResult.Failure).code)
        }
    }

    @Test fun strictParserRejectsDuplicateKeys() = runBlocking {
        MockWebServer().use { server ->
            val duplicate = """{"title":"x","title":"y","sections":[],"referenceNotes":[],"uncertainItems":[]}"""
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(duplicate)))
            val result = service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertEquals(OrganizeFailureCode.INVALID_JSON, (result as OrganizeResult.Failure).code)
        }
    }

    @Test fun malformedAndEmptyResponsesAreRejected() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody("not-json")))
            val malformed = service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertEquals(OrganizeFailureCode.INVALID_JSON, (malformed as OrganizeResult.Failure).code)

            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody("")))
            val empty = service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertEquals(OrganizeFailureCode.EMPTY_RESPONSE, (empty as OrganizeResult.Failure).code)
        }
    }

    @Test fun overLimitContractDataIsRejected() = runBlocking {
        MockWebServer().use { server ->
            val tooLongItem = "x".repeat(501)
            val contract = """{"title":"x","sections":[{"title":"工作","items":[{"text":"$tooLongItem"}]}],"referenceNotes":[],"uncertainItems":[]}"""
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(contract)))
            val result = service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertEquals(OrganizeFailureCode.SCHEMA_ERROR, (result as OrganizeResult.Failure).code)
        }
    }

    @Test fun readsOnIoAndClosesResponseOnSuccess() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json")
                .setBodyDelay(100, TimeUnit.MILLISECONDS).setBody(chatBody(contractJson)))
            val readThread = AtomicReference<Thread>()
            val closed = AtomicBoolean(false)
            val result = service(hooks = OrganizeHooks(
                onReadThread = { readThread.set(it) },
                onResponseClosed = { closed.set(true) }
            )).organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertTrue(result is OrganizeResult.Success)
            assertNotNull(readThread.get())
            assertNotEquals(Thread.currentThread().name, readThread.get().name)
            assertTrue(closed.get())
        }
    }

    private suspend fun <T> delayedServer(block: suspend (MockWebServer) -> T): T {
        val server = MockWebServer()
        try {
            return block(server)
        } finally {
            // The response body is intentionally delayed; give its worker time to finish after
            // the client cancels, but never let cleanup replace the cancellation assertions.
            runCatching { server.shutdown() }
        }
    }

    @Test fun cancellingDuringBodyReadCancelsUnderlyingCallPromptly() = runBlocking {
        delayedServer { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json")
                .setBodyDelay(5, TimeUnit.SECONDS).setBody(chatBody(contractJson)))
            val callRef = AtomicReference<okhttp3.Call>()
            val bodyStarted = CountDownLatch(1)
            val closed = CountDownLatch(1)
            var cancelled: CancellationException? = null
            val job = launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    service(
                        client = observedClient { bodyStarted.countDown() },
                        hooks = OrganizeHooks(onCall = { callRef.set(it) }, onResponseClosed = { closed.countDown() })
                    ).organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true, timeoutMs = 10_000)
                } catch (e: CancellationException) {
                    cancelled = e
                }
            }
            server.takeRequest(2, TimeUnit.SECONDS)
            assertTrue("真实网络正文读取必须已经开始", bodyStarted.await(1, TimeUnit.SECONDS))
            assertNotNull(callRef.get())
            val cancelStarted = System.nanoTime()
            job.cancelAndJoin()
            val elapsedMs = (System.nanoTime() - cancelStarted) / 1_000_000
            assertTrue("取消耗时 ${elapsedMs}ms，应小于 1 秒", elapsedMs < 1_000)
            assertTrue(callRef.get().isCanceled())
            assertNotNull(cancelled)
            assertTrue("取消后 Response 必须关闭", closed.await(1, TimeUnit.SECONDS))
        }
    }

    @Test fun timeoutDuringBodyReadReturnsPromptlyAndCancelsCall() = runBlocking {
        delayedServer { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json")
                .setBodyDelay(5, TimeUnit.SECONDS).setBody(chatBody(contractJson)))
            val callRef = AtomicReference<okhttp3.Call>()
            val bodyStarted = CountDownLatch(1)
            val closed = CountDownLatch(1)
            val resultRef = AtomicReference<OrganizeResult>()
            val startedAt = System.nanoTime()
            val job = launch(kotlinx.coroutines.Dispatchers.IO) {
                resultRef.set(service(
                    client = observedClient { bodyStarted.countDown() },
                    hooks = OrganizeHooks(onCall = { callRef.set(it) }, onResponseClosed = { closed.countDown() })
                ).organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true, timeoutMs = 100))
            }
            server.takeRequest(2, TimeUnit.SECONDS)
            assertTrue("真实网络正文读取必须已经开始", bodyStarted.await(1, TimeUnit.SECONDS))
            job.join()
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
            assertTrue("超时耗时 ${elapsedMs}ms，不能等待完整 5 秒正文", elapsedMs < 1_000)
            assertEquals(OrganizeFailureCode.TIMEOUT, (resultRef.get() as OrganizeResult.Failure).code)
            assertNotNull(callRef.get())
            assertTrue(callRef.get().isCanceled())
            assertTrue("超时后 Response 必须关闭", closed.await(1, TimeUnit.SECONDS))
        }
    }

    @Test fun networkFailureIsClassifiedAsNetworkError() = runBlocking {
        MockWebServer().use { server ->
            val target = saved(server, AiProtocol.CHAT_COMPLETIONS)
            server.shutdown()
            val result = service().organize(target, entry(), true)
            val failure = result as OrganizeResult.Failure
            assertEquals(OrganizeFailureCode.NETWORK_ERROR, failure.code)
            assertFalse(failure.message.contains("test-secret-key"))
            assertFalse(failure.message.contains("PRIVATE"))
        }
    }

    @Test fun httpErrorIsReportedWithoutServerPayload() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(500).setBody("PRIVATE server payload test-secret-key"))
            val result = service().organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            val failure = result as OrganizeResult.Failure
            assertEquals(OrganizeFailureCode.HTTP_ERROR, failure.code)
            assertFalse(failure.message.contains("PRIVATE"))
            assertFalse(failure.message.contains("test-secret-key"))
        }
    }

    @Test fun inputLimitAndEncryptedRecordsNeverSendARequest() = runBlocking {
        MockWebServer().use { server ->
            val tooLong = service().organize(
                saved(server, AiProtocol.CHAT_COMPLETIONS),
                entry("x".repeat(10_001)),
                true
            )
            assertEquals(OrganizeFailureCode.INPUT_TOO_LONG, (tooLong as OrganizeResult.Failure).code)
            val encrypted = service().organize(
                saved(server, AiProtocol.CHAT_COMPLETIONS),
                entry("private text", locked = true),
                true
            )
            assertEquals(OrganizeFailureCode.ENCRYPTED_RECORD, (encrypted as OrganizeResult.Failure).code)
            assertEquals(0, server.requestCount)
        }
    }

    @Test fun diagnosticsDoNotContainKeySourceOrModelContent() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(chatBody(contractJson)))
            val logFile = File(temp.root, "organize.tsv")
            val diagnostics = DiagnosticStore(logFile) { System.currentTimeMillis() }
            val result = service(diagnostics = diagnostics).organize(saved(server, AiProtocol.CHAT_COMPLETIONS), entry(), true)
            assertTrue(result is OrganizeResult.Success)
            val exported = diagnostics.export("test", 35)
            assertFalse(exported.contains("test-secret-key"))
            assertFalse(exported.contains("PRIVATE 原文"))
            assertFalse(exported.contains("读三篇论文"))
            assertFalse(exported.contains(contractJson))
        }
    }

    @Test fun consentIsRequiredBeforeAnyRequest() = runBlocking {
        MockWebServer().use { server ->
            val saved = saved(server, AiProtocol.CHAT_COMPLETIONS)
            val notice = service().requestNotice(saved)
            assertTrue(notice.contains(server.url("/v1/chat/completions").toString()))
            assertFalse(notice.contains(sourceText))
            val result = service().organize(saved, entry(), false)
            assertEquals(OrganizeFailureCode.CONSENT_REQUIRED, (result as OrganizeResult.Failure).code)
            assertEquals(0, server.requestCount)
        }
    }
}

private class ObservedBody(
    private val delegate: ResponseBody,
    private val onRead: () -> Unit
) : ResponseBody() {
    override fun contentType() = delegate.contentType()
    override fun contentLength() = delegate.contentLength()
    override fun source(): BufferedSource {
        val source = object : ForwardingSource(delegate.source()) {
            private var signaled = false
            override fun read(sink: Buffer, byteCount: Long): Long {
                if (!signaled) {
                    signaled = true
                    onRead()
                }
                // No artificial gate: the actual network body delay must be what blocks this read.
                return super.read(sink, byteCount)
            }
        }
        return source.buffer()
    }
}
