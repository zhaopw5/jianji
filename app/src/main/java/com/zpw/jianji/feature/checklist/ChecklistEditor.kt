package com.zpw.jianji.feature.checklist

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.core.checklist.ChecklistLimits
import com.zpw.jianji.ui.Ink
import com.zpw.jianji.ui.InfoNote
import com.zpw.jianji.ui.Line
import com.zpw.jianji.ui.Muted
import com.zpw.jianji.ui.Paper
import com.zpw.jianji.ui.Pine

@Composable
fun ChecklistEditor(
    checklist: DocumentBlock.Checklist,
    enabled: Boolean,
    onAddGroup: (String?) -> Unit,
    onDeleteGroup: (String) -> Unit,
    onRenameGroup: (String, String) -> Unit,
    onSetGroupColor: (String, String?) -> Unit,
    onAddItem: (String) -> Unit,
    onDeleteItem: (String) -> Unit,
    onUpdateItemText: (String, String) -> Unit,
    onToggleItem: (String, Boolean) -> Unit
) {
    var sourceExpanded by remember(checklist.id) { mutableStateOf(false) }
    var limitMessage by remember(checklist.id) { mutableStateOf<String?>(null) }
    var addGroupColor by remember(checklist.id) { mutableStateOf<String?>(null) }
    var addGroupColorMenu by remember { mutableStateOf(false) }
    val reportLimit: (String) -> Unit = { limitMessage = it }
    val groupLimitMessage = stringResource(R.string.checklist_group_limit, ChecklistLimits.MAX_GROUP_TITLE_CHARS)
    val itemLimitMessage = stringResource(R.string.checklist_item_limit, ChecklistLimits.MAX_ITEM_TEXT_CHARS)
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
                            reportLimit(groupLimitMessage)
                        } else {
                            limitMessage = null
                            onRenameGroup(group.id, value)
                        }
                    },
                    onSetColor = { color -> onSetGroupColor(group.id, color) },
                    onAddItem = { onAddItem(group.id) },
                    onDeleteItem = { onDeleteItem(it) },
                    onUpdateItemText = { itemId, text ->
                        if (text.length > ChecklistLimits.MAX_ITEM_TEXT_CHARS) {
                            reportLimit(itemLimitMessage)
                        } else {
                            limitMessage = null
                            onUpdateItemText(itemId, text)
                        }
                    },
                    onToggleItem = { itemId, checked -> onToggleItem(itemId, checked) }
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().background(checklistGroupColor(ChecklistGroup(color = addGroupColor)))
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = { onAddGroup(addGroupColor); addGroupColor = null },
                enabled = enabled,
                modifier = Modifier.weight(1f).testTag("checklist-add-group")
            ) { Text(stringResource(R.string.checklist_add_group)) }
            val addGroupColorDesc = stringResource(R.string.checklist_group_color_desc)
            Box {
                IconButton(
                    onClick = { addGroupColorMenu = true },
                    enabled = enabled,
                    modifier = Modifier.size(34.dp).testTag("checklist-add-group-color")
                        .semantics { contentDescription = addGroupColorDesc }
                ) {
                    com.zpw.jianji.ui.ColorButtonIcon(
                        com.zpw.jianji.ui.ColorButtonStyleState.style,
                        Modifier.size(22.dp)
                    )
                }
                DropdownMenu(expanded = addGroupColorMenu, onDismissRequest = { addGroupColorMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.checklist_group_bg), style = MaterialTheme.typography.labelSmall, color = Muted) },
                        onClick = { addGroupColorMenu = false }
                    )
                    ChecklistGroupPalette.forEach { hex ->
                        DropdownMenuItem(
                            text = { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(20.dp).background(Color(android.graphics.Color.parseColor(hex)), RoundedCornerShape(4.dp)).border(1.dp, Muted, RoundedCornerShape(4.dp))); Spacer(Modifier.width(8.dp)); Text(hex) } },
                            onClick = { addGroupColorMenu = false; addGroupColor = hex }
                        )
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.checklist_restore_default)) }, onClick = { addGroupColorMenu = false; addGroupColor = null })
                }
            }
        }
        checklist.sourceText?.takeIf { it.isNotBlank() }?.let { source ->
            TextButton(
                onClick = { sourceExpanded = !sourceExpanded },
                modifier = Modifier.testTag("checklist-editor-source-toggle")
            ) { Text(stringResource(if (sourceExpanded) R.string.checklist_source_hide else R.string.checklist_source_show)) }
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
    onSetColor: (String?) -> Unit,
    onAddItem: () -> Unit,
    onDeleteItem: (String) -> Unit,
    onUpdateItemText: (String, String) -> Unit,
    onToggleItem: (String, Boolean) -> Unit
) {
    var colorMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("checklist-group-${group.id}"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.fillMaxWidth().background(checklistGroupColor(group)).padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicTextField(
                value = group.title,
                onValueChange = onRename,
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("checklist-group-title-${group.id}"),
                textStyle = MaterialTheme.typography.titleMedium.copy(color = Ink),
                cursorBrush = SolidColor(Pine),
                decorationBox = { inner -> Box { if (group.title.isEmpty()) Text(stringResource(R.string.checklist_group_hint), color = Muted, style = MaterialTheme.typography.titleMedium); inner() } }
            )
            val colorDesc = stringResource(R.string.checklist_group_color_desc)
            Box {
                IconButton(
                    onClick = { colorMenu = true },
                    enabled = enabled,
                    modifier = Modifier.size(34.dp).testTag("checklist-group-color-${group.id}")
                        .semantics { contentDescription = colorDesc }
                ) {
                    com.zpw.jianji.ui.ColorButtonIcon(
                        com.zpw.jianji.ui.ColorButtonStyleState.style,
                        Modifier.size(22.dp)
                    )
                }
                DropdownMenu(expanded = colorMenu, onDismissRequest = { colorMenu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.checklist_group_bg), style = MaterialTheme.typography.labelSmall, color = Muted) },
                        onClick = { colorMenu = false }
                    )
                    ChecklistGroupPalette.forEach { hex ->
                        DropdownMenuItem(
                            text = { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(20.dp).background(Color(android.graphics.Color.parseColor(hex)), RoundedCornerShape(4.dp)).border(1.dp, Muted, RoundedCornerShape(4.dp))); Spacer(Modifier.width(8.dp)); Text(hex) } },
                            onClick = { colorMenu = false; onSetColor(hex) }
                        )
                    }
                    DropdownMenuItem(text = { Text(stringResource(R.string.checklist_restore_default)) }, onClick = { colorMenu = false; onSetColor(null) })
                }
            }
            TextButton(onClick = { confirmDelete = true }, enabled = enabled, modifier = Modifier.testTag("checklist-delete-group-${group.id}")) { Text(stringResource(R.string.checklist_delete_group)) }
        }
        group.items.forEach { item ->
            key(item.id) {
                ChecklistItemEditor(
                    item = item,
                    enabled = enabled,
                    onDelete = { onDeleteItem(item.id) },
                    onText = { onUpdateItemText(item.id, it) },
                    onToggle = { onToggleItem(item.id, it) }
                )
            }
        }
        TextButton(onClick = onAddItem, enabled = enabled, modifier = Modifier.testTag("checklist-add-item-${group.id}")) {
            Text(stringResource(R.string.checklist_add_item))
        }
        HorizontalDivider(color = Line)
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.checklist_delete_group_title)) },
        text = { Text(stringResource(R.string.checklist_delete_group_text)) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.common_confirm_delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChecklistItemEditor(
    item: ChecklistItem,
    enabled: Boolean,
    onDelete: () -> Unit,
    onText: (String) -> Unit,
    onToggle: (Boolean) -> Unit
) {
    var confirmDelete by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 8.dp).testTag("checklist-item-${item.id}"), verticalAlignment = Alignment.Top) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Checkbox(
                checked = item.completed,
                onCheckedChange = onToggle,
                enabled = enabled,
                modifier = Modifier.size(24.dp).padding(top = 2.dp).testTag("checklist-edit-check-${item.id}")
            )
        }
        BasicTextField(
            value = item.text,
            onValueChange = onText,
            enabled = enabled,
            modifier = Modifier.weight(1f).padding(top = 2.dp, start = 4.dp).testTag("checklist-edit-text-${item.id}"),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink, textDecoration = if (item.completed) androidx.compose.ui.text.style.TextDecoration.LineThrough else null),
            cursorBrush = SolidColor(Pine),
            decorationBox = { inner -> Box { if (item.text.isEmpty()) Text(stringResource(R.string.checklist_item_hint), color = Muted); inner() } }
        )
        TextButton(onClick = { confirmDelete = true }, enabled = enabled, modifier = Modifier.testTag("checklist-delete-item-${item.id}")) { Text(stringResource(R.string.checklist_delete_item)) }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text(stringResource(R.string.checklist_delete_item_title)) },
        text = { Text(stringResource(R.string.checklist_delete_item_text)) },
        confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.common_confirm_delete)) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.common_cancel)) } }
    )
}
