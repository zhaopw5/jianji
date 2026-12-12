package com.zpw.jianji.feature.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zpw.jianji.R
import com.zpw.jianji.ui.*
import com.zpw.jianji.core.ai.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

@Composable
fun AiScreen(ai: AiViewModel, state: com.zpw.jianji.feature.editor.RecordState, onBack: () -> Unit, onConfig: () -> Unit, onHistory: () -> Unit, onMemory: () -> Unit) {
    var confirmNew by remember { mutableStateOf(false) }
    var recordPickerOpen by remember { mutableStateOf(false) }
    var plusMenu by remember { mutableStateOf(false) }
    var copiedTurn by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    val clipboard = LocalClipboardManager.current
    val suggestionSummary = stringResource(R.string.ai_suggestion_summary)
    val suggestionTodo = stringResource(R.string.ai_suggestion_todo)
    LaunchedEffect(ai.current.id, ai.current.turns.size, ai.busy, ai.chatStatus) {
        withFrameNanos { }
        scroll.animateScrollTo(scroll.maxValue)
    }
    LaunchedEffect(copiedTurn) {
        if (copiedTurn != null) { delay(1600); copiedTurn = null }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.semantics { contentDescription = "返回" }) { Text("‹", fontSize = 26.sp) }
            Text(stringResource(R.string.ai_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f), maxLines = 1)
            TextButton(onClick = onConfig) { Text(stringResource(R.string.ai_config_short), style = MaterialTheme.typography.bodyLarge) }
        }
        Row(Modifier.fillMaxWidth().height(44.dp).padding(start = 6.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onHistory, enabled = !ai.busy) { Text(stringResource(R.string.ai_history), style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.weight(1f))
            val newChatLabel = stringResource(R.string.ai_new_chat)
            FilledIconButton(
                onClick = { if (ai.prompt.isNotBlank()) confirmNew = true else ai.newChat() },
                enabled = !ai.busy,
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Pine,
                    contentColor = OnPine,
                    disabledContainerColor = Mist,
                    disabledContentColor = Muted
                ),
                modifier = Modifier.size(40.dp).semantics { contentDescription = newChatLabel }
            ) { Text("＋", fontSize = 22.sp, fontWeight = FontWeight.Medium) }
        }
        HorizontalDivider(color = Line)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (ai.current.turns.isEmpty()) {
                Spacer(Modifier.height(28.dp))
                Text(stringResource(R.string.ai_assistant_empty_title), style = MaterialTheme.typography.headlineMedium, color = Ink)
                Text(stringResource(R.string.ai_assistant_empty_hint), color = Muted)
                ai.attachedRecords.takeIf { it.isNotEmpty() }?.let { Text(stringResource(R.string.ai_records_selected, it.size), color = Pine, style = MaterialTheme.typography.bodySmall) }
                if (ai.saved != null) {
                    OutlinedButton(onClick = { ai.prompt = suggestionSummary }, modifier = Modifier.fillMaxWidth()) {
                        Text(suggestionSummary)
                    }
                    OutlinedButton(onClick = { ai.prompt = suggestionTodo }, modifier = Modifier.fillMaxWidth()) {
                        Text(suggestionTodo)
                    }
                }
            }
            ai.current.turns.forEach { turn ->
                if (turn.role == "user") {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        Surface(
                            color = Color.Transparent,
                            contentColor = Ink,
                            shape = RoundedCornerShape(18.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Pine.copy(alpha = 0.55f)),
                            modifier = Modifier.widthIn(max = 320.dp)
                        ) {
                            Text(turn.content, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                } else {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Line.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("AI", style = MaterialTheme.typography.labelLarge, color = Pine, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(turn.content))
                                    copiedTurn = turn.content
                                }) {
                                    Text(
                                        if (copiedTurn == turn.content) stringResource(R.string.ai_copied) else stringResource(R.string.ai_copy_answer),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            SelectionContainer {
                                AiMarkdownText(turn.content, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
            if (ai.busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("AI", style = MaterialTheme.typography.labelLarge, color = Pine)
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.ai_waiting), color = Muted)
                }
            }
            ai.chatStatus?.let { InfoNote(it) }
            if (ai.memoryEnabled && (ai.pendingMemories.isNotEmpty() || ai.memoryStatus != null)) {
                Surface(
                    color = Mist,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            ai.memoryStatus ?: stringResource(R.string.ai_memory_pending_badge, ai.pendingMemories.size),
                            color = Muted,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        if (ai.pendingMemories.isNotEmpty()) {
                            TextButton(onClick = onMemory) { Text(stringResource(R.string.ai_memory_go_confirm)) }
                        }
                    }
                }
            }
            if (ai.saved == null) {
                InfoNote(stringResource(R.string.ai_not_configured))
                TextButton(onClick = onConfig) { Text(stringResource(R.string.ai_config_title)) }
            }
        }
        if (ai.attachedRecords.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ai_records_selected, ai.attachedRecords.size), color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = ai::clearAttachedRecords, enabled = !ai.busy) { Text(stringResource(R.string.ai_records_clear)) }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ai.attachedRecords.forEach { record ->
                    Text("• ${record.title.ifBlank { record.text.take(24) }}", style = MaterialTheme.typography.bodySmall, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Surface(
            color = CardSurface,
            shape = RoundedCornerShape(24.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Line),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.Bottom) {
                Box {
                    TextButton(onClick = { plusMenu = true }, enabled = !ai.busy) { Text("＋", fontSize = 22.sp) }
                    DropdownMenu(expanded = plusMenu, onDismissRequest = { plusMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ai_attach_records)) },
                            onClick = { plusMenu = false; recordPickerOpen = true }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ai_attach_image_soon), color = Muted) },
                            onClick = { plusMenu = false },
                            enabled = false
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.ai_attach_file_soon), color = Muted) },
                            onClick = { plusMenu = false },
                            enabled = false
                        )
                    }
                }
                BasicTextField(
                    value = ai.prompt,
                    onValueChange = { if (it.length <= 8000) ai.prompt = it },
                    modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                    cursorBrush = SolidColor(Pine),
                    maxLines = 5,
                    decorationBox = { inner ->
                        if (ai.prompt.isEmpty()) {
                            Text(stringResource(R.string.ai_chat_hint), color = Muted, style = MaterialTheme.typography.bodyLarge)
                        }
                        inner()
                    }
                )
                Spacer(Modifier.width(4.dp))
                TextButton(
                    onClick = { if (ai.busy) ai.stop() else ai.send() },
                    enabled = ai.busy || ai.prompt.isNotBlank()
                ) {
                    Text(if (ai.busy) "■" else stringResource(R.string.ai_send), fontSize = 14.sp, color = if (ai.busy || ai.prompt.isNotBlank()) Pine else Muted)
                }
            }
        }
        Text(
            stringResource(R.string.ai_chat_persist_note),
            color = Muted,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp)
        )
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
fun AiConfigScreen(ai: AiViewModel, onBack: () -> Unit, onMemory: () -> Unit) {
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
            OutlinedButton(onClick = onMemory, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.ai_memory_title)) }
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
    var deleteTarget by remember { mutableStateOf<ChatSession?>(null) }
    var query by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        PageHeader(stringResource(R.string.ai_history), onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(stringResource(R.string.ai_history_search_hint)) },
                singleLine = true,
                label = { Text(stringResource(R.string.ai_history_search)) }
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ai_reference_history), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.ai_reference_history_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = ai.referenceHistory, onCheckedChange = ai::updateReferenceHistory)
            }
            Text(stringResource(R.string.ai_history_hint), color = Muted, style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.ai_chat_persist_note), color = Muted, style = MaterialTheme.typography.bodySmall)
            if (query.isNotBlank()) {
                val hits = ai.searchHistory(query)
                if (hits.isEmpty()) {
                    Text(stringResource(R.string.ai_history_search_empty), color = Muted)
                } else {
                    hits.forEach { hit ->
                        Surface(
                            color = CardSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Line),
                            modifier = Modifier.fillMaxWidth().clickable(enabled = !ai.busy) {
                                ai.select(hit.session); onBack()
                            }
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(hit.session.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    stringResource(if (hit.role == "user") R.string.ai_history_hit_user else R.string.ai_history_hit_assistant) + "：" + hit.snippet,
                                    color = Muted,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                val history = ai.sessions.filter { it.turns.isNotEmpty() }.reversed()
                if (history.isEmpty()) {
                    Text(stringResource(R.string.ai_no_history), style = MaterialTheme.typography.headlineMedium)
                    Text(stringResource(R.string.ai_history_empty_hint), color = Muted)
                }
                history.forEach { session ->
                    Surface(
                        color = CardSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Line),
                        modifier = Modifier.fillMaxWidth().clickable(enabled = !ai.busy) { ai.select(session); onBack() }
                    ) {
                        Row(Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(session.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(stringResource(R.string.ai_messages_count, session.turns.size), color = Muted, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { deleteTarget = session }, enabled = !ai.busy) {
                                Text(stringResource(R.string.ai_delete_chat), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
    deleteTarget?.let { session ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.ai_delete_chat)) },
            text = { Text(session.title) },
            confirmButton = {
                TextButton(onClick = { ai.deleteSession(session); deleteTarget = null }) {
                    Text(stringResource(R.string.ai_delete_chat), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text(stringResource(R.string.common_cancel)) } }
        )
    }
}
