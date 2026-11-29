package com.zpw.jianji.feature.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.zpw.jianji.core.ai.OrganizedChecklist
import com.zpw.jianji.feature.checklist.ChecklistEditor
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.ui.Ink
import com.zpw.jianji.ui.InfoNote
import com.zpw.jianji.ui.Muted
import com.zpw.jianji.ui.Pine
import java.util.UUID

fun organizedSupplement(preview: OrganizedChecklist): String = buildString {
    if (preview.referenceNotes.isNotEmpty()) {
        append("参考思路\n")
        preview.referenceNotes.forEach { append("- ").append(it).append('\n') }
    }
    if (preview.uncertainItems.isNotEmpty()) {
        if (isNotEmpty()) append('\n')
        append("待确认\n")
        preview.uncertainItems.forEach { append("- ").append(it).append('\n') }
    }
}.trimEnd()

private fun OrganizedChecklist.toChecklist(sourceText: String) = DocumentBlock.Checklist(
    id = UUID.randomUUID().toString(),
    sourceText = sourceText.takeIf { it.isNotBlank() },
    groups = sections.map { section ->
        ChecklistGroup(
            id = UUID.randomUUID().toString(),
            title = section.title,
            items = section.items.map { ChecklistItem(id = UUID.randomUUID().toString(), text = it.text, completed = false) }
        )
    }
)

@Composable
fun AiOrganizePreviewContent(
    preview: OrganizedChecklist,
    sourceText: String,
    onCancel: () -> Unit,
    onSave: (title: String, checklist: DocumentBlock.Checklist, supplement: String) -> Unit
) {
    val initial = remember(preview) { preview.toChecklist(sourceText) }
    var title by remember(preview) { mutableStateOf(preview.title.ifBlank { "待办清单" }) }
    var checklist by remember(preview) { mutableStateOf(initial) }
    var titleNotice by remember(preview) { mutableStateOf<String?>(null) }
    val supplement = remember(preview) { organizedSupplement(preview) }
    val hasTask = checklist.groups.any { group -> group.items.any { it.text.isNotBlank() || !it.note.isNullOrBlank() } }

    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().fillMaxHeight(0.9f).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("AI 整理预览", style = MaterialTheme.typography.titleLarge)
                Text("确认后才会转换为待办清单；取消不会改变原始随手记。", color = Muted, style = MaterialTheme.typography.bodySmall)
                BasicTextField(
                    value = title,
                    onValueChange = {
                        if (it.length <= 200) { title = it; titleNotice = null } else titleNotice = "标题最多 200 个字符。"
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ai-organize-title"),
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = Ink),
                    cursorBrush = SolidColor(Pine),
                    decorationBox = { inner -> Box { if (title.isEmpty()) Text("清单标题", color = Muted); inner() } }
                )
                titleNotice?.let { InfoNote(it) }
                ChecklistEditor(
                    checklist = checklist,
                    enabled = true,
                    onAddGroup = { checklist = checklist.copy(groups = checklist.groups + ChecklistGroup(id = UUID.randomUUID().toString())) },
                    onDeleteGroup = { id -> checklist = checklist.copy(groups = checklist.groups.filterNot { it.id == id }) },
                    onRenameGroup = { id, value ->
                        checklist = checklist.copy(groups = checklist.groups.map { if (it.id == id) it.copy(title = value) else it })
                    },
                    onAddItem = { groupId ->
                        checklist = checklist.copy(groups = checklist.groups.map {
                            if (it.id == groupId) it.copy(items = it.items + ChecklistItem(id = UUID.randomUUID().toString())) else it
                        })
                    },
                    onDeleteItem = { itemId ->
                        checklist = checklist.copy(groups = checklist.groups.map { group -> group.copy(items = group.items.filterNot { it.id == itemId }) })
                    },
                    onUpdateItemText = { itemId, value ->
                        checklist = checklist.copy(groups = checklist.groups.map { group ->
                            group.copy(items = group.items.map { if (it.id == itemId) it.copy(text = value) else it })
                        })
                    },
                    onUpdateItemNote = { itemId, value ->
                        checklist = checklist.copy(groups = checklist.groups.map { group ->
                            group.copy(items = group.items.map { if (it.id == itemId) it.copy(note = value.ifBlank { null }) else it })
                        })
                    },
                    onToggleItem = { itemId, completed ->
                        checklist = checklist.copy(groups = checklist.groups.map { group ->
                            group.copy(items = group.items.map { if (it.id == itemId) it.copy(completed = completed) else it })
                        })
                    }
                )
                if (preview.referenceNotes.isNotEmpty()) {
                    Text("参考思路", style = MaterialTheme.typography.titleSmall)
                    preview.referenceNotes.forEach { Text("- $it", color = Muted, style = MaterialTheme.typography.bodySmall) }
                }
                if (preview.uncertainItems.isNotEmpty()) {
                    Text("待确认", style = MaterialTheme.typography.titleSmall)
                    preview.uncertainItems.forEach { Text("- $it", color = Muted, style = MaterialTheme.typography.bodySmall) }
                }
                if (!hasTask) InfoNote("没有可执行任务。取消后可保留原随手记；不会保存空清单。")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text("取消") }
                    TextButton(
                        onClick = { onSave(title.ifBlank { "待办清单" }, checklist, supplement) },
                        enabled = hasTask,
                        modifier = Modifier.testTag("ai-organize-save")
                    ) { Text("保存为待办清单") }
                }
            }
        }
    }

@Composable
fun AiOrganizePreviewDialog(
    preview: OrganizedChecklist,
    sourceText: String,
    onCancel: () -> Unit,
    onSave: (title: String, checklist: DocumentBlock.Checklist, supplement: String) -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        AiOrganizePreviewContent(preview, sourceText, onCancel, onSave)
    }
}
