package com.zpw.jianji.feature.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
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
        PageHeader(stringResource(R.string.trash_title), onBack)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { InfoNote(stringResource(R.string.trash_hint)) }
            state.lastError?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            if (trashed.isEmpty()) item { Text(stringResource(R.string.trash_empty), color = Muted, modifier = Modifier.padding(vertical = 32.dp)) }
            items(trashed, key = { it.id }) { entry ->
                Card(colors = CardDefaults.cardColors(containerColor = Paper), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (entry.locked) stringResource(R.string.trash_locked) else entry.title.ifBlank { entry.body.take(80).ifBlank { stringResource(R.string.home_picture_record) } },
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(if (entry.date != null) stringResource(R.string.reader_diary) + " · " + entry.date else stringResource(R.string.reader_quick), style = MaterialTheme.typography.bodySmall, color = Muted)
                        Row {
                            TextButton(onClick = { state.restoreFromTrash(entry) }, enabled = !state.permanentDeleteBusy) { Text(stringResource(R.string.trash_restore)) }
                            TextButton(onClick = { permanent = entry }, enabled = !state.permanentDeleteBusy) { Text(stringResource(R.string.trash_delete), color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
        }
    }
    permanent?.let { entry ->
        AlertDialog(
            onDismissRequest = { permanent = null },
            title = { Text(stringResource(R.string.trash_permanent_title)) },
            text = { Text(stringResource(R.string.trash_permanent_text)) },
            confirmButton = { TextButton(onClick = { permanent = null; state.permanentlyDeleteFromTrash(entry) }) { Text(stringResource(R.string.trash_confirm_permanent)) } },
            dismissButton = { TextButton(onClick = { permanent = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}
