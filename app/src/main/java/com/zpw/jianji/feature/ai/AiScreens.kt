package com.zpw.jianji.feature.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zpw.jianji.ui.*
import com.zpw.jianji.core.ai.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun AiScreen(ai: AiViewModel, onBack: () -> Unit, onConfig: () -> Unit, onHistory: () -> Unit) {
    var confirmNew by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(ai.current.id, ai.current.turns.size, ai.busy, ai.chatStatus) {
        // A completed reply is shown at once; keep its start and status reachable from the composer.
        withFrameNanos { }
        scroll.animateScrollTo(scroll.maxValue)
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader("AI 助手", onBack) { TextButton(onClick = onConfig) { Text("连接配置") } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onHistory, enabled = !ai.busy) { Text("历史对话") }
            TextButton(onClick = { if (ai.prompt.isNotBlank()) confirmNew = true else ai.newChat() }, enabled = !ai.busy) { Text("＋ 新建对话") }
        }
        HorizontalDivider(color = Line)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (ai.current.turns.isEmpty()) {
                Text("留一点空间，\n和自己聊聊。", style = MaterialTheme.typography.headlineMedium)
                Text("连接你选择的模型，从一个问题开始。", color = Muted)
            }
            InfoNote(if (ai.saved == null) "尚未配置 AI。请先添加服务地址、模型和密钥。"
                else "发送到：${ai.saved!!.connection.baseUrl}\n只发送本次聊天，不读取日记或随手记。")
            ai.current.turns.forEach { turn ->
                Surface(color = if (turn.role == "user") Mist else MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(if (turn.role == "user") "你" else "AI 助手", style = MaterialTheme.typography.bodySmall, color = Pine)
                        Spacer(Modifier.height(8.dp)); Text(turn.content, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (ai.busy) Text("正在等待模型回复…", color = Pine)
            ai.chatStatus?.let { InfoNote(it) }
            Text("对话历史仅本次运行保留，退出进程后清空。", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            OutlinedTextField(value = ai.prompt, onValueChange = { if (it.length <= 8000) ai.prompt = it },
                modifier = Modifier.fillMaxWidth(), label = { Text("想聊些什么") }, minLines = 2, maxLines = 4)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { if (ai.busy) ai.stop() else ai.send() }, enabled = ai.busy || ai.prompt.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(if (ai.busy) "停止" else "发送")
            }
        }
    }
    if (confirmNew) AlertDialog(onDismissRequest = { confirmNew = false }, title = { Text("开始新对话？") },
        text = { Text("当前尚未发送的输入会清空，已有对话仍可在历史中查看。") },
        confirmButton = { TextButton(onClick = { confirmNew = false; ai.newChat() }) { Text("开始新对话") } },
        dismissButton = { TextButton(onClick = { confirmNew = false }) { Text("取消") } })
}

@Composable
fun AiConfigScreen(ai: AiViewModel, onBack: () -> Unit) {
    var clear by remember { mutableStateOf(false) }
    var clearLogs by remember { mutableStateOf(false) }
    var modelQuery by remember { mutableStateOf("") }
    var modelMenu by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain"), ai::exportLogs)
    val enabled = !ai.configBusy && !ai.busy
    val destination = runCatching { endpointUrl(AiConnection(ai.baseUrl.trim(), ai.model.trim(), ai.protocol)) }.getOrNull()
    Column(Modifier.fillMaxSize()) {
        PageHeader("连接配置", onBack) {
            TextButton(enabled = !ai.logBusy, onClick = {
                export.launch("简记_AI诊断_${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))}.txt")
            }) { Text("导出日志") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("选择连接方式", style = MaterialTheme.typography.titleLarge)
            Text("预设帮助填写地址与协议。切换预设会清空当前表单的密钥，已保存连接不变。", color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { ai.preset("DeepSeek") }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("DeepSeek") }
                OutlinedButton(onClick = { ai.preset("OpenAI") }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("OpenAI") }
            }
            OutlinedButton(onClick = { ai.preset("sub2API") }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("sub2API / 自定义中转") }
            Text("接口协议", style = MaterialTheme.typography.titleMedium)
            Row {
                RadioButton(selected = ai.protocol == AiProtocol.RESPONSES, enabled = enabled, onClick = { ai.protocol = AiProtocol.RESPONSES; ai.draftConsent = false })
                Text("Responses（OpenAI / sub2API）", modifier = Modifier.weight(1f).padding(top = 12.dp))
            }
            Row {
                RadioButton(selected = ai.protocol == AiProtocol.CHAT_COMPLETIONS, enabled = enabled, onClick = { ai.protocol = AiProtocol.CHAT_COMPLETIONS; ai.draftConsent = false })
                Text("Chat Completions（DeepSeek 等）", modifier = Modifier.weight(1f).padding(top = 12.dp))
            }
            OutlinedTextField(ai.baseUrl, { ai.baseUrl = it; ai.draftConsent = false; ai.clearModelOptions() }, Modifier.fillMaxWidth(), enabled = enabled,
                label = { Text("服务地址") }, placeholder = { Text("https://你的中转站域名/v1") }, singleLine = true)
            Text("填写 API 基础地址，不是后台管理页。可包含 /v1 或完整接口路径。", color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(ai.model, { ai.model = it }, Modifier.weight(1f), enabled = enabled, label = { Text("模型 ID") }, singleLine = true)
                OutlinedButton(onClick = ai::searchModels, enabled = enabled && !ai.modelsBusy) {
                    Text(if (ai.modelsBusy) "搜索中…" else "搜索模型")
                }
            }
            Text("可先不填 API Key 搜索模型；多数服务会要求密钥，失败后再补填即可。也可手动填写模型 ID。", color = Muted, style = MaterialTheme.typography.bodySmall)
            if (ai.modelOptions.isNotEmpty()) {
                Box(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = modelQuery,
                        onValueChange = { modelQuery = it; modelMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = { Text("筛选模型（${ai.modelOptions.size} 个）") },
                        placeholder = { Text("输入关键词，例如 deepseek / chat") },
                        singleLine = true
                    )
                    DropdownMenu(
                        expanded = modelMenu,
                        onDismissRequest = { modelMenu = false },
                        modifier = Modifier.fillMaxWidth(0.92f)
                    ) {
                        val filtered = ai.modelOptions.filter { it.contains(modelQuery.trim(), ignoreCase = true) }
                        if (filtered.isEmpty()) {
                            DropdownMenuItem(text = { Text("没有匹配的模型", color = Muted) }, onClick = { modelMenu = false })
                        } else {
                            filtered.take(100).forEach { option ->
                                DropdownMenuItem(text = { Text(option) }, onClick = {
                                    ai.model = option
                                    modelQuery = ""
                                    modelMenu = false
                                })
                            }
                        }
                    }
                }
            }
            OutlinedTextField(ai.key, { ai.key = it }, Modifier.fillMaxWidth(), enabled = enabled, label = { Text("API Key") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true)
            Text("中转站请使用 sub2API 生成的 API Key，不是登录密码或上游账号凭据。密钥加密保存在本机。", color = Muted, style = MaterialTheme.typography.bodySmall)
            InfoNote("请求地址：${destination ?: "请填写有效 HTTPS 地址"}\n聊天内容将发往此服务；中转站及上游模型可能处理这些内容。")
            Row {
                Checkbox(checked = ai.draftConsent, onCheckedChange = { ai.draftConsent = it }, enabled = enabled)
                Text("我确认接收地址，并同意发送主动输入的聊天内容。", Modifier.weight(1f).padding(top = 10.dp))
            }
            Button(onClick = ai::saveConfig, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("保存连接") }
            OutlinedButton(onClick = ai::testConnection, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("测试连接") }
            Text("测试会发送一条固定问候，可能消耗少量额度；不会读取记录，也不会自动保存配置。", color = Muted, style = MaterialTheme.typography.bodySmall)
            ai.configStatus?.let { InfoNote(it) }
            ai.logStatus?.let { InfoNote(it) }
            if (ai.configBusy) Text("正在处理，请稍候…", color = Pine)
            HorizontalDivider(color = Line)
            Text("连接诊断", style = MaterialTheme.typography.titleMedium)
            Text("连接失败后可点右上角“导出日志”，选择保存位置，再把 TXT 文件发来排查。旧版本发生的错误需要重新测试一次才能记录。", color = Muted)
            Text("日志保留最近 7 天，最多 500 条。包含服务域名、脱敏模型、连接阶段、耗时和错误分类；不包含密钥、聊天或日记正文。只在你导出后由你分享。", style = MaterialTheme.typography.bodySmall, color = Muted)
            TextButton(onClick = { clearLogs = true }, enabled = !ai.logBusy) { Text("清除诊断日志") }
            TextButton(onClick = { clear = true }, enabled = enabled && ai.saved != null) { Text("清除保存的连接和密钥") }
            HorizontalDivider(color = Line)
            Text("记录访问", style = MaterialTheme.typography.titleMedium)
            InfoNote("当前只支持纯聊天，不读取日记或随手记。后续记录访问需单独授权，所有加密记录均排除。")
        }
    }
    if (clearLogs) AlertDialog(onDismissRequest = { clearLogs = false }, title = { Text("清除诊断日志？") },
        text = { Text("仅删除本机诊断记录，不影响连接、密钥或聊天。") },
        confirmButton = { TextButton(onClick = { clearLogs = false; ai.clearLogs() }) { Text("确认清除日志") } },
        dismissButton = { TextButton(onClick = { clearLogs = false }) { Text("取消") } })
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text("清除连接？") }, text = { Text("将删除本机保存的连接配置和密钥，原始记录不受影响。") },
        confirmButton = { TextButton(onClick = { clear = false; ai.clearConfig() }) { Text("确认清除") } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("取消") } })
}

@Composable
fun AiHistoryScreen(ai: AiViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader("历史对话", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            InfoNote("仅显示本次运行的对话；退出进程后清空。")
            val history = ai.sessions.filter { it.turns.isNotEmpty() }.reversed()
            if (history.isEmpty()) { Text("还没有对话", style = MaterialTheme.typography.headlineMedium); Text("连接模型后，从第一个问题开始。", color = Muted) }
            history.forEach { session ->
                OutlinedButton(onClick = { ai.select(session); onBack() }, modifier = Modifier.fillMaxWidth(), enabled = !ai.busy) { Text(session.title) }
            }
        }
    }
}
