package com.zpw.jianji.feature.ai

import android.app.Application
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zpw.jianji.core.ai.*
import com.zpw.jianji.prototype.PreviewEntry
import kotlinx.coroutines.*
import okhttp3.Call
import java.util.UUID
import android.net.Uri
import android.os.Build
import com.zpw.jianji.BuildConfig

class ChatSession(val id: String = UUID.randomUUID().toString()) {
    var title by mutableStateOf("新对话")
    val turns = mutableStateListOf<ChatTurn>()
}

/**
 * All AI organize UI state is generation-guarded. A canceled or delayed old request may finish
 * after a newer request starts, but only the current generation may mutate visible state.
 */
internal class OrganizeRequestState {
    var busy by mutableStateOf(false)
        private set
    var preview by mutableStateOf<OrganizedChecklist?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var generation = 0L

    fun begin(): Long {
        generation++
        busy = true
        preview = null
        error = null
        return generation
    }

    fun cancel(): Long {
        generation++
        busy = false
        preview = null
        error = "已取消 AI 整理。"
        return generation
    }

    fun clear(): Long {
        generation++
        busy = false
        preview = null
        error = null
        return generation
    }

    fun reportError(message: String) { error = message }

    fun isCurrent(token: Long): Boolean = token == generation

    fun complete(token: Long, checklist: OrganizedChecklist) {
        if (!isCurrent(token)) return
        preview = checklist
        error = null
        busy = false
    }

    fun fail(token: Long, message: String) {
        if (!isCurrent(token)) return
        error = message
        busy = false
    }

    fun finish(token: Long) {
        if (isCurrent(token)) busy = false
    }
}

class AiViewModel(application: Application) : AndroidViewModel(application) {    private val store = ConnectionStore(application)
    private val client = AiClient()
    private val diagnostics = DiagnosticStore(application)
    private val organizeService = ChecklistOrganizeService(client, diagnostics)
    var logStatus by mutableStateOf<String?>(null)
        private set
    var logBusy by mutableStateOf(false)
        private set
    var saved by mutableStateOf<SavedConnection?>(null)
        private set
    var baseUrl by mutableStateOf("")
    var model by mutableStateOf("")
    var key by mutableStateOf("")
    var protocol by mutableStateOf(AiProtocol.RESPONSES)
    var draftConsent by mutableStateOf(false)
    var prompt by mutableStateOf("")
    var configStatus by mutableStateOf<String?>(null)
        private set
    var modelOptions by mutableStateOf<List<String>>(emptyList())
        private set
    var modelsBusy by mutableStateOf(false)
        private set
    private val organizeState = OrganizeRequestState()
    val organizeBusy: Boolean get() = organizeState.busy
    val organizePreview: OrganizedChecklist? get() = organizeState.preview
    val organizeError: String? get() = organizeState.error
    private var organizeJob: Job? = null
    private var pendingOrganizeConfig: SavedConnection? = null
    var chatStatus by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var configBusy by mutableStateOf(false)
        private set
    val sessions = mutableStateListOf<ChatSession>()
    var current by mutableStateOf(ChatSession())
        private set
    private var call: Call? = null
    private var requestId = 0
    private var job: Job? = null

    init {
        sessions.add(current)
        viewModelScope.launch {
            configBusy = true
            try { saved = withContext(Dispatchers.IO) { store.load() }; editConfig() }
            catch (e: IllegalStateException) { configStatus = e.message }
            finally { configBusy = false }
        }
    }
    fun editConfig() {
        val config = saved
        baseUrl = config?.connection?.baseUrl.orEmpty(); model = config?.connection?.model.orEmpty()
        protocol = config?.connection?.protocol ?: AiProtocol.RESPONSES; key = config?.apiKey.orEmpty()
        draftConsent = config != null
        modelOptions = emptyList()
    }
    fun preset(kind: String) {
        key = ""; model = ""; draftConsent = false; configStatus = null
        modelOptions = emptyList()
        baseUrl = when (kind) { "DeepSeek" -> "https://api.deepseek.com"; "OpenAI" -> "https://api.openai.com/v1"; else -> "" }
        protocol = if (kind == "DeepSeek") AiProtocol.CHAT_COMPLETIONS else AiProtocol.RESPONSES
    }
    fun clearModelOptions() { modelOptions = emptyList() }
    fun searchModels() {
        if (configBusy || busy || modelsBusy) return
        if (!draftConsent) { configStatus = "请先勾选确认接收地址，再搜索模型。"; return }
        val url = baseUrl.trim()
        val apiKey = key.trim()
        if (url.isBlank()) { configStatus = "请先填写服务地址。"; return }
        modelsBusy = true
        configStatus = null
        viewModelScope.launch {
            try {
                val models = withContext(Dispatchers.IO) {
                    client.modelsCall(url, apiKey).execute().let { client.readModels(it) }
                }
                modelOptions = models
                configStatus = if (apiKey.isBlank()) "找到 ${models.size} 个模型（本次未使用 API Key）。" else "找到 ${models.size} 个模型，可搜索选择或手动填写。"
            } catch (e: Exception) {
                modelOptions = emptyList()
                configStatus = (e.message ?: "获取模型列表失败，请手动填写模型 ID。") +
                    if (apiKey.isBlank()) " 该服务可能需要 API Key。" else ""
            } finally { modelsBusy = false }
        }
    }
    private fun checked(): SavedConnection {
        check(draftConsent) { "请先确认本次连接的接收服务与数据传输说明。" }
        val connection = AiConnection(baseUrl.trim(), model.trim(), protocol)
        // Build but do not execute: validation uses the very same rules as a real request.
        client.newCall(connection, key.trim(), listOf(ChatTurn("user", "你好")))
        return SavedConnection(connection, key.trim())
    }
    fun saveConfig() {
        if (configBusy || busy) return
        val config = try { checked() } catch (_: Exception) { configStatus = "请检查 HTTPS 地址、模型、密钥，并确认数据传输说明。"; return }
        configBusy = true
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { store.save(config) }; saved = config; configStatus = "连接已安全保存" }
            catch (e: IllegalStateException) { configStatus = e.message }
            finally { configBusy = false }
        }
    }
    fun clearConfig() {
        if (configBusy || busy) return
        configBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { store.clear() }; saved = null
                key = ""; draftConsent = false; configStatus = "已清除保存的连接和密钥"
                modelOptions = emptyList()
            } catch (e: IllegalStateException) { configStatus = e.message }
            finally { configBusy = false }
        }
    }
    fun testConnection() {
        if (configBusy || busy) return
        val config = try { checked() } catch (_: Exception) {
            DiagnosticTrace(diagnostics).event("validation", "result" to "invalid_config_or_consent")
            configStatus = "请检查 HTTPS 地址、模型、密钥，并确认数据传输说明。"; return
        }
        execute(config, listOf(ChatTurn("user", "请只回复：连接正常")), testing = true)
    }
    fun send() {
        if (busy || configBusy || prompt.isBlank()) return
        val config = saved ?: run { chatStatus = "请先在连接配置中保存服务、模型和密钥。"; return }
        if (current.turns.size >= 100) { chatStatus = "当前对话消息较多，请新建对话后继续。"; return }
        if (prompt.length > 8000) { chatStatus = "每次问题请控制在 8000 字以内。"; return }
        if (current.turns.sumOf { it.content.length } + prompt.length > 32000) { chatStatus = "当前对话较长，请新建对话后继续。"; return }
        val user = ChatTurn("user", prompt)
        current.turns.add(user)
        if (current.turns.size == 1) current.title = prompt.take(24)
        prompt = ""
        execute(config, current.turns.toList(), testing = false)
    }
    private fun execute(config: SavedConnection, turns: List<ChatTurn>, testing: Boolean) {
        val target = current
        val id = ++requestId
        val trace = DiagnosticTrace(diagnostics, config.apiKey)
        val newCall = try { client.newCall(config.connection, config.apiKey, turns, trace, testing) }
        catch (_: Exception) { if (testing) configStatus = "配置不完整或不支持，请检查。" else chatStatus = "连接配置不可用，请重新保存。"; return }
        call = newCall
        if (testing) { configBusy = true; configStatus = "正在测试连接…" } else { busy = true; chatStatus = null }
        job = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { client.readReply(newCall.execute()) }
                if (id != requestId) return@launch
                if (testing) configStatus = "连接成功，模型已返回文本。测试不会自动保存配置。"
                else target.turns.add(ChatTurn("assistant", result))
            } catch (_: CancellationException) { }
            catch (e: Exception) {
                trace.failure(e, newCall.isCanceled())
                if (id == requestId) {
                    // Protocol exceptions expose sanitized user-facing messages only.
                    val message = if (e is AiFailure) e.message ?: "请求失败，请检查配置。" else "请求失败，请检查网络、地址、密钥及模型权限。"
                    if (testing) configStatus = message else chatStatus = message
                }
            } finally { if (id == requestId) { busy = false; configBusy = false; call = null } }
        }
    }
    fun stop() {
        requestId++; call?.cancel(); call = null; job?.cancel()
        if (busy) chatStatus = "已停止请求"
        if (configBusy) configStatus = "已停止连接测试"
        busy = false; configBusy = false
    }

    /** Binds the confirmation dialog to the connection that was visible when it opened. */
    fun beginOrganizeConsent(): AiConnection? {
        val config = saved ?: run { organizeState.reportError("请先在 AI 助手中保存连接配置。"); return null }
        pendingOrganizeConfig = config
        return config.connection
    }

    /** Captures the connection snapshot without exposing the API key to Compose. */
    fun createConsentSnapshot(draft: AiOrganizeDraft): AiOrganizeConsent? {
        val config = saved ?: run { organizeState.reportError("请先在 AI 助手中保存连接配置。"); return null }
        if (pendingOrganizeConfig != null && organizeConfigChanged(config, pendingOrganizeConfig)) {
            pendingOrganizeConfig = null
            organizeState.reportError("AI 连接配置已变化，请重新确认。")
            return null
        }
        pendingOrganizeConfig = config
        return AiOrganizeConsent(
            entryId = draft.entryId,
            revision = draft.revision,
            localVersion = draft.localVersion,
            title = draft.title,
            sourceText = draft.sourceText,
            connection = config.connection
        )
    }

    /** Starts AI organizing only after the UI has shown endpoint consent. It never saves a record. */
    fun organize(consent: AiOrganizeConsent, timeoutMs: Long = 60_000) {
        if (organizeBusy) return
        val config = saved ?: run {
            organizeState.reportError("请先在 AI 助手中保存连接配置。")
            return
        }
        val pending = pendingOrganizeConfig
        if (organizeConfigChanged(config, pending) || config.connection != consent.connection) {
            pendingOrganizeConfig = null
            organizeState.reportError("AI 连接配置已变化，请重新确认。")
            return
        }
        val token = organizeState.begin()
        organizeJob = viewModelScope.launch {
            try {
                val entry = PreviewEntry(
                    id = consent.entryId,
                    date = null,
                    title = consent.title,
                    blocks = listOf(com.zpw.jianji.prototype.DocumentBlock.Text(consent.sourceText)),
                    revision = consent.revision
                )
                when (val result = organizeService.organize(config, entry, consentConfirmed = true, timeoutMs = timeoutMs)) {
                    is OrganizeResult.Success -> organizeState.complete(token, result.checklist)
                    is OrganizeResult.Failure -> organizeState.fail(token, result.message)
                }
            } catch (_: CancellationException) {
                organizeState.fail(token, "已取消 AI 整理。")
            } catch (_: Exception) {
                organizeState.fail(token, "AI 整理失败，请检查网络、服务地址和模型权限。")
            } finally {
                organizeState.finish(token)
            }
        }
    }

    fun cancelOrganize() {
        organizeState.cancel()
        organizeJob?.cancel()
        organizeJob = null
        pendingOrganizeConfig = null
    }

    fun clearOrganize() {
        organizeState.clear()
        organizeJob?.cancel()
        organizeJob = null
        pendingOrganizeConfig = null
    }

    fun organizeDestination(): String? = saved?.let { runCatching { organizeService.destination(it) }.getOrNull() }

    suspend fun organizeChecklist(entry: PreviewEntry, consentConfirmed: Boolean, timeoutMs: Long = 60_000): OrganizeResult {
        val config = saved ?: return OrganizeResult.Failure(
            OrganizeFailureCode.CONFIG_ERROR,
            "请先在连接配置中保存服务、模型和密钥。"
        )
        return organizeService.organize(config, entry, consentConfirmed, timeoutMs)
    }
    fun newChat() {
        if (busy) return
        current = ChatSession(); sessions.add(current); prompt = ""; chatStatus = null
    }
    fun select(session: ChatSession) { if (!busy) { current = session; prompt = ""; chatStatus = null } }
    fun exportLogs(uri: Uri?) {
        if (uri == null) { logStatus = "已取消导出"; return }
        if (logBusy) return
        logBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val text = diagnostics.export(BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT)
                    val output = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                        ?: throw java.io.IOException()
                    output.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                logStatus = "诊断日志已导出，可把这个 TXT 文件发来排查。"
            } catch (_: Exception) { logStatus = "导出失败，请重新选择保存位置；不完整文件可删除。" }
            finally { logBusy = false }
        }
    }
    fun clearLogs() {
        if (logBusy) return
        logBusy = true
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { diagnostics.clear() }; logStatus = "诊断日志已清除" }
            catch (_: Exception) { logStatus = "日志未能清除，请重试。" }
            finally { logBusy = false }
        }
    }
    override fun onCleared() { call?.cancel() }
}

internal fun organizeConfigChanged(current: SavedConnection?, pending: SavedConnection?): Boolean =
    current == null || pending == null || current.connection != pending.connection || current.apiKey != pending.apiKey
