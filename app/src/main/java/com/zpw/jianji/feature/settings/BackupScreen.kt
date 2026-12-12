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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.core.export.*
import com.zpw.jianji.feature.ai.AiViewModel
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.ui.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.LocalDateTime

@Composable
fun BackupScreen(state: RecordState, backup: BackupViewModel, ai: AiViewModel, onBack: () -> Unit) {
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { backup.export(it, "json") }
    val zip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { backup.export(it, "zip") }
    val recovery = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { backup.export(it, "recovery") }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), backup::prepare)
    val aiExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { ai.exportAiData(it) }
    val aiOpen = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { ai.prepareAiImport(it) }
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
    val filePrefix = stringResource(R.string.backup_filename_prefix)
    val readableSuffix = stringResource(R.string.backup_suffix_readable)
    val recoverySuffix = stringResource(R.string.backup_suffix_recovery)
    val batchJsonName = stringResource(R.string.backup_batch_json_filename)
    val batchTxtName = stringResource(R.string.backup_batch_txt_filename)
    val name = { filePrefix + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) }
    BackHandler(backup.busy || backup.plan != null) { if (!backup.busy) backup.discardPlan() }
    Column(Modifier.fillMaxSize()) {
        PageHeader(if (backup.plan == null) stringResource(R.string.data_title) else stringResource(R.string.data_restore_preview), { if (!backup.busy) { if (backup.plan != null) backup.discardPlan() else onBack() } })
        val plan = backup.plan
        if (plan == null) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.data_backup_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.data_backup_hint), color = Muted)
                Button(onClick = { json.launch(name() + ".json") }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.data_export_json)) }
                OutlinedButton(onClick = { batchSelected.clear(); batchOpen = true }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.data_batch_export)) }
                OutlinedButton(onClick = { open.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.data_choose_backup)) }
                InfoNote(stringResource(R.string.data_import_hint))
                backup.status?.let { InfoNote(it) }
                if (backup.cancellable) TextButton(onClick = backup::cancel) { Text(stringResource(R.string.data_cancel_operation)) }
                HorizontalDivider(color = Line)
                Text(stringResource(R.string.ai_data_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.ai_data_hint), color = Muted)
                Button(onClick = { aiExport.launch(name() + "_ai-data.json") }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ai_data_export))
                }
                OutlinedButton(onClick = { aiOpen.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ai_data_import))
                }
                ai.aiDataStatus?.let { InfoNote(it) }
                HorizontalDivider(color = Line)
                Text(stringResource(R.string.data_readable_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.data_readable_hint), color = Muted)
                OutlinedButton(onClick = { zip.launch(name() + readableSuffix + ".zip") }, enabled = !backup.busy && state.ready, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.data_export_zip)) }
                if (backup.recoveryAvailable) {
                    HorizontalDivider(color = Line)
                    Text(stringResource(R.string.data_recovery_title), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.data_recovery_hint), color = Muted)
                    TextButton(onClick = { recovery.launch(name() + recoverySuffix + ".json") }, enabled = !backup.busy) { Text(stringResource(R.string.data_export_recovery)) }
                    TextButton(onClick = { undo = true }, enabled = !backup.busy) { Text(stringResource(R.string.data_undo)) }
                }
                if (state.legacyCount > 0) OutlinedButton(onClick = state::recoverLegacyPictures, enabled = !state.busy && !backup.busy) { Text(stringResource(R.string.data_recover_legacy, state.legacyCount)) }
                Text(stringResource(R.string.data_limits), style = MaterialTheme.typography.bodySmall, color = Muted)
                HorizontalDivider(color = Line)
                Text(stringResource(R.string.data_trash_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.data_trash_hint), color = Muted)
                OutlinedButton(onClick = { state.page = com.zpw.jianji.prototype.Page.TRASH }, enabled = !backup.busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.data_open_trash)) }
                if (state.cleanupPending) {
                    Text(stringResource(R.string.data_cleanup_pending), color = Muted)
                    Button(onClick = state::retryPendingCleanup, enabled = !state.cleanupBusy, modifier = Modifier.fillMaxWidth()) {
                        Text(if (state.cleanupBusy) stringResource(R.string.data_cleanup_retrying) else stringResource(R.string.data_cleanup_retry))
                    }
                }
                state.cleanupStatus?.let { InfoNote(it) }
            }
        } else {
            val conflicts = plan.rows.count { it.kind == ImportKind.CONFLICT }
            InfoNote(stringResource(R.string.data_preview_summary, plan.rows.count { it.kind == ImportKind.NEW }, plan.rows.count { it.kind == ImportKind.DUPLICATE }, conflicts))
            Row { TextButton(onClick = { plan.rows.filter { it.kind == ImportKind.CONFLICT }.forEach { backup.replacements[it.incoming.id] = true } }, enabled = !backup.busy) { Text(stringResource(R.string.data_conflicts_all_backup)) }
                TextButton(onClick = { backup.replacements.clear() }, enabled = !backup.busy) { Text(stringResource(R.string.data_keep_all_local)) } }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(plan.rows, key = { it.incoming.id }) { row ->
                    Column {
                        Text(row.incoming.date?.toString() ?: stringResource(R.string.data_quick_note), color = Pine)
                        Text(stringResource(R.string.data_backup_prefix) + if (row.incoming.locked) stringResource(R.string.data_encrypted_backup) else row.incoming.title.ifBlank { row.incoming.body.take(80).ifBlank { stringResource(R.string.data_picture_or_empty) } })
                        Text(stringResource(R.string.data_modified_at, displayTime(row.incoming.updatedAt)), style = MaterialTheme.typography.bodySmall, color = Muted)
                        row.locals.forEach { local -> Text(stringResource(R.string.data_local_prefix) + if (local.locked) stringResource(R.string.data_encrypted_local) else local.title.ifBlank { local.body.take(80) }); Text(stringResource(R.string.data_modified_at, displayTime(local.updatedAt)), style = MaterialTheme.typography.bodySmall, color = Muted) }
                        when (row.kind) {
                            ImportKind.CONFLICT -> Row { Checkbox(checked = backup.replacements[row.incoming.id] == true, onCheckedChange = { backup.replacements[row.incoming.id] = it }, enabled = !backup.busy); Text(stringResource(R.string.data_replace_local), Modifier.padding(top = 12.dp)) }
                            ImportKind.AMBIGUOUS -> Text(stringResource(R.string.data_ambiguous), color = MaterialTheme.colorScheme.error)
                            ImportKind.DUPLICATE -> Text(stringResource(R.string.data_duplicate), color = Muted)
                            ImportKind.NEW -> Text(stringResource(R.string.data_new), color = Pine)
                        }
                        HorizontalDivider(color = Line)
                    }
                }
            }
            backup.status?.let { InfoNote(it) }
            Button(onClick = { confirm = true }, enabled = !backup.busy, modifier = Modifier.fillMaxWidth().padding(16.dp)) { Text(if (backup.busy) stringResource(R.string.data_restoring) else stringResource(R.string.data_confirm_restore)) }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(stringResource(R.string.data_restore_confirm_title)) }, text = { Text(stringResource(R.string.data_restore_confirm_text)) },
        confirmButton = { TextButton(onClick = { confirm = false; backup.apply() }) { Text(stringResource(R.string.data_start_restore)) } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.common_cancel)) } })
    if (undo) AlertDialog(onDismissRequest = { undo = false }, title = { Text(stringResource(R.string.data_undo_confirm_title)) }, text = { Text(stringResource(R.string.data_undo_confirm_text)) },
        confirmButton = { TextButton(onClick = { undo = false; backup.undo() }) { Text(stringResource(R.string.data_confirm_undo)) } }, dismissButton = { TextButton(onClick = { undo = false }) { Text(stringResource(R.string.common_cancel)) } })
    if (batchOpen) {
        val candidates = state.entries.filter { it.trashedAt == null }
        val allSelected = candidates.isNotEmpty() && candidates.all { batchSelected.contains(it.id) }
        AlertDialog(
            onDismissRequest = { batchOpen = false },
            title = { Text(stringResource(R.string.data_batch_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.data_select_all), Modifier.weight(1f))
                        Checkbox(checked = allSelected, onCheckedChange = { checked ->
                            batchSelected.clear()
                            if (checked) batchSelected.addAll(candidates.map { it.id })
                        })
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.data_merge_one), Modifier.weight(1f))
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
                                        (entry.date?.toString() ?: stringResource(R.string.data_quick_note)) + " · " + entry.title.ifBlank { entry.body.take(24).ifBlank { stringResource(R.string.data_no_title) } },
                                        maxLines = 1,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    Text(stringResource(R.string.data_selected_count, batchSelected.size), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            },
            confirmButton = {
                Row {
                    TextButton(enabled = batchSelected.isNotEmpty() && !backup.busy, onClick = {
                        if (batchMerge) batchJsonFile.launch(batchJsonName) else { batchKind = "json"; batchTree.launch(null) }
                    }) { Text(stringResource(R.string.data_batch_json)) }
                    TextButton(enabled = batchSelected.isNotEmpty() && !backup.busy, onClick = {
                        if (batchMerge) batchTxtFile.launch(batchTxtName) else { batchKind = "txt"; batchTree.launch(null) }
                    }) { Text(stringResource(R.string.data_batch_txt)) }
                }
            },
            dismissButton = { TextButton(onClick = { batchOpen = false }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
    if (ai.aiImportPending) {
        AlertDialog(
            onDismissRequest = ai::cancelAiImport,
            title = { Text(stringResource(R.string.ai_data_import_confirm_title)) },
            text = { Text(stringResource(R.string.ai_data_import_confirm_text)) },
            confirmButton = {
                TextButton(onClick = ai::applyAiImport) {
                    Text(stringResource(R.string.ai_data_import_confirm_action), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = ai::cancelAiImport) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}
@Composable
private fun displayTime(time: Long): String = runCatching { Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")) }.getOrDefault(stringResource(R.string.data_unknown_time))
