package com.zpw.jianji.feature.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.unit.dp
import com.zpw.jianji.prototype.*
import com.zpw.jianji.ui.*
import com.zpw.jianji.feature.home.LockMark
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun EditorScreen(state: PrototypeState) {
    val focus = remember { FocusRequester() }
    Column(Modifier.fillMaxSize()) {
        PageHeader(if (state.active?.date != null) "写日记" else "写随手记", state::back) {
            Text("仅本次保留", style = MaterialTheme.typography.bodySmall, color = Pine, modifier = Modifier.padding(end = 16.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            state.active?.date?.let { Text(it.format(DateTimeFormatter.ofPattern("yyyy年M月d日 · EEEE", Locale.CHINA)), color = Muted, style = MaterialTheme.typography.bodySmall) }
            BasicTextField(value = state.draftTitle, onValueChange = { state.draftTitle = it },
                modifier = Modifier.fillMaxWidth().testTag("editor-title"), textStyle = MaterialTheme.typography.titleLarge.copy(color = Ink), cursorBrush = SolidColor(Pine),
                decorationBox = { inner -> Box { if (state.draftTitle.isEmpty()) Text("标题（可选）", style = MaterialTheme.typography.titleLarge, color = Muted); inner() } })
            HorizontalDivider(color = Line)
            BasicTextField(value = state.draftBody, onValueChange = { state.draftBody = it },
                modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp).focusRequester(focus).testTag("editor-body"),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink), cursorBrush = SolidColor(Pine),
                decorationBox = { inner -> Box { if (state.draftBody.isEmpty()) Text("从此刻开始写……", style = MaterialTheme.typography.bodyLarge, color = Muted); inner() } })
            InfoNote("这是输入体验预览，尚未写入手机存储。请只填写试用文字。")
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
fun ReadScreen(state: PrototypeState) {
    val entry = state.active ?: return
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var converting by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    Column(Modifier.fillMaxSize()) {
        PageHeader(if (entry.date != null) "日记" else "随手记", state::back) {
            if (!entry.locked) TextButton(onClick = state::edit) { Text("编辑") }
            Box {
                TextButton(onClick = { menu = true }) { Text("更多") }
                QuietMenu(menu, { menu = false }) {
                    if (!entry.locked) {
                        if (entry.date == null) QuietMenuItem(text = { Text("转成日记") }, onClick = { menu = false; state.refreshToday(); converting = true })
                        QuietMenuItem(text = { Text("复制全文") }, onClick = { clipboard.setPrimaryClip(ClipData.newPlainText("简记试用文字", listOf(entry.title, entry.body).filter { it.isNotBlank() }.joinToString("\n\n"))); menu = false; notice = "已复制试用文字" })
                        QuietMenuItem(text = { Text("导出 TXT") }, onClick = { menu = false; notice = "导出将在本地保存功能完成后提供。" })
                        if (entry.date != null) QuietMenuItem(text = { Text("加密这篇日记") }, onClick = { menu = false; notice = "加密尚未接入，这篇日记没有被加密。" })
                    }
                    if (!entry.locked) HorizontalDivider(color = Line, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    QuietMenuItem(destructive = true, text = { Text("删除记录") }, onClick = { menu = false; deleting = true })
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            entry.date?.let { Text(it.format(DateTimeFormatter.ofPattern("yyyy年M月d日 · EEEE", Locale.CHINA)), color = Muted, style = MaterialTheme.typography.bodySmall) }
            if (entry.locked) {
                Spacer(Modifier.height(48.dp))
                LockMark(Modifier.align(Alignment.CenterHorizontally))
                Text("这篇日记已加密", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
                InfoNote("锁定状态预览")
                Text("真实加密将在后续版本接入，此示例不含私密正文。", color = Muted)
                OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) { Text("输入密码解锁 · 待接入") }
            } else {
                if (entry.title.isNotBlank()) Text(entry.title, style = MaterialTheme.typography.headlineMedium)
                Text(entry.body.ifBlank { "暂无正文" }, style = MaterialTheme.typography.bodyLarge)
                HorizontalDivider(color = Line)
                Text("界面原型 · 内容仅本次保留", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
    if (converting) ConvertToDiaryDialog(state) { converting = false }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("删除这条记录？") },
        text = { Text("将从本次原型会话中移除，重新启动后示例会重置。") },
        confirmButton = { TextButton(onClick = { deleting = false; state.deleteActive() }) { Text("确认删除") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } })
    notice?.let { message -> AlertDialog(onDismissRequest = { notice = null }, title = { Text("提示") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { notice = null }) { Text("知道了") } }) }
}
