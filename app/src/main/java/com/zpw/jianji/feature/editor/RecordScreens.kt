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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.focus.onFocusChanged
import com.zpw.jianji.feature.settings.BackupViewModel
import com.zpw.jianji.core.export.ReadableExport
import android.content.Intent

@Composable
fun EditorScreen(state: RecordState) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> state.importPicture(context, uri) }
    Column(Modifier.fillMaxSize()) {
        PageHeader(if (state.active?.date != null) "写日记" else "写随手记", state::back) {
            Text(state.saveStatus, style = MaterialTheme.typography.bodySmall, color = Pine, modifier = Modifier.padding(end = 16.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            state.active?.date?.let { Text(it.format(DateTimeFormatter.ofPattern("yyyy年M月d日 · EEEE", Locale.CHINA)), color = Muted, style = MaterialTheme.typography.bodySmall) }
            BasicTextField(value = state.draftTitle, onValueChange = { state.draftTitle = it }, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().testTag("editor-title"), textStyle = MaterialTheme.typography.titleLarge.copy(color = Ink), cursorBrush = SolidColor(Pine),
                decorationBox = { inner -> Box { if (state.draftTitle.isEmpty()) Text("标题（可选）", style = MaterialTheme.typography.titleLarge, color = Muted); inner() } })
            HorizontalDivider(color = Line)
            state.draftBlocks.forEach { block ->
                key(block.id) {
                    when (block) {
                        is DocumentBlock.Text -> {
                            val focus = remember { FocusRequester() }
                            val value = state.draftValues[block.id] ?: TextFieldValue(block.text)
                            BasicTextField(value = value, onValueChange = { state.updateText(block.id, it) }, enabled = !state.imageBusy && !state.busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = if (state.draftBlocks.size == 1) 220.dp else 64.dp)
                                    .focusRequester(focus).onFocusChanged { if (it.isFocused) state.focusedTextId = block.id }
                                    .testTag(if (block.id == state.draftBlocks.first().id) "editor-body" else "editor-text-${block.id}"),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink), cursorBrush = SolidColor(Pine),
                                decorationBox = { inner -> Box { if (value.text.isEmpty()) Text("在这里继续写……", style = MaterialTheme.typography.bodyLarge, color = Muted); inner() } })
                            LaunchedEffect(state.focusRequestId, state.imageBusy) {
                                if (!state.imageBusy && state.focusRequestId == block.id) {
                                    focus.requestFocus(); state.focusRequestId = null
                                }
                            }
                        }
                        is DocumentBlock.Picture -> RecordPicture(block, if (state.imageBusy || state.busy) null else { { state.removeDraftPicture(block.id) } }, state.unlockedImages[block.fileName])
                    }
                }
            }
            state.imageStatus?.let { InfoNote(it) }
            state.saveError?.let { InfoNote(it); TextButton(onClick = state::retrySave, enabled = !state.saveBusy) { Text("重试保存") } }
            if (state.saveConflict) TextButton(onClick = state::saveConflictAsNote, enabled = !state.saveBusy && !state.busy) { Text("另存为随手记") }
            InfoNote("自动保存到本机。图片不会发送给 AI。")
            if(state.active?.locked == true) InfoNote("当前内容将以密文保存；暂不支持在加密编辑中新增图片。离开应用后自动锁定。")
        }
        HorizontalDivider(color = Line)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !state.imageBusy && state.active?.locked != true && state.draftBlocks.pictureCount() < 12) { Text("＋ 插入图片") }
            Text("${state.draftBlocks.pictureCount()} / 12", color = Muted, style = MaterialTheme.typography.bodySmall)
            if (state.imageBusy) TextButton(onClick = state::cancelImageImport) { Text("取消导入") }
        }
    }
}

@Composable
fun ReadScreen(state: RecordState, backup: BackupViewModel) {
    val entry = state.active ?: return
    var menu by remember { mutableStateOf(false) }
    var passwordAction by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var converting by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val context = LocalContext.current
    val exportText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { backup.export(it, "txt") }
    Column(Modifier.fillMaxSize()) {
        PageHeader(if (entry.date != null) "日记" else "随手记", state::back) {
            if (!entry.locked || state.unlocked) TextButton(onClick = state::edit) { Text("编辑") }
            Box {
                TextButton(onClick = { menu = true }, enabled = !state.busy && !state.securityBusy) { Text("更多") }
                QuietMenu(menu, { menu = false }) {
                    if (!entry.locked) {
                        if (entry.date == null) QuietMenuItem(text = { Text("转成日记") }, onClick = { menu = false; state.refreshToday(); converting = true })
                        QuietMenuItem(text = { Text("复制全文") }, onClick = { clipboard.setPrimaryClip(ClipData.newPlainText("简记试用文字", listOf(entry.title, entry.body).filter { it.isNotBlank() }.joinToString("\n\n"))); menu = false; notice = if (entry.document().pictureCount() > 0) "已复制文字，图片不包含在剪贴板中。" else "已复制文字" })
                        QuietMenuItem(text = { Text("导出 TXT") }, onClick = { menu = false; backup.pendingTextRecord = entry; exportText.launch("简记_${entry.date ?: entry.id}.txt") })
                        QuietMenuItem(text = { Text("系统分享") }, onClick = {
                            menu = false
                            backup.shareRecord(entry)
                        })
                        QuietMenuItem(text = { Text("加密记录") }, onClick = { menu = false; passwordAction = if(state.passwordConfigured) "encrypt" else "setup" })
                    }
                    if (entry.locked && state.unlocked) {
                        QuietMenuItem(text = { Text("立即锁定") }, onClick = { menu = false; state.lockSensitive() })
                        QuietMenuItem(text = { Text("解除加密") }, onClick = { menu = false; passwordAction = "remove" })
                    }
                    if (!entry.locked) HorizontalDivider(color = Line, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    QuietMenuItem(destructive = true, text = { Text("删除记录") }, onClick = { menu = false; deleting = true })
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if(state.securityBusy) InfoNote("正在处理加密操作，请稍候…")
            entry.date?.let { Text(it.format(DateTimeFormatter.ofPattern("yyyy年M月d日 · EEEE", Locale.CHINA)), color = Muted, style = MaterialTheme.typography.bodySmall) }
            if (entry.locked && !state.unlocked) {
                Spacer(Modifier.height(48.dp))
                LockMark(Modifier.align(Alignment.CenterHorizontally))
                Text(if (entry.date != null) "这篇日记已加密" else "这条随手记已加密", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("标题、正文和图片均已锁定。", color = Muted)
                OutlinedButton(onClick = { passwordAction = "unlock" }, enabled = !state.securityBusy, modifier = Modifier.fillMaxWidth()) { Text("输入密码解锁") }
            } else {
                if (entry.title.isNotBlank()) Text(entry.title, style = MaterialTheme.typography.headlineMedium)
                entry.document().forEach { block ->
                    when (block) {
                        is DocumentBlock.Text -> if (block.text.isNotEmpty()) Text(block.text, style = MaterialTheme.typography.bodyLarge)
                        is DocumentBlock.Picture -> RecordPicture(block, encryptedBytes = state.unlockedImages[block.fileName])
                    }
                }
                if (entry.body.isBlank() && entry.document().pictureCount() == 0) Text("暂无正文", color = Muted)
                HorizontalDivider(color = Line)
                Text("已保存到本机", style = MaterialTheme.typography.bodySmall, color = Muted)
                if (entry.document().pictureCount() > 0) Text("TXT 和文字分享只包含图片位置提示；完整图片请使用数据管理中的 JSON 或 ZIP 导出。", style = MaterialTheme.typography.bodySmall, color = Muted)
                if (!entry.locked) backup.status?.let { InfoNote(it) }
            }
        }
    }
    state.securityStatus?.let { status -> AlertDialog(onDismissRequest = { state.securityStatus = null }, title = { Text("隐私与安全") }, text = { Text(status) }, confirmButton = { TextButton(onClick = { state.securityStatus = null }) { Text("知道了") } }) }
    passwordAction?.let { action -> PasswordDialog(action, { passwordAction = null }) { password, second -> state.securityAction(action, password, second) } }
    state.lastError?.let { error -> AlertDialog(onDismissRequest = { state.lastError = null }, title = { Text("操作未完成") }, text = { Text(error) }, confirmButton = { TextButton(onClick = { state.lastError = null }) { Text("知道了") } }) }
    if (converting) ConvertToDiaryDialog(state) { converting = false }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("删除这条记录？") },
        text = { Text("删除后不能直接撤销。建议先在数据管理导出完整备份，再确认是否删除。") },
        confirmButton = { TextButton(onClick = { deleting = false; state.deleteActive() }) { Text("确认删除") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } })
    notice?.let { message -> AlertDialog(onDismissRequest = { notice = null }, title = { Text("提示") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { notice = null }) { Text("知道了") } }) }
}
