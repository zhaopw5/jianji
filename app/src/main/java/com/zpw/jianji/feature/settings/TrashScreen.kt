package com.zpw.jianji.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.ui.InfoNote
import com.zpw.jianji.ui.Muted
import com.zpw.jianji.ui.PageHeader
import com.zpw.jianji.ui.Pine
import com.zpw.jianji.ui.Paper

@Composable
fun TrashScreen(state: RecordState, onBack: () -> Unit) {
    var permanent by remember { mutableStateOf<PreviewEntry?>(null) }
    val trashed = state.entries.filter { it.trashedAt != null }.sortedByDescending { it.trashedAt }
    Column(Modifier.fillMaxSize()) {
        PageHeader("回收站", onBack)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { InfoNote("回收站不会自动清空。恢复后回到原日记/随手记分类；永久删除需要再次确认。") }
            state.lastError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (trashed.isEmpty()) item { Text("回收站是空的", color = Muted, modifier = Modifier.padding(vertical = 32.dp)) }
            items(trashed, key = { it.id }) { entry ->
                Card(colors = CardDefaults.cardColors(containerColor = Paper), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (entry.locked) "已加密记录（内容不可见）" else entry.title.ifBlank { entry.body.take(80).ifBlank { "图片记录" } },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(if (entry.date != null) "日记 · ${entry.date}" else "随手记", style = MaterialTheme.typography.bodySmall, color = Muted)
                        Row {
                            TextButton(onClick = { state.restoreFromTrash(entry) }, enabled = !state.permanentDeleteBusy) { Text("恢复") }
                            TextButton(onClick = { permanent = entry }, enabled = !state.permanentDeleteBusy) { Text("永久删除", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
    permanent?.let { entry ->
        AlertDialog(
            onDismissRequest = { permanent = null },
            title = { Text("永久删除这条记录？") },
            text = { Text("删除后无法恢复；只清理不再被任何记录引用的图片和密文。建议先导出完整 JSON 备份。") },
            confirmButton = { TextButton(onClick = { permanent = null; state.permanentlyDeleteFromTrash(entry) }) { Text("确认永久删除") } },
            dismissButton = { TextButton(onClick = { permanent = null }) { Text("取消") } }
        )
    }
}
