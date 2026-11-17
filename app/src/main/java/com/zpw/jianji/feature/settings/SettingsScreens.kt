package com.zpw.jianji.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zpw.jianji.ui.*

@Composable
fun SettingsScreen(onBack: () -> Unit, onData: () -> Unit, onPrivacy: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader("设置", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("照顾好你的文字", style = MaterialTheme.typography.headlineMedium)
        OutlinedButton(onClick = onData, modifier = Modifier.fillMaxWidth()) { Text("数据管理") }
        OutlinedButton(onClick = onPrivacy, modifier = Modifier.fillMaxWidth()) { Text("隐私与安全") }
        HorizontalDivider()
        Text("关于简记", style = MaterialTheme.typography.titleLarge)
        Text("记录日常，也留住偶然的念头。", color = Muted)
        InfoNote("第一阶段 · 界面原型\n内容仅在本次运行中保留，关闭进程后重置。持久存储、导入导出、加密与 AI 服务尚未接入。")
    }
    }
}

@Composable
fun DataScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader("数据管理", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        InfoNote("当前内容仅在内存中，尚不能生成或恢复文件。请勿将此原型用于保存唯一一份重要记录。")
        Text("带走文字", style = MaterialTheme.typography.headlineSmall)
        Text("TXT 用于直接阅读；批量导出时，ZIP 将多个文本文件打包。它们不是完整恢复备份。", color = Muted)
        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("导出 TXT / ZIP · 待接入") }
        HorizontalDivider()
        Text("完整备份", style = MaterialTheme.typography.headlineSmall)
        Text("JSON 用于保留记录结构与完整恢复。后续导入会先校验文件并预览冲突，重复记录默认保留本机内容。", color = Muted)
        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("导出 JSON 备份 · 待接入") }
        OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("导入 JSON 备份 · 待接入") }
        Text("导入与导出将在后续版本提供。", color = Muted)
    }
    }
}

@Composable
fun PrivacyScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader("隐私与安全", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        InfoNote("加密功能尚未实现。本页仅说明后续设计，不收集密码，也不代表当前内容已受加密保护。")
        Text("为私密记录加一道锁", style = MaterialTheme.typography.headlineSmall)
        Text("后续将支持逐条加密日记和随手记，同时保护标题与正文。由你选择需要加锁的记录，不设置全局应用密码。", color = Muted)
        Text("密码无法找回", style = MaterialTheme.typography.titleLarge)
        Text("未来启用加密后，忘记密码将无法恢复加密记录。请自行妥善保管密码，简记不会提供密码找回入口。", color = Muted)
        Text("由你决定 AI 能读什么", style = MaterialTheme.typography.titleLarge)
        Text("普通日记与随手记将分别授权，发送前说明目的地址与引用来源。加密日记和加密随手记始终排除在 AI 检索之外。当前所有访问均关闭。", color = Muted)
        Text("真实保护仍需后续实现", style = MaterialTheme.typography.titleLarge)
        Text("本地持久存储、逐篇加密和密钥安全存储完成并验证之前，请只使用示例内容体验。", color = Muted)
    }
    }
}
