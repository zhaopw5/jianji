package com.zpw.jianji.core.ai

import android.content.Context
import okhttp3.*
import java.io.File
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.time.Instant
import java.util.UUID

class DiagnosticStore(private val file: File, private val now: () -> Long = System::currentTimeMillis) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "ai-diagnostics.tsv"))
    companion object { private val lock = Any(); const val MAX_BYTES = 512 * 1024; const val MAX_LINES = 500; const val DAYS = 7L * 86400000 }
    private fun retained(): List<String> {
        if (!file.exists()) return emptyList()
        if (file.length() > MAX_BYTES * 2) { file.delete(); return emptyList() }
        return file.readLines().filter { line ->
            val stamp = line.substringBefore('\t').toLongOrNull()
            stamp != null && stamp in (now() - DAYS)..now()
        }.takeLast(MAX_LINES)
    }
    private fun write(lines: List<String>) {
        file.parentFile?.mkdirs()
        val bounded = lines.takeLast(MAX_LINES).toMutableList()
        while (bounded.joinToString("\n").toByteArray(Charsets.UTF_8).size > MAX_BYTES) bounded.removeAt(0)
        file.writeText(bounded.joinToString("\n", postfix = if (bounded.isEmpty()) "" else "\n"))
    }
    // Called only with structured metadata by DiagnosticTrace, never with response bodies.
    fun append(id: String, elapsed: Long, stage: String, fields: String) = synchronized(lock) {
        write(retained() + "${now()}\t$id\t${elapsed}ms\t$stage\t$fields")
    }
    fun export(version: String, sdk: Int): String = synchronized(lock) {
        val lines = retained(); write(lines)
        "简记 AI 诊断日志 / format=1\napp=$version androidSdk=$sdk exportedAt=${Instant.ofEpochMilli(now())}\n" +
            "不包含密钥、请求/响应正文、原始错误消息。包含服务器域名与脱敏模型。时间为 UTC；相同 requestId 属于同一请求。\n" +
            "阶段：validation 校验；dns 域名解析；connect TCP；tls 安全连接；http 响应；parse 解析；success 成功；failure 失败；cancel 取消。\n" +
            "epochMillis\trequestId\telapsed\tstage\tdetails\n" +
            if (lines.isEmpty()) "（暂无日志，请先重新测试连接）\n" else lines.joinToString("\n", postfix = "\n")
    }
    fun clear() = synchronized(lock) { check(!file.exists() || file.delete()) { "日志清除失败" } }
}

class DiagnosticTrace(private val store: DiagnosticStore?, private val secret: String = "") {
    val id: String = UUID.randomUUID().toString().take(12)
    private val started = System.nanoTime()
    private fun clean(value: String): String {
        val redacted = if (secret.isNotEmpty()) value.replace(secret, "[redacted]") else value
        return redacted.replace(Regex("(?i)(sk-|bearer\\s+)[a-z0-9_./+=-]+"), "[redacted]")
            .replace(Regex("[\\t\\r\\n]"), " ").take(160)
    }
    fun event(stage: String, vararg fields: Pair<String, Any>) {
        try { store?.append(id, (System.nanoTime() - started) / 1_000_000, stage,
            fields.joinToString(" ") { "${it.first}=${clean(it.second.toString())}" }) } catch (_: Exception) { /* diagnostics cannot break a request */ }
    }
    fun begin(connection: AiConnection, url: HttpUrl, testing: Boolean) {
        val model = connection.model.takeIf { it.matches(Regex("[a-zA-Z0-9._:/-]{1,100}")) } ?: "[redacted]"
        event("start", "purpose" to if (testing) "connection_test" else "chat", "protocol" to connection.protocol.name,
            "host" to url.host, "port" to url.port, "endpoint" to if (connection.protocol == AiProtocol.RESPONSES) "responses" else "chat/completions",
            "customPrefix" to (url.encodedPath !in setOf("/v1/responses", "/responses", "/v1/chat/completions", "/chat/completions")), "model" to model)
    }
    fun failure(error: Throwable, cancelled: Boolean = false) = event(if (cancelled) "cancel" else "failure", "reason" to when {
        cancelled -> "cancelled"
        error is AiFailure -> error.reason
        error is java.net.UnknownHostException -> "dns_failed"
        error is javax.net.ssl.SSLException -> "tls_failed"
        error is java.net.SocketTimeoutException || error is java.io.InterruptedIOException -> "timeout"
        error is java.net.ConnectException -> "connect_failed"
        error is IOException -> "network_io"
        else -> "unexpected_failure"
    })
    fun listener() = object : EventListener() {
        override fun dnsStart(call: Call, domainName: String) = event("dns_start")
        override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) = event("dns_end", "addressCount" to inetAddressList.size)
        override fun connectStart(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy) = event("connect_start")
        override fun connectEnd(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?) = event("connect_end", "transport" to (protocol?.toString() ?: "unknown"))
        override fun connectFailed(call: Call, inetSocketAddress: InetSocketAddress, proxy: Proxy, protocol: Protocol?, ioe: IOException) = failure(ioe, call.isCanceled())
        override fun secureConnectStart(call: Call) = event("tls_start")
        override fun secureConnectEnd(call: Call, handshake: Handshake?) = event("tls_end", "version" to (handshake?.tlsVersion?.javaName ?: "unknown"))
        override fun requestHeadersEnd(call: Call, request: Request) = event("request_sent")
        override fun responseHeadersEnd(call: Call, response: Response) = event("http", "status" to response.code, "media" to mediaCategory(response.header("Content-Type")))
        override fun callFailed(call: Call, ioe: IOException) = failure(ioe, call.isCanceled())
    }
}

fun mediaCategory(value: String?): String = when {
    value == null -> "missing"
    value.startsWith("text/event-stream", ignoreCase = true) -> "sse"
    value.startsWith("application/json", ignoreCase = true) -> "json"
    value.startsWith("text/html", ignoreCase = true) -> "html"
    else -> "other"
}
