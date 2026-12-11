package com.zpw.jianji.feature.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.ui.InfoNote
import com.zpw.jianji.ui.Muted

private const val MAX_RECORDS = 10
private const val MAX_CHARS = 20_000

@Composable
fun AiRecordPickerDialog(
    state: RecordState,
    onDismiss: () -> Unit,
    onAttach: (List<AiRecordContext>) -> Unit
) {
    val eligible = remember(state.entries.size, state.entries) {
        state.entries.filter { entry ->
            !entry.locked && entry.trashedAt == null &&
                (entry.date != null || entry.document().none { it is DocumentBlock.Checklist })
        }.sortedByDescending { it.updatedAt }
    }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var consent by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val selectedRecords = eligible.filter { it.id in selected }
    val selectedChars = selectedRecords.sumOf { it.title.length + it.body.length }
    val limitText = stringResource(R.string.ai_records_limit, MAX_RECORDS)
    val tooLong = stringResource(R.string.ai_records_too_long)

    fun toggle(entry: PreviewEntry) {
        if (entry.id in selected) {
            selected = selected - entry.id
            error = null
            return
        }
        if (selected.size >= MAX_RECORDS) {
            error = limitText
            return
        }
        if (selectedChars + entry.title.length + entry.body.length > MAX_CHARS) {
            error = tooLong
            return
        }
        selected = selected + entry.id
        error = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.ai_records_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.ai_records_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                Text(limitText, color = Muted, style = MaterialTheme.typography.bodySmall)
                InfoNote(stringResource(R.string.ai_records_ready, selected.size))
                if (eligible.isEmpty()) {
                    Text(stringResource(R.string.ai_records_empty), color = Muted)
                } else {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                        items(eligible, key = { it.id }) { entry ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = entry.id in selected,
                                    onCheckedChange = { toggle(entry) }
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        entry.title.ifBlank { entry.body.take(30).ifBlank { stringResource(R.string.home_no_body) } },
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1
                                    )
                                    Text(
                                        (if (entry.date != null) stringResource(R.string.home_type_diary) else stringResource(R.string.home_type_quick)) +
                                            (entry.date?.let { " · $it" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Muted
                                    )
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = consent, onCheckedChange = { consent = it })
                    Text(stringResource(R.string.ai_records_consent), style = MaterialTheme.typography.bodySmall)
                }
                error?.let { InfoNote(it) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty() && consent,
                onClick = {
                    onAttach(selectedRecords.map { entry ->
                        AiRecordContext(
                            id = entry.id,
                            title = entry.title,
                            date = entry.date?.toString(),
                            text = entry.body
                        )
                    })
                    onDismiss()
                }
            ) { Text(stringResource(R.string.ai_records_apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}
