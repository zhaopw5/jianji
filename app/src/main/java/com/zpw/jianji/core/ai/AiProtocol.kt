package com.zpw.jianji.core.ai

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class AiProtocol { CHAT_COMPLETIONS, RESPONSES }
data class AiConnection(val baseUrl: String, val model: String, val protocol: AiProtocol)
data class ChatTurn(val role: String, val content: String)

fun endpointUrl(connection: AiConnection): String = resolveEndpoint(connection, false)

internal fun resolveModelsEndpoint(baseUrl: String, allowHttp: Boolean): String {
    val url = baseUrl.trim().toHttpUrlOrNull() ?: error("服务地址格式无效")
    require(url.isHttps || (allowHttp && url.host in setOf("localhost", "127.0.0.1", "::1"))) { "服务地址必须使用 HTTPS" }
    require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null) { "服务地址不能包含凭据、查询或片段" }
    var path = url.encodedPath.trimEnd('/')
    for (suffix in listOf("/responses", "/chat/completions")) {
        if (path.endsWith(suffix)) { path = path.removeSuffix(suffix); break }
    }
    val modelsPath = when {
        path.isEmpty() -> "/models"
        path.endsWith("/models") -> path
        else -> "$path/models"
    }
    return url.newBuilder().encodedPath(modelsPath).build().toString()
}

internal fun resolveEndpoint(connection: AiConnection, allowHttp: Boolean): String {
    val url = connection.baseUrl.trim().toHttpUrlOrNull() ?: error("服务地址格式无效")
    require(url.isHttps || (allowHttp && url.host in setOf("localhost", "127.0.0.1", "::1"))) { "服务地址必须使用 HTTPS" }
    require(url.username.isEmpty() && url.password.isEmpty() && url.query == null && url.fragment == null) { "服务地址不能包含凭据、查询或片段" }
    require(connection.model.isNotBlank() && connection.model.length <= 200 && connection.model.none { it.isISOControl() }) { "模型名称无效" }
    val suffix = if (connection.protocol == AiProtocol.RESPONSES) "responses" else "chat/completions"
    val path = url.encodedPath.trimEnd('/')
    val isEndpoint = path.endsWith("/responses") || path.endsWith("/chat/completions")
    require(!isEndpoint || path.endsWith("/$suffix")) { "接口路径与所选协议不匹配" }
    return url.newBuilder().encodedPath(if (isEndpoint) path else (if (path.isEmpty()) "/v1" else path) + "/" + suffix).build().toString()
}
