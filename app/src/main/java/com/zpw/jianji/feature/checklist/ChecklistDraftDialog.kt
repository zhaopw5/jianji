package com.zpw.jianji.feature.checklist

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.core.ai.OrganizeResult
import com.zpw.jianji.feature.ai.AiViewModel
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.ui.InfoNote
import com.zpw.jianji.ui.Muted
import kotlinx.coroutines.launch

@Composable
fun ChecklistDraftDialog(
    ai: AiViewModel,
    state: RecordState,
    entryId: String,
    blockId: String,
    onDismiss: () -> Unit,
    onAppended: (Int) -> Unit
) {
    val destination = ai.organizeDestination()
    val emptyMessage = stringResource(R.string.checklist_draft_empty)
    val failedMessage = stringResource(R.string.checklist_draft_failed)
    val tooLongMessage = stringResource(R.string.checklist_draft_too_long)
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.checklist_draft_title)) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.checklist_draft_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                if (destination == null) {
                    InfoNote(stringResource(R.string.checklist_draft_no_config))
                } else {
                    InfoNote(stringResource(R.string.checklist_draft_send_to, destination))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        if (it.length > 10_000) {
                            error = tooLongMessage
                        } else {
                            text = it
                            error = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 6,
                    maxLines = 12,
                    enabled = !busy,
                    placeholder = { Text(stringResource(R.string.checklist_draft_placeholder), color = Muted) }
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = consent, onCheckedChange = { consent = it }, enabled = !busy)
                    Text(stringResource(R.string.checklist_draft_consent), style = MaterialTheme.typography.bodySmall)
                }
                if (busy) Text(stringResource(R.string.checklist_draft_busy), color = Muted)
                error?.let { InfoNote(it) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = text.isNotBlank() && consent && destination != null && !busy,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        when (val result = ai.organizeDraftForAppend(text)) {
                            is OrganizeResult.Success -> {
                                val count = state.appendOrganizedChecklist(
                                    entryId = entryId,
                                    blockId = blockId,
                                    organized = result.checklist,
                                    sourceText = text
                                )
                                busy = false
                                if (count > 0) {
                                    onAppended(count)
                                    onDismiss()
                                } else {
                                    error = emptyMessage
                                }
                            }
                            is OrganizeResult.Failure -> {
                                busy = false
                                error = result.message.ifBlank { failedMessage }
                            }
                        }
                    }
                }
            ) { Text(stringResource(R.string.checklist_draft_action)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.common_cancel)) }
        }
    )
}
