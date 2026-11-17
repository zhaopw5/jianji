package com.zpw.jianji.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zpw.jianji.ui.*
import com.zpw.jianji.feature.editor.RecordState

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
        InfoNote("日记与随手记的文字、图片自动保存到本机。备份恢复、记录加密尚未实现；AI 对话历史仍仅本次运行保留。")
    }
    }
}

@Composable
fun DataScreen(state: RecordState, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader("数据管理", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        InfoNote("记录已保存在本机。完整备份尚未提供，卸载应用或清除数据会删除本机记录，请暂勿保存唯一一份重要内容。")
        if (state.legacyCount > 0) {
            Text("找到 ${state.legacyCount} 张旧预览版图片", style = MaterialTheme.typography.titleMedium)
            Text("可以恢复为新的随手记。旧版文字与排列关系无法恢复，原图片文件不会删除。", color = Muted)
            OutlinedButton(onClick = state::recoverLegacyPictures, enabled = !state.busy) { Text("恢复旧版图片") }
        }
        state.lastError?.let { InfoNote(it) }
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
        Text("普通日记与随手记将分别授权，发送前说明目的地址与引用来源。加密日记和加密随手记始终排除在 AI 检索之外。当前 AI 仅发送主动输入的聊天，不读取记录。", color = Muted)
        Text("真实保护仍需后续实现", style = MaterialTheme.typography.titleLarge)
        Text("记录已保存到本机，但逐条加密尚未实现，请勿将当前记录误认为已加密。", color = Muted)
    }
    }
}
