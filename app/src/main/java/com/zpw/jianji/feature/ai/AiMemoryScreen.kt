package com.zpw.jianji.feature.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.core.ai.AiMemoryKind
import com.zpw.jianji.ui.CardSurface
import com.zpw.jianji.ui.InfoNote
import com.zpw.jianji.ui.Line
import com.zpw.jianji.ui.Muted
import com.zpw.jianji.ui.PageHeader
import com.zpw.jianji.ui.Pine

@Composable
fun AiMemoryScreen(ai: AiViewModel, onBack: () -> Unit) {
    var editingKind by remember { mutableStateOf<AiMemoryKind?>(null) }
    var editingIndex by remember { mutableStateOf<Int?>(null) }
    var clearKind by remember { mutableStateOf<AiMemoryKind?>(null) }
    var editingCandidate by remember { mutableStateOf<com.zpw.jianji.core.ai.AiMemoryCandidate?>(null) }
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.ai_memory_title), onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            InfoNote(stringResource(R.string.ai_memory_hint))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ai_memory_enable), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.ai_memory_enable_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = ai.memoryEnabled, onCheckedChange = ai::updateMemoryEnabled)
            }
            if (!ai.memoryEnabled) {
                InfoNote(stringResource(R.string.ai_memory_disabled_hint))
            } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ai_memory_auto), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.ai_memory_auto_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = ai.autoMemory, onCheckedChange = ai::updateAutoMemory)
            }
            Text(stringResource(R.string.ai_memory_pending), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.ai_memory_pending_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
            if (ai.pendingMemories.isEmpty()) {
                Text(stringResource(R.string.ai_memory_pending_empty), color = Muted, style = MaterialTheme.typography.bodyMedium)
            } else {
                ai.pendingMemories.forEach { candidate ->
                    Surface(
                        color = CardSurface,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Pine.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(candidate.text, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                stringResource(if (candidate.kind == AiMemoryKind.USER) R.string.ai_memory_user else R.string.ai_memory_assistant) +
                                    " · " + stringResource(R.string.ai_memory_source, candidate.source.ifBlank { "—" }),
                                color = Muted,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { editingCandidate = candidate }) { Text(stringResource(R.string.ai_memory_edit)) }
                                TextButton(onClick = { ai.rejectMemoryCandidate(candidate.id) }) { Text(stringResource(R.string.ai_memory_reject)) }
                                TextButton(onClick = { ai.approveMemoryCandidate(candidate.id) }) { Text(stringResource(R.string.ai_memory_approve), color = Pine) }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = Line)
            MemorySection(
                title = stringResource(R.string.ai_memory_user),
                hint = stringResource(R.string.ai_memory_user_hint),
                entries = ai.userMemories,
                limit = 1500,
                count = ai.userMemories.sumOf { it.length + 2 },
                onAdd = { editingKind = AiMemoryKind.USER; editingIndex = null },
                onEdit = { index -> editingKind = AiMemoryKind.USER; editingIndex = index },
                onDelete = { index -> ai.deleteMemory(AiMemoryKind.USER, index) },
                onClear = { clearKind = AiMemoryKind.USER }
            )
            MemorySection(
                title = stringResource(R.string.ai_memory_assistant),
                hint = stringResource(R.string.ai_memory_assistant_hint),
                entries = ai.assistantMemories,
                limit = 2200,
                count = ai.assistantMemories.sumOf { it.length + 2 },
                onAdd = { editingKind = AiMemoryKind.MEMORY; editingIndex = null },
                onEdit = { index -> editingKind = AiMemoryKind.MEMORY; editingIndex = index },
                onDelete = { index -> ai.deleteMemory(AiMemoryKind.MEMORY, index) },
                onClear = { clearKind = AiMemoryKind.MEMORY }
            )
            }
            InfoNote(stringResource(R.string.ai_memory_manual_note))
            ai.memoryStatus?.let { InfoNote(it) }
        }
    }
    editingKind?.let { kind ->
        val index = editingIndex
        val initial = index?.let { i ->
            if (kind == AiMemoryKind.USER) ai.userMemories.getOrNull(i) else ai.assistantMemories.getOrNull(i)
        }.orEmpty()
        MemoryEditDialog(
            initial = initial,
            isEdit = index != null,
            onDismiss = { editingKind = null; editingIndex = null },
            onSave = { text ->
                if (index == null) ai.addMemory(kind, text) else ai.updateMemory(kind, index, text)
                editingKind = null; editingIndex = null
            }
        )
    }
    editingCandidate?.let { candidate ->
        MemoryEditDialog(
            initial = candidate.text,
            isEdit = true,
            onDismiss = { editingCandidate = null },
            onSave = { text ->
                ai.updateMemoryCandidate(candidate.id, text)
                editingCandidate = null
            }
        )
    }
    clearKind?.let { kind ->
        AlertDialog(
            onDismissRequest = { clearKind = null },
            title = { Text(stringResource(R.string.ai_memory_clear_confirm_title)) },
            text = { Text(stringResource(R.string.ai_memory_clear_confirm_text)) },
            confirmButton = {
                TextButton(onClick = { ai.clearMemory(kind); clearKind = null }) {
                    Text(stringResource(R.string.ai_memory_clear), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { clearKind = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}

@Composable
private fun MemorySection(
    title: String,
    hint: String,
    entries: List<String>,
    limit: Int,
    count: Int,
    onAdd: () -> Unit,
    onEdit: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onClear: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Text(stringResource(R.string.ai_memory_count, count, limit), style = MaterialTheme.typography.bodySmall, color = Muted)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = onAdd) { Text(stringResource(R.string.ai_memory_add)) }
        if (entries.isNotEmpty()) TextButton(onClick = onClear) { Text(stringResource(R.string.ai_memory_clear)) }
    }
    if (entries.isEmpty()) {
        Text(stringResource(R.string.ai_memory_empty), color = Muted, style = MaterialTheme.typography.bodyMedium)
    }
    entries.forEachIndexed { index, entry ->
        Surface(
            color = CardSurface,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, Line.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(entry, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { onEdit(index) }) { Text(stringResource(R.string.ai_memory_edit)) }
                TextButton(onClick = { onDelete(index) }) {
                    Text(stringResource(R.string.ai_memory_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    HorizontalDivider(color = Line)
}

@Composable
private fun MemoryEditDialog(
    initial: String,
    isEdit: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isEdit) R.string.ai_memory_edit_title else R.string.ai_memory_add_title)) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(500) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.ai_memory_placeholder)) },
                minLines = 2,
                maxLines = 5
            )
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onSave(text) }) { Text(stringResource(R.string.common_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) } }
    )
}
