package com.zpw.jianji.feature.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zpw.jianji.core.export.*
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.ui.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.LocalDateTime

@Composable
fun BackupScreen(state: RecordState, backup: BackupViewModel, onBack: () -> Unit) {
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { backup.export(it, "json") }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { backup.export(it, "zip") }
    val recovery = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { backup.export(it, "recovery") }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), backup::prepare)
    var confirm by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf(false) }
    var batchOpen by remember { mutableStateOf(false) }
    var batchMerge by remember { mutableStateOf(true) }
    var batchKind by remember { mutableStateOf("json") }
    val batchSelected = remember { mutableStateListOf<String>() }
    val batchJsonFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        backup.exportBatch(uri, "json", merge = true, ids = batchSelected.toSet()); batchOpen = false
    }
    val batchTxtFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        backup.exportBatch(uri, "txt", merge = true, ids = batchSelected.toSet()); batchOpen = false
    }
    val batchTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        backup.exportBatch(uri, batchKind, merge = false, ids = batchSelected.toSet()); batchOpen = false
    }
    val name = { "简记_${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))}" }
    BackHandler(backup.busy || backup.plan != null) { if (!backup.busy) backup.discardPlan() }
    Column(Modifier.fillMaxSize()) {
        PageHeader(if (backup.plan == null) "数据管理" else "恢复预览", { if (!backup.busy) { if (backup.plan != null) backup.discardPlan() else onBack() } })
        val plan = backup.plan
        if (plan == null) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("完整备份与恢复", style = MaterialTheme.typography.titleLarge)
                Text("JSON 包含全部普通日记、随手记、图片和排列顺序，用于换机或重装后的恢复。", color = Muted)
                Button(onClick = { json.launch(name() + ".json") }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) { Text("导出完整 JSON 备份") }
                OutlinedButton(onClick = { batchSelected.clear(); batchOpen = true }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) { Text("批量导出所选记录") }
                OutlinedButton(onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) { Text("选择备份并预览恢复") }
                InfoNote("导入前先校验，再预览冲突。默认保留本机内容；替换前自动创建恢复点。备份不包含 API Key、聊天历史或诊断日志。")
                backup.status?.let { InfoNote(it) }
                if (backup.cancellable) TextButton(onClick = backup::cancel) { Text("取消当前操作") }
                HorizontalDivider(color = Line)
                Text("带走文字和图片", style = MaterialTheme.typography.titleLarge)
                Text("ZIP 内含 TXT、图片和可离线阅读的 HTML。用于阅读与迁移，不作为完整恢复备份。", color = Muted)
                OutlinedButton(onClick = { zip.launch(name() + "_阅读.zip") }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) { Text("导出可读 ZIP") }
                if (backup.recoveryAvailable) {
                    HorizontalDivider(color = Line)
                    Text("上次恢复前的数据", style = MaterialTheme.typography.titleMedium)
                    Text("恢复点在本机，仅保留最近一次。恢复后若已有其他修改，请导出恢复点并按冲突预览恢复，避免覆盖新内容。", color = Muted)
                    TextButton(onClick = { recovery.launch(name() + "_恢复点.json") }, enabled = !backup.busy) { Text("导出上次恢复点") }
                    TextButton(onClick = { undo = true }, enabled = !backup.busy) { Text("撤销上次恢复") }
                }
                if (state.legacyCount > 0) OutlinedButton(onClick = state::recoverLegacyPictures, enabled = !state.busy && !backup.busy) { Text("恢复旧版图片（${state.legacyCount} 张）") }
                Text("普通记录在备份中仍是明文，加密记录保留密文，请保管好备份和密码。上限：10000 条记录、图片全局共 1GiB、单图 20MiB、总文字 1600 万字符；文件最多 2GiB。注意：单条加密记录解锁图片总量仍为 64MiB，不是 1GiB。", style = MaterialTheme.typography.bodySmall, color = Muted)
                HorizontalDivider(color = Line)
                Text("回收站", style = MaterialTheme.typography.titleLarge)
                Text("回收站记录不会出现在首页和搜索结果中；可恢复或永久删除。永久删除会再次确认并清理不再被引用的图片/密文。", color = Muted)
                OutlinedButton(onClick = { state.page = com.zpw.jianji.prototype.Page.TRASH }, enabled = !backup.busy, modifier = Modifier.fillMaxWidth()) { Text("打开回收站") }
                if (state.cleanupPending) {
                    Text("有附件或密文等待清理。不会删除仍被其他记录或密码验证引用的文件。", color = Muted)
                    Button(onClick = state::retryPendingCleanup, enabled = !state.cleanupBusy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.cleanupBusy) "正在重试清理…" else "重试附件清理")
                    }
                }
                state.cleanupStatus?.let { InfoNote(it) }
            }
        } else {
            val conflicts = plan.rows.count { it.kind == ImportKind.CONFLICT }
            InfoNote("新增 ${plan.rows.count { it.kind == ImportKind.NEW }} 条 · 重复 ${plan.rows.count { it.kind == ImportKind.DUPLICATE }} 条 · 冲突 $conflicts 条\n不勾选冲突项就保留本机版本。")
            Row { TextButton(onClick = { plan.rows.filter { it.kind == ImportKind.CONFLICT }.forEach { backup.replacements[it.incoming.id] = true } }, enabled = !backup.busy) { Text("冲突全部使用备份") }
                TextButton(onClick = { backup.replacements.clear() }, enabled = !backup.busy) { Text("全部保留本机") } }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(plan.rows, key = { it.incoming.id }) { row ->
                    Column {
                        Text(row.incoming.date?.toString() ?: "随手记", color = Pine)
                        Text("备份：" + if (row.incoming.locked) "已加密记录（恢复后需原密码）" else row.incoming.title.ifBlank { row.incoming.body.take(80).ifBlank { "图片记录或空内容" } })
                        Text("修改时间：${displayTime(row.incoming.updatedAt)}", style = MaterialTheme.typography.bodySmall, color = Muted)
                        row.locals.forEach { local -> Text("本机：" + if (local.locked) "已加密记录" else local.title.ifBlank { local.body.take(80) }); Text("修改时间：${displayTime(local.updatedAt)}", style = MaterialTheme.typography.bodySmall, color = Muted) }
                        when (row.kind) {
                            ImportKind.CONFLICT -> Row { Checkbox(checked = backup.replacements[row.incoming.id] == true, onCheckedChange = { backup.replacements[row.incoming.id] = it }, enabled = !backup.busy); Text("使用备份替换本机版本", Modifier.padding(top = 12.dp)) }
                            ImportKind.AMBIGUOUS -> Text("关联多条本机记录或锁定记录，当前不能替换，将跳过。", color = MaterialTheme.colorScheme.error)
                            ImportKind.DUPLICATE -> Text("内容相同，将跳过", color = Muted)
                            ImportKind.NEW -> Text("将新增", color = Pine)
                        }
                        HorizontalDivider(color = Line)
                    }
                }
            }
            backup.status?.let { InfoNote(it) }
            Button(onClick = { confirm = true }, enabled = !backup.busy, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text(if (backup.busy) "恢复中…" else "确认恢复") }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("执行恢复？") }, text = { Text("将添加新记录，并替换你勾选的冲突项。替换前保存本机恢复点。") },
        confirmButton = { TextButton(onClick = { confirm = false; backup.apply() }) { Text("开始恢复") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } })
    if (undo) AlertDialog(onDismissRequest = { undo = false }, title = { Text("撤销上次恢复？") }, text = { Text("将恢复到上次导入之前的记录。若导入后已有其他修改，会拒绝自动撤销，请先导出恢复点。") },
        confirmButton = { TextButton(onClick = { undo = false; backup.undo() }) { Text("确认撤销") } }, dismissButton = { TextButton(onClick = { undo = false }) { Text("取消") } })
    if (batchOpen) {
        val candidates = state.entries.filter { it.trashedAt == null }
        val allSelected = candidates.isNotEmpty() && candidates.all { batchSelected.contains(it.id) }
        AlertDialog(
            onDismissRequest = { batchOpen = false },
            title = { Text("批量导出") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("全选", Modifier.weight(1f))
                        Checkbox(checked = allSelected, onCheckedChange = { checked ->
                            batchSelected.clear()
                            if (checked) batchSelected.addAll(candidates.map { it.id })
                        })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("合并到一份文件", Modifier.weight(1f))
                        Switch(checked = batchMerge, onCheckedChange = { batchMerge = it })
                    }
                    Box(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                        LazyColumn {
                            items(candidates, key = { it.id }) { entry ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = batchSelected.contains(entry.id),
                                        onCheckedChange = { checked ->
                                            if (checked) batchSelected.add(entry.id) else batchSelected.remove(entry.id)
                                        }
                                    )
                                    Text(
                                        (entry.date?.toString() ?: "随手记") + " · " + entry.title.ifBlank { entry.body.take(24).ifBlank { "无标题" } },
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    Text("已选 ${batchSelected.size} 条", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = batchSelected.isNotEmpty() && !backup.busy, onClick = {
                        if (batchMerge) batchJsonFile.launch("简记_批量备份.json") else { batchKind = "json"; batchTree.launch(null) }
                    }) { Text("导出 JSON") }
                    TextButton(enabled = batchSelected.isNotEmpty() && !backup.busy, onClick = {
                        if (batchMerge) batchTxtFile.launch("简记_批量导出.txt") else { batchKind = "txt"; batchTree.launch(null) }
                    }) { Text("导出 TXT") }
                }
            },
            dismissButton = { TextButton(onClick = { batchOpen = false }) { Text("取消") } }
        )
    }
}
private fun displayTime(time: Long): String = runCatching { Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) }.getOrDefault("时间未知")
