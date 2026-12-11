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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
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

fun organizedSupplement(preview: OrganizedChecklist, referenceLabel: String, unsureLabel: String): String = buildString {
    if (preview.referenceNotes.isNotEmpty()) {
        append(referenceLabel).append('\n')
        preview.referenceNotes.forEach { append("- ").append(it).append('\n') }
    }
    if (preview.uncertainItems.isNotEmpty()) {
        if (isNotEmpty()) append('\n')
        append(unsureLabel).append('\n')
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
    onSave: (title: String, checklist: DocumentBlock.Checklist, supplement: String) -> Unit,
    onRefine: (title: String, checklist: DocumentBlock.Checklist, supplement: String) -> Unit
) {
    val initial = remember(preview) { preview.toChecklist(sourceText) }
    var title by remember(preview) { mutableStateOf(preview.title.ifBlank { "" }) }
    var checklist by remember(preview) { mutableStateOf(initial) }
    var titleNotice by remember(preview) { mutableStateOf<String?>(null) }
    val hasTask = checklist.groups.any { group -> group.items.any { it.text.isNotBlank() || !it.note.isNullOrBlank() } }
    val titleLimitText = stringResource(R.string.ai_preview_title_limit)
    val defaultTitle = stringResource(R.string.checklist_default_title)
    val referenceLabel = stringResource(R.string.ai_preview_reference)
    val unsureLabel = stringResource(R.string.ai_preview_unsure)
    val supplement = remember(preview) { organizedSupplement(preview, referenceLabel, unsureLabel) }

    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surface) {
            Column(
                Modifier.fillMaxWidth().fillMaxHeight(0.9f).verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(stringResource(R.string.ai_preview_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.ai_preview_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                BasicTextField(
                    value = title,
                    onValueChange = {
                        if (it.length <= 200) { title = it; titleNotice = null } else titleNotice = titleLimitText
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("ai-organize-title"),
                    textStyle = MaterialTheme.typography.titleMedium.copy(color = Ink),
                    cursorBrush = SolidColor(Pine),
                    decorationBox = { inner -> Box { if (title.isEmpty()) Text(stringResource(R.string.ai_preview_checklist_title), color = Muted); inner() } }
                )
                titleNotice?.let { InfoNote(it) }
                ChecklistEditor(
                    checklist = checklist,
                    enabled = true,
                    onAddGroup = { color -> checklist = checklist.copy(groups = checklist.groups + ChecklistGroup(id = UUID.randomUUID().toString(), color = color)) },
                    onDeleteGroup = { id -> checklist = checklist.copy(groups = checklist.groups.filterNot { it.id == id }) },
                    onRenameGroup = { id, value ->
                        checklist = checklist.copy(groups = checklist.groups.map { if (it.id == id) it.copy(title = value) else it })
                    },
                    onSetGroupColor = { id, color ->
                        checklist = checklist.copy(groups = checklist.groups.map { if (it.id == id) it.copy(color = color) else it })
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
                    onToggleItem = { itemId, completed ->
                        checklist = checklist.copy(groups = checklist.groups.map { group ->
                            group.copy(items = group.items.map { if (it.id == itemId) it.copy(completed = completed) else it })
                        })
                    }
                )
                if (preview.referenceNotes.isNotEmpty()) {
                    Text(stringResource(R.string.ai_preview_reference), style = MaterialTheme.typography.titleSmall)
                    preview.referenceNotes.forEach { Text("- $it", color = Muted, style = MaterialTheme.typography.bodySmall) }
                }
                if (preview.uncertainItems.isNotEmpty()) {
                    Text(stringResource(R.string.ai_preview_unsure), style = MaterialTheme.typography.titleSmall)
                    preview.uncertainItems.forEach { Text("- $it", color = Muted, style = MaterialTheme.typography.bodySmall) }
                }
                if (!hasTask) InfoNote(stringResource(R.string.ai_preview_no_tasks))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCancel) { Text(stringResource(R.string.common_cancel)) }
                    TextButton(
                        onClick = { onRefine(title.ifBlank { defaultTitle }, checklist, supplement) }
                    ) { Text(stringResource(R.string.ai_refine)) }
                    TextButton(
                        onClick = { onSave(title.ifBlank { defaultTitle }, checklist, supplement) },
                        enabled = hasTask,
                        modifier = Modifier.testTag("ai-organize-save")
                    ) { Text(stringResource(R.string.ai_preview_save)) }
                }
            }
        }
    }

@Composable
fun AiOrganizePreviewDialog(
    preview: OrganizedChecklist,
    sourceText: String,
    onCancel: () -> Unit,
    onSave: (title: String, checklist: DocumentBlock.Checklist, supplement: String) -> Unit,
    onRefine: (title: String, checklist: DocumentBlock.Checklist, supplement: String) -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        AiOrganizePreviewContent(preview, sourceText, onCancel, onSave, onRefine)
    }
}
