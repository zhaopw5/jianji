package com.zpw.jianji.feature.ai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zpw.jianji.R
import com.zpw.jianji.ui.*
import com.zpw.jianji.core.ai.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun AiScreen(ai: AiViewModel, state: com.zpw.jianji.feature.editor.RecordState, onBack: () -> Unit, onConfig: () -> Unit, onHistory: () -> Unit) {
    var confirmNew by remember { mutableStateOf(false) }
    var recordPickerOpen by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(ai.current.id, ai.current.turns.size, ai.busy, ai.chatStatus) {
        // A completed reply is shown at once; keep its start and status reachable from the composer.
        withFrameNanos { }
        scroll.animateScrollTo(scroll.maxValue)
    }
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.ai_title), onBack) { TextButton(onClick = onConfig) { Text(stringResource(R.string.ai_config_title)) } }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onHistory, enabled = !ai.busy) { Text(stringResource(R.string.ai_history)) }
            TextButton(onClick = { if (ai.prompt.isNotBlank()) confirmNew = true else ai.newChat() }, enabled = !ai.busy) { Text(stringResource(R.string.ai_new_chat)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { recordPickerOpen = true }, enabled = !ai.busy) { Text(stringResource(R.string.ai_records_button)) }
            if (ai.attachedRecords.isNotEmpty()) {
                Text(stringResource(R.string.ai_records_selected, ai.attachedRecords.size), style = MaterialTheme.typography.bodySmall, color = Muted)
                TextButton(onClick = ai::clearAttachedRecords, enabled = !ai.busy) { Text(stringResource(R.string.ai_records_clear)) }
            }
        }
        HorizontalDivider(color = Line)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (ai.current.turns.isEmpty()) {
                Text(stringResource(R.string.ai_empty_title), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(R.string.ai_empty_hint), color = Muted)
            }
            InfoNote(if (ai.saved == null) stringResource(R.string.ai_not_configured)
                else stringResource(R.string.ai_send_to, ai.saved!!.connection.baseUrl))
            ai.current.turns.forEach { turn ->
                Surface(color = if (turn.role == "user") Mist else MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(if (turn.role == "user") stringResource(R.string.ai_you) else stringResource(R.string.ai_title), style = MaterialTheme.typography.bodySmall, color = Pine)
                        Spacer(Modifier.height(8.dp)); Text(turn.content, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (ai.busy) Text(stringResource(R.string.ai_waiting), color = Pine)
            ai.chatStatus?.let { InfoNote(it) }
            Text(stringResource(R.string.ai_history_note), color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
            OutlinedTextField(value = ai.prompt, onValueChange = { if (it.length <= 8000) ai.prompt = it },
                modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.ai_chat_hint)) }, minLines = 2, maxLines = 4)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { if (ai.busy) ai.stop() else ai.send() }, enabled = ai.busy || ai.prompt.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (ai.busy) R.string.ai_stop else R.string.ai_send))
            }
        }
    }
    if (confirmNew) AlertDialog(onDismissRequest = { confirmNew = false }, title = { Text(stringResource(R.string.ai_new_chat_title)) },
        text = { Text(stringResource(R.string.ai_new_chat_text)) },
        confirmButton = { TextButton(onClick = { confirmNew = false; ai.newChat() }) { Text(stringResource(R.string.ai_new_chat_action)) } },
        dismissButton = { TextButton(onClick = { confirmNew = false }) { Text(stringResource(R.string.common_cancel)) } })
    if (recordPickerOpen) {
        AiRecordPickerDialog(
            state = state,
            onDismiss = { recordPickerOpen = false },
            onAttach = { ai.setAttachedRecords(it) }
        )
    }
}

@Composable
fun AiConfigScreen(ai: AiViewModel, onBack: () -> Unit) {
    var clear by remember { mutableStateOf(false) }
    var clearLogs by remember { mutableStateOf(false) }
    var modelQuery by remember { mutableStateOf("") }
    var modelMenu by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain"), ai::exportLogs)
    val enabled = !ai.configBusy && !ai.busy
    val diagPrefix = stringResource(R.string.ai_diag_filename_prefix)
    val destination = runCatching { endpointUrl(AiConnection(ai.baseUrl.trim(), ai.model.trim(), ai.protocol)) }.getOrNull()
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.ai_config_title), onBack) {
            TextButton(enabled = !ai.logBusy, onClick = {
                export.launch(diagPrefix + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".txt")
            }) { Text(stringResource(R.string.ai_export_log)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(stringResource(R.string.ai_choose_preset), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.ai_preset_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { ai.preset("DeepSeek") }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("DeepSeek") }
                OutlinedButton(onClick = { ai.preset("OpenAI") }, enabled = enabled, modifier = Modifier.weight(1f)) { Text("OpenAI") }
            }
            OutlinedButton(onClick = { ai.preset("sub2API") }, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ai_preset_custom)) }
            Text(stringResource(R.string.ai_protocol), style = MaterialTheme.typography.titleMedium)
            Row {
                RadioButton(selected = ai.protocol == AiProtocol.RESPONSES, enabled = enabled, onClick = { ai.protocol = AiProtocol.RESPONSES; ai.draftConsent = false })
                Text(stringResource(R.string.ai_protocol_responses), modifier = Modifier.weight(1f).padding(top = 12.dp))
            }
            Row {
                RadioButton(selected = ai.protocol == AiProtocol.CHAT_COMPLETIONS, enabled = enabled, onClick = { ai.protocol = AiProtocol.CHAT_COMPLETIONS; ai.draftConsent = false })
                Text(stringResource(R.string.ai_protocol_chat), modifier = Modifier.weight(1f).padding(top = 12.dp))
            }
            OutlinedTextField(ai.baseUrl, { ai.baseUrl = it; ai.draftConsent = false; ai.clearModelOptions() }, Modifier.fillMaxWidth(), enabled = enabled,
                label = { Text(stringResource(R.string.ai_base_url)) }, placeholder = { Text(stringResource(R.string.ai_url_placeholder)) }, singleLine = true)
            Text(stringResource(R.string.ai_base_url_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(ai.key, { ai.key = it }, Modifier.fillMaxWidth(), enabled = enabled, label = { Text("API Key") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true)
            Text(stringResource(R.string.ai_key_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(ai.model, { ai.model = it }, Modifier.weight(1f), enabled = enabled, label = { Text(stringResource(R.string.ai_model_id)) }, singleLine = true)
                OutlinedButton(onClick = ai::searchModels, enabled = enabled && !ai.modelsBusy) {
                    Text(stringResource(if (ai.modelsBusy) R.string.ai_searching else R.string.ai_search_models))
                }
            }
            Text(stringResource(R.string.ai_search_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
            if (ai.modelOptions.isNotEmpty()) {
                Box(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = modelQuery,
                        onValueChange = { modelQuery = it; modelMenu = true },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = enabled,
                        label = { Text(stringResource(R.string.ai_filter_models, ai.modelOptions.size)) },
                        placeholder = { Text(stringResource(R.string.ai_filter_hint)) },
                        singleLine = true
                    )
                    DropdownMenu(
                        expanded = modelMenu,
                        onDismissRequest = { modelMenu = false },
                        modifier = Modifier.fillMaxWidth(0.92f)
                    ) {
                        val filtered = ai.modelOptions.filter { it.contains(modelQuery.trim(), ignoreCase = true) }
                        if (filtered.isEmpty()) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.ai_no_models), color = Muted) }, onClick = { modelMenu = false })
                        } else {
                            filtered.take(100).forEach { option ->
                                DropdownMenuItem(text = { Text(option) }, onClick = {
                                    ai.model = option
                                    modelQuery = ""
                                    modelMenu = false
                                })
                            }
                        }
                    }
                }
            }
            InfoNote(stringResource(R.string.ai_request_url, destination ?: stringResource(R.string.ai_invalid_url)))
            Row {
                Checkbox(checked = ai.draftConsent, onCheckedChange = { ai.draftConsent = it }, enabled = enabled)
                Text(stringResource(R.string.ai_consent), Modifier.weight(1f).padding(top = 10.dp))
            }
            Button(onClick = ai::saveConfig, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ai_save)) }
            OutlinedButton(onClick = ai::testConnection, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ai_test)) }
            Text(stringResource(R.string.ai_test_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
            ai.configStatus?.let { InfoNote(it) }
            ai.logStatus?.let { InfoNote(it) }
            if (ai.configBusy) Text(stringResource(R.string.ai_processing), color = Pine)
            HorizontalDivider(color = Line)
            Text(stringResource(R.string.ai_diagnostics), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ai_diag_hint), color = Muted)
            Text(stringResource(R.string.ai_log_hint), style = MaterialTheme.typography.bodySmall, color = Muted)
            TextButton(onClick = { clearLogs = true }, enabled = !ai.logBusy) { Text(stringResource(R.string.ai_clear_logs)) }
            TextButton(onClick = { clear = true }, enabled = enabled && ai.saved != null) { Text(stringResource(R.string.ai_clear_connection)) }
            HorizontalDivider(color = Line)
            Text(stringResource(R.string.ai_record_access), style = MaterialTheme.typography.titleMedium)
            InfoNote(stringResource(R.string.ai_record_access_text))
        }
    }
    if (clearLogs) AlertDialog(onDismissRequest = { clearLogs = false }, title = { Text(stringResource(R.string.ai_clear_logs_title)) },
        text = { Text(stringResource(R.string.ai_clear_logs_text)) },
        confirmButton = { TextButton(onClick = { clearLogs = false; ai.clearLogs() }) { Text(stringResource(R.string.ai_clear_logs_confirm)) } },
        dismissButton = { TextButton(onClick = { clearLogs = false }) { Text(stringResource(R.string.common_cancel)) } })
    if (clear) AlertDialog(onDismissRequest = { clear = false }, title = { Text(stringResource(R.string.ai_clear_connection_title)) }, text = { Text(stringResource(R.string.ai_clear_connection_text)) },
        confirmButton = { TextButton(onClick = { clear = false; ai.clearConfig() }) { Text(stringResource(R.string.ai_clear_connection_confirm)) } },
        dismissButton = { TextButton(onClick = { clear = false }) { Text(stringResource(R.string.common_cancel)) } })
}

@Composable
fun AiHistoryScreen(ai: AiViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.ai_history), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            InfoNote(stringResource(R.string.ai_history_screen_note))
            val history = ai.sessions.filter { it.turns.isNotEmpty() }.reversed()
            if (history.isEmpty()) { Text(stringResource(R.string.ai_no_history), style = MaterialTheme.typography.headlineMedium); Text(stringResource(R.string.ai_history_empty_hint), color = Muted) }
            history.forEach { session ->
                OutlinedButton(onClick = { ai.select(session); onBack() }, modifier = Modifier.fillMaxWidth(), enabled = !ai.busy) { Text(session.title) }
            }
        }
    }
}
