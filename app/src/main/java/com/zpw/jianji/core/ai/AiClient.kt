package com.zpw.jianji.core.ai

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class AiFailure(message: String) : IOException(message)

class AiClient(client: OkHttpClient = OkHttpClient(), private val allowHttpForTests: Boolean = false) {
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false)
        .callTimeout(120, TimeUnit.SECONDS).connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS).build()

    fun newCall(connection: AiConnection, apiKey: String, messages: List<ChatTurn>): Call {
        val endpoint = resolveEndpoint(connection, allowHttpForTests)
        require(apiKey.isNotBlank() && apiKey.length <= 8192 && apiKey.all { it.code in 33..126 }) { "API Key 格式无效" }
        require(messages.isNotEmpty() && messages.size <= 100 && messages.sumOf { it.content.length.toLong() } <= 200_000) { "聊天内容过长或为空" }
        val input = JSONArray()
        messages.forEach {
            require(it.role in setOf("user", "assistant", "system") && it.content.isNotBlank() && it.content.length <= 50_000) { "聊天消息无效" }
            input.put(JSONObject().put("role", it.role).put("content", it.content))
        }
        val body = JSONObject().put("model", connection.model.trim()).put("stream", true)
        if (connection.protocol == AiProtocol.RESPONSES) body.put("input", input).put("store", false).put("instructions", "请根据用户主动提供的聊天内容回答。你无法访问用户的日记或随手记。")
        else body.put("messages", input)
        return http.newCall(Request.Builder().url(endpoint).header("Authorization", "Bearer $apiKey")
            .header("Accept", "text/event-stream").post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build())
    }

    fun readReply(response: Response): String = response.use {
        try {
            if (!it.isSuccessful) throw AiFailure(when (it.code) {
                401, 403 -> "认证或权限失败（HTTP ${it.code}），请检查密钥、分组和模型权限。"
                404 -> "接口或模型不存在（HTTP 404），请检查地址和协议。"
                429 -> "请求限流或额度不足（HTTP 429），请稍后重试或检查额度。"
                in 300..399 -> "服务返回了重定向，为保护密钥未跟随；请填写最终 API 地址。"
                else -> "服务请求失败（HTTP ${it.code}），请检查模型与服务状态。"
            })
            val body = it.body ?: throw IOException("AI 返回空响应")
            val source = body.source()
            val buffer = okio.Buffer()
            var count = 0L
            while (true) {
                val n = source.read(buffer, 8192)
                if (n == -1L) break
                count += n
                if (count > 2 * 1024 * 1024) throw IOException("AI 响应超过大小限制")
            }
            val text = buffer.readUtf8()
            val reply = if (body.contentType()?.subtype?.contains("event-stream") == true || text.trimStart().startsWith("data:")) parseEvents(text) else extract(JSONObject(text))
            if (reply.isBlank()) throw IOException("AI 未返回可显示的文字")
            reply
        } catch (e: AiFailure) { throw e }
        catch (e: Exception) {
            // Never expose server payloads, parser messages, request URLs or credentials.
            throw AiFailure("AI 响应失败或不完整，请检查服务配置后重试")
        }
    }

    private fun extract(obj: JSONObject): String {
        check(!obj.has("error") && obj.optString("status") !in setOf("failed", "incomplete", "cancelled"))
        val out = StringBuilder()
        val choices = obj.optJSONArray("choices")
        if (choices != null) for (i in 0 until choices.length()) {
            val choice = choices.getJSONObject(i)
            check(choice.optString("finish_reason") !in setOf("length", "content_filter"))
            val msg = choice.optJSONObject("message") ?: choice.optJSONObject("delta") ?: continue
            check(msg.isNull("refusal"))
            out.append(msg.optString("content", ""))
        }
        val output = obj.optJSONArray("output")
        if (output != null) for (i in 0 until output.length()) {
            val parts = output.getJSONObject(i).optJSONArray("content") ?: continue
            for (j in 0 until parts.length()) {
                val part = parts.getJSONObject(j)
                check(part.optString("type") != "refusal")
                if (part.optString("type") == "output_text") out.append(part.optString("text"))
            }
        }
        return out.toString()
    }

    private fun parseEvents(text: String): String {
        val out = StringBuilder()
        var done = false
        val data = mutableListOf<String>()
        fun dispatch() {
            if (data.isEmpty()) return
            val raw = data.joinToString("\n")
            data.clear()
            if (raw == "[DONE]") { done = true; return }
            val obj = JSONObject(raw)
            val type = obj.optString("type")
            check(type !in setOf("error", "response.failed", "response.incomplete") && !type.contains("refusal") && !obj.has("error"))
            when (type) {
                "response.output_text.delta" -> out.append(obj.optString("delta"))
                "response.completed" -> {
                    val fallback = extract(obj.getJSONObject("response"))
                    if (out.isEmpty()) out.append(fallback)
                    done = true
                }
                else -> out.append(extract(obj))
            }
        }
        text.lineSequence().forEach { line ->
            if (line.isEmpty()) dispatch()
            else if (line.startsWith("data:")) data.add(line.substring(5).removePrefix(" "))
        }
        dispatch()
        check(done)
        return out.toString()
    }
}
