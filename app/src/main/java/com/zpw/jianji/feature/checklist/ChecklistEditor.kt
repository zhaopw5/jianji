package com.zpw.jianji.feature.checklist

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.core.checklist.ChecklistLimits
import com.zpw.jianji.ui.Ink
import com.zpw.jianji.ui.InfoNote
import com.zpw.jianji.ui.Line
import com.zpw.jianji.ui.Muted
import com.zpw.jianji.ui.Pine

@Composable
fun ChecklistEditor(
    checklist: DocumentBlock.Checklist,
    enabled: Boolean,
    onAddGroup: () -> Unit,
    onDeleteGroup: (String) -> Unit,
    onRenameGroup: (String, String) -> Unit,
    onAddItem: (String) -> Unit,
    onDeleteItem: (String) -> Unit,
    onUpdateItemText: (String, String) -> Unit,
    onUpdateItemNote: (String, String) -> Unit,
    onToggleItem: (String, Boolean) -> Unit
) {
    var sourceExpanded by remember(checklist.id) { mutableStateOf(false) }
    var limitMessage by remember(checklist.id) { mutableStateOf<String?>(null) }
    val reportLimit: (String) -> Unit = { limitMessage = it }
    Column(Modifier.fillMaxWidth().testTag("checklist-editor"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        limitMessage?.let { InfoNote(it) }
        checklist.groups.forEach { group ->
            key(group.id) {
                ChecklistGroupEditor(
                    group = group,
                    enabled = enabled,
                    onDelete = { onDeleteGroup(group.id) },
                    onRename = { value ->
                        if (value.length > ChecklistLimits.MAX_GROUP_TITLE_CHARS) {
                            reportLimit("分组标题最多 ${ChecklistLimits.MAX_GROUP_TITLE_CHARS} 个字符，本次输入未保存。")
                        } else {
                            limitMessage = null
                            onRenameGroup(group.id, value)
                        }
                    },
                    onAddItem = { onAddItem(group.id) },
                    onDeleteItem = { onDeleteItem(it) },
                    onUpdateItemText = { itemId, text ->
                        if (text.length > ChecklistLimits.MAX_ITEM_TEXT_CHARS) {
                            reportLimit("事项文字最多 ${ChecklistLimits.MAX_ITEM_TEXT_CHARS} 个字符，本次输入未保存。")
                        } else {
                            limitMessage = null
                            onUpdateItemText(itemId, text)
                        }
                    },
                    onUpdateItemNote = { itemId, note ->
                        if (note.length > ChecklistLimits.MAX_ITEM_NOTE_CHARS) {
                            reportLimit("备注最多 ${ChecklistLimits.MAX_ITEM_NOTE_CHARS} 个字符，本次输入未保存。")
                        } else {
                            limitMessage = null
                            onUpdateItemNote(itemId, note)
                        }
                    },
                    onToggleItem = { itemId, checked -> onToggleItem(itemId, checked) }
                )
            }
        }
        TextButton(onClick = onAddGroup, enabled = enabled, modifier = Modifier.testTag("checklist-add-group")) {
            Text("＋ 新增分组")
        }
        checklist.sourceText?.takeIf { it.isNotBlank() }?.let { source ->
            TextButton(
                onClick = { sourceExpanded = !sourceExpanded },
                modifier = Modifier.testTag("checklist-editor-source-toggle")
            ) { Text(if (sourceExpanded) "收起原始语音记录" else "显示原始语音记录") }
            if (sourceExpanded) Text(source, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
    }
}

@Composable
private fun ChecklistGroupEditor(
    group: ChecklistGroup,
    enabled: Boolean,
    onDelete: () -> Unit,
    onRename: (String) -> Unit,
    onAddItem: () -> Unit,
    onDeleteItem: (String) -> Unit,
    onUpdateItemText: (String, String) -> Unit,
    onUpdateItemNote: (String, String) -> Unit,
    onToggleItem: (String, Boolean) -> Unit
) {
    Column(Modifier.fillMaxWidth().testTag("checklist-group-${group.id}"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = group.title,
                onValueChange = onRename,
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("checklist-group-title-${group.id}"),
                textStyle = MaterialTheme.typography.titleMedium.copy(color = Ink),
                cursorBrush = SolidColor(Pine),
                decorationBox = { inner -> Box { if (group.title.isEmpty()) Text("分组名称", color = Muted, style = MaterialTheme.typography.titleMedium); inner() } }
            )
            TextButton(onClick = onDelete, enabled = enabled, modifier = Modifier.testTag("checklist-delete-group-${group.id}")) { Text("删除分组") }
        }
        group.items.forEach { item ->
            key(item.id) {
                ChecklistItemEditor(
                    item = item,
                    enabled = enabled,
                    onDelete = { onDeleteItem(item.id) },
                    onText = { onUpdateItemText(item.id, it) },
                    onNote = { onUpdateItemNote(item.id, it) },
                    onToggle = { onToggleItem(item.id, it) }
                )
            }
        }
        TextButton(onClick = onAddItem, enabled = enabled, modifier = Modifier.testTag("checklist-add-item-${group.id}")) {
            Text("＋ 新增事项")
        }
        HorizontalDivider(color = Line)
    }
}

@Composable
private fun ChecklistItemEditor(
    item: ChecklistItem,
    enabled: Boolean,
    onDelete: () -> Unit,
    onText: (String) -> Unit,
    onNote: (String) -> Unit,
    onToggle: (Boolean) -> Unit
) {
    Column(Modifier.fillMaxWidth().testTag("checklist-item-${item.id}"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = item.completed, onCheckedChange = onToggle, enabled = enabled, modifier = Modifier.testTag("checklist-edit-check-${item.id}"))
            BasicTextField(
                value = item.text,
                onValueChange = onText,
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("checklist-edit-text-${item.id}"),
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink, textDecoration = if (item.completed) androidx.compose.ui.text.style.TextDecoration.LineThrough else null),
                cursorBrush = SolidColor(Pine),
                decorationBox = { inner -> Box { if (item.text.isEmpty()) Text("事项", color = Muted); inner() } }
            )
            TextButton(onClick = onDelete, enabled = enabled, modifier = Modifier.testTag("checklist-delete-item-${item.id}")) { Text("删除") }
        }
        BasicTextField(
            value = item.note.orEmpty(),
            onValueChange = onNote,
            enabled = enabled,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(start = 48.dp).testTag("checklist-edit-note-${item.id}"),
            textStyle = MaterialTheme.typography.bodySmall.copy(color = Muted),
            cursorBrush = SolidColor(Pine),
            decorationBox = { inner -> Box { if (item.note.isNullOrBlank()) Text("备注（可选）", color = Muted, style = MaterialTheme.typography.bodySmall); inner() } }
        )
    }
}
