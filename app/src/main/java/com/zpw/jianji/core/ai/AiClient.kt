package com.zpw.jianji.core.ai

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class AiFailure(message: String, val reason: String = "protocol_failure") : IOException(message)

class AiClient(client: OkHttpClient = OkHttpClient(), private val allowHttpForTests: Boolean = false) {
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false)
        .callTimeout(120, TimeUnit.SECONDS).connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS).build()

    fun newCall(connection: AiConnection, apiKey: String, messages: List<ChatTurn>, trace: DiagnosticTrace? = null, testing: Boolean = false): Call {
        val endpoint = resolveEndpoint(connection, allowHttpForTests)
        require(apiKey.isNotBlank() && apiKey.length <= 8192 && apiKey.all { it.code in 33..126 }) { "API Key 格式无效" }
        require(messages.isNotEmpty() && messages.size <= 100 && messages.sumOf { it.content.length.toLong() } <= 200_000) { "聊天内容过长或为空" }
        val systemTurns = messages.filter { it.role == "system" }
        require(systemTurns.size <= 1) { "最多只能有一条 system 消息" }
        val allInput = JSONArray()
        val responseInput = JSONArray()
        messages.forEach {
            require(it.role in setOf("user", "assistant", "system") && it.content.isNotBlank() && it.content.length <= 50_000) { "聊天消息无效" }
            val turn = JSONObject().put("role", it.role).put("content", it.content)
            allInput.put(turn)
            if (it.role != "system") responseInput.put(turn)
        }
        val body = JSONObject().put("model", connection.model.trim()).put("stream", true)
        if (connection.protocol == AiProtocol.RESPONSES) {
            body.put("input", responseInput).put("store", false)
                .put("instructions", systemTurns.singleOrNull()?.content ?: DEFAULT_CHAT_INSTRUCTIONS)
        } else body.put("messages", allInput)
        val request = Request.Builder().url(endpoint).tag(DiagnosticTrace::class.java, trace).header("Authorization", "Bearer $apiKey")
            .header("Accept", "text/event-stream").post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        trace?.begin(connection, request.url, testing)
        return (if (trace == null) http else http.newBuilder().eventListener(trace.listener()).build()).newCall(request)
    }

    fun modelsCall(baseUrl: String, apiKey: String, allowHttpForTests: Boolean = this.allowHttpForTests): Call {
        val endpoint = resolveModelsEndpoint(baseUrl, allowHttpForTests)
        require(apiKey.length <= 8192 && apiKey.all { it.code in 33..126 }) { "API Key 格式无效" }
        val builder = Request.Builder().url(endpoint).header("Accept", "application/json")
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer $apiKey")
        return http.newCall(builder.get().build())
    }

    fun readModels(response: Response): List<String> = response.use {
        if (!it.isSuccessful) throw AiFailure(if (it.code == 404) "该服务没有提供模型列表，请手动填写模型 ID。" else "获取模型列表失败（HTTP ${it.code}），请检查地址、密钥和权限。", "models_http_${it.code}")
        val body = it.body ?: throw AiFailure("模型列表为空，请手动填写模型 ID。", "models_empty")
        val text = body.string()
        if (text.length > 2 * 1024 * 1024) throw AiFailure("模型列表过大，请手动填写模型 ID。", "models_too_large")
        val root = runCatching { JSONObject(text) }.getOrNull() ?: throw AiFailure("服务返回的模型列表格式无法识别，请手动填写。", "models_invalid")
        val array = root.optJSONArray("data") ?: root.optJSONArray("models") ?: throw AiFailure("该服务没有提供模型列表，请手动填写模型 ID。", "models_missing")
        val models = linkedSetOf<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { item.optString("name") }
            if (id.isNotBlank() && id.length <= 200 && id.none { c -> c.isISOControl() }) models.add(id)
        }
        if (models.isEmpty()) throw AiFailure("该服务没有返回可用模型，请手动填写模型 ID。", "models_empty")
        models.sorted()
    }

    private companion object {
        const val DEFAULT_CHAT_INSTRUCTIONS = "请根据用户主动提供的聊天内容回答。你无法访问用户的日记或随手记。"
    }

    fun readReply(response: Response): String = response.use {
        val trace = it.request.tag(DiagnosticTrace::class.java)
        var received = 0L
        try {
            trace?.event("response", "status" to it.code, "media" to mediaCategory(it.header("Content-Type")))
            if (!it.isSuccessful) throw AiFailure(when (it.code) {
                401, 403 -> "认证或权限失败（HTTP ${it.code}），请检查密钥、分组和模型权限。"
                404 -> "接口或模型不存在（HTTP 404），请检查地址和协议。"
                429 -> "请求限流或额度不足（HTTP 429），请稍后重试或检查额度。"
                in 300..399 -> "服务返回了重定向，为保护密钥未跟随；请填写最终 API 地址。"
                else -> "服务请求失败（HTTP ${it.code}），请检查模型与服务状态。"
            }, "http_${it.code}")
            val body = it.body ?: throw AiFailure("AI 返回空响应，请导出诊断日志。", "empty_response")
            val source = body.source()
            val buffer = okio.Buffer()
            var count = 0L
            while (true) {
                val n = source.read(buffer, 8192)
                if (n == -1L) break
                if (count == 0L) trace?.event("first_body_bytes")
                count += n
                received = count
                if (count > 2 * 1024 * 1024) throw AiFailure("AI 响应超过大小限制，请新建对话或缩短问题。", "response_too_large")
            }
            trace?.event("body_read", "bytes" to count)
            val text = buffer.readUtf8()
            val reply = if (body.contentType()?.subtype?.contains("event-stream") == true || text.trimStart().startsWith("data:")) parseEvents(text, trace) else {
                trace?.event("parse", "format" to if (text.trimStart().startsWith("<")) "html_or_xml" else "json")
                extract(JSONObject(text))
            }
            if (reply.isBlank()) throw AiFailure("AI 没有返回可显示的文字，请导出诊断日志。", "no_text")
            trace?.event("success", "textChars" to reply.length)
            reply
        } catch (e: AiFailure) { trace?.event("read_summary", "bytes" to received); trace?.failure(e); throw e }
        catch (e: Exception) {
            // Never expose server payloads, parser messages, request URLs or credentials.
            val reason = when (e) {
                is org.json.JSONException -> "invalid_json"
                is java.net.SocketTimeoutException, is java.io.InterruptedIOException -> "read_timeout"
                is IOException -> "stream_io"
                else -> "unexpected_parse_failure"
            }
            val failure = AiFailure("AI 响应读取或解析失败，请导出诊断日志（$reason）。", reason)
            trace?.event("read_summary", "bytes" to received)
            trace?.failure(failure)
            throw failure
        }
    }

    private fun extract(obj: JSONObject): String {
        if (obj.has("error") || obj.optString("status") in setOf("failed", "incomplete", "cancelled")) throw AiFailure("服务报告生成失败或不完整，请导出诊断日志。", "server_generation_failure")
        val out = StringBuilder()
        val choices = obj.optJSONArray("choices")
        if (choices != null) for (i in 0 until choices.length()) {
            val choice = choices.getJSONObject(i)
            if (choice.optString("finish_reason") in setOf("length", "content_filter")) throw AiFailure("生成被长度限制或内容过滤中断。", "generation_limit_or_filter")
            val msg = choice.optJSONObject("message") ?: choice.optJSONObject("delta") ?: continue
            if (!msg.isNull("refusal")) throw AiFailure("模型拒绝了本次请求。", "model_refusal")
            out.append(msg.stringOrEmpty("content"))
        }
        val output = obj.optJSONArray("output")
        if (output != null) for (i in 0 until output.length()) {
            val parts = output.getJSONObject(i).optJSONArray("content") ?: continue
            for (j in 0 until parts.length()) {
                val part = parts.getJSONObject(j)
                if (part.optString("type") == "refusal") throw AiFailure("模型拒绝了本次请求。", "model_refusal")
                if (part.optString("type") == "output_text") out.append(part.stringOrEmpty("text"))
            }
        }
        return out.toString()
    }

    private fun JSONObject.stringOrEmpty(key: String): String {
        val value = opt(key) ?: return ""
        return if (value === JSONObject.NULL) "" else value.toString()
    }

    private fun parseEvents(text: String, trace: DiagnosticTrace? = null): String {
        trace?.event("parse", "format" to "sse")
        var events = 0
        var lastType = "none"
        val out = StringBuilder()
        var done = false
        val data = mutableListOf<String>()
        fun dispatch() {
            if (data.isEmpty()) return
            val raw = data.joinToString("\n")
            data.clear()
            if (raw == "[DONE]") { done = true; return }
            events++
            val obj = JSONObject(raw)
            val type = obj.optString("type")
            lastType = when (type) {
                "response.output_text.delta", "response.completed", "response.failed", "response.incomplete", "response.created", "response.in_progress", "error" -> type
                else -> if (obj.has("choices")) "chat_chunk" else "other"
            }
            if (type in setOf("error", "response.failed", "response.incomplete") || type.contains("refusal") || obj.has("error"))
                throw AiFailure("服务返回失败事件，请导出诊断日志。", "server_event_failure")
            when (type) {
                "response.output_text.delta" -> out.append(obj.stringOrEmpty("delta"))
                "response.completed" -> {
                    val fallback = extract(obj.getJSONObject("response"))
                    if (out.isEmpty()) out.append(fallback)
                    done = true
                }
                else -> out.append(extract(obj))
            }
        }
        try {
        text.lineSequence().forEach { line ->
            if (line.isEmpty()) dispatch()
            else if (line.startsWith("data:")) data.add(line.substring(5).removePrefix(" "))
        }
        dispatch()
        if (!done) throw AiFailure("响应流已结束，但没有收到完成标记。请导出诊断日志。", "sse_missing_completion")
        return out.toString()
        } finally { trace?.event("sse_summary", "events" to events, "lastType" to lastType, "completed" to done, "textChars" to out.length) }
    }
}
