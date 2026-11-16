package com.zpw.jianji.feature.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zpw.jianji.ui.*

@Composable
fun AiScreen(onBack: () -> Unit, onConfig: () -> Unit, onHistory: () -> Unit) {
    var prompt by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        PageHeader("AI 助手", onBack) {
            TextButton(onClick = onConfig) { Text("配置") }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.semantics { contentDescription = "对话菜单" }) { Text("⋯") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("查看加载状态") }, onClick = { menu = false; preview = "加载状态预览：正在思考…\n仅模拟界面状态，未发起网络请求。" })
                    DropdownMenuItem(text = { Text("查看错误状态") }, onClick = { menu = false; preview = "错误状态预览：服务暂不可用。\n仅模拟界面状态，未发起网络请求。" })
                    DropdownMenuItem(text = { Text("对话历史") }, onClick = { menu = false; onHistory() })
                    DropdownMenuItem(text = { Text("新建对话") }, onClick = { menu = false; prompt = ""; notice = false })
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("留一点空间，\n和自己聊聊。", style = MaterialTheme.typography.headlineLarge, color = Ink)
        Spacer(Modifier.height(20.dp))
        Text("从一个问题开始，或整理此刻的想法。", color = Muted)
        Spacer(Modifier.height(24.dp))
        InfoNote("当前为界面原型，尚未连接 AI。日记和随手记不会发送给任何服务。")
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        OutlinedTextField(value = prompt, onValueChange = { prompt = it; notice = false }, modifier = Modifier.fillMaxWidth(), label = { Text("想聊些什么") }, minLines = 2, maxLines = 4)
        Spacer(Modifier.height(12.dp))
        Button(onClick = { notice = true }, enabled = prompt.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("发送") }
        if (notice) InfoNote("原型尚未连接 AI 服务，不会发送内容")
        }
    }
    preview?.let { message ->
        AlertDialog(onDismissRequest = { preview = null }, title = { Text("状态预览") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { preview = null }) { Text("知道了") } })
    }
}

@Composable
fun AiConfigScreen(onBack: () -> Unit) {
    var endpoint by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        PageHeader("AI 配置", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        InfoNote("先了解连接方式。下方地址与模型仅可临时填写，离开页面后重置。")
        OutlinedTextField(endpoint, { endpoint = it }, Modifier.fillMaxWidth(), label = { Text("服务地址") }, placeholder = { Text("https://…") }, singleLine = true)
        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth(), label = { Text("模型名称") }, singleLine = true)
        OutlinedTextField("", {}, Modifier.fillMaxWidth(), enabled = false, label = { Text("API Key") }, visualTransformation = PasswordVisualTransformation())
        Text("暂不接收真实密钥", color = Muted)
        Text("内容访问", style = MaterialTheme.typography.titleLarge)
        AccessRow("普通日记")
        AccessRow("随手记")
        InfoNote("访问授权尚未接入，当前全部关闭。未来加密日记也始终排除在 AI 检索之外。")
        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("测试连接 · 待接入") }
        Button(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("保存配置 · 待接入") }
        Text("网络连接与安全存储尚未实现，本页不会保存或验证配置。", color = Muted)
    }
    }
}

@Composable
private fun AccessRow(label: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1f).padding(top = 12.dp))
        Switch(checked = false, onCheckedChange = {}, enabled = false)
    }
}

@Composable
fun AiHistoryScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader("对话历史", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Spacer(Modifier.height(48.dp))
        Text("这里还很安静", style = MaterialTheme.typography.headlineMedium)
        Text("当前原型尚未连接 AI，也没有已保存的对话。接入服务与本地存储后，可在这里回看交流。", color = Muted)
    }
    }
}
