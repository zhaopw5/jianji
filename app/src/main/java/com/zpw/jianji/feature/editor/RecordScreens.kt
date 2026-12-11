package com.zpw.jianji.feature.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import com.zpw.jianji.R
import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zpw.jianji.prototype.*
import com.zpw.jianji.ui.*
import com.zpw.jianji.feature.home.LockMark
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.onFocusChanged
import com.zpw.jianji.feature.settings.BackupViewModel
import com.zpw.jianji.feature.ai.AiViewModel
import com.zpw.jianji.feature.ai.AiOrganizePreviewDialog
import com.zpw.jianji.feature.ai.AiRefineDialog
import com.zpw.jianji.feature.ai.NotePolishPreviewDialog
import com.zpw.jianji.feature.settings.ColorPickerDialog
import com.zpw.jianji.feature.checklist.ChecklistReadView
import com.zpw.jianji.feature.checklist.ChecklistEditor
import com.zpw.jianji.feature.checklist.ChecklistDraftDialog
import com.zpw.jianji.feature.checklist.ChecklistQueueStatus
import com.zpw.jianji.core.export.ReadableExport
import com.zpw.jianji.core.text.CharacterCount
import android.content.Intent
import kotlinx.coroutines.launch

private val EditorTextColors = listOf("#C0392B", "#B8860B", "#2E7D5B", "#2F6F9F")

private data class AiRefineTarget(
    val kind: String,
    val title: String,
    val body: String? = null,
    val checklist: com.zpw.jianji.prototype.DocumentBlock.Checklist? = null,
    val supplement: String = "",
    val condense: Boolean = false
)

/** Gate every sensitive record page before any title/body/picture is composed. */
@Composable
fun SensitiveContentGate(hidden: Boolean, content: @Composable () -> Unit) {
    if (hidden) {
        SensitiveHiddenScreen()
    } else {
        content()
    }
}

@Composable
fun SensitiveHiddenScreen() {
    Column(
        Modifier.fillMaxSize().padding(24.dp).testTag("sensitive-hidden-screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        LockMark()
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.sensitive_hidden_title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.sensitive_hidden_hint), color = Muted)
    }
}

@Composable
fun EditorScreen(state: RecordState, ai: AiViewModel, onPickPicture: () -> Unit) {
    val context = LocalContext.current
    val editingChecklist = state.draftBlocks.any { it is DocumentBlock.Checklist }
    val scope = rememberCoroutineScope()
    val editorScroll = rememberScrollState()
    val density = LocalDensity.current
    val caretBottomPadding = with(density) { 56.dp.toPx() }
    var editorViewportTop by remember { mutableStateOf(0f) }
    var editorViewportHeight by remember { mutableStateOf(0) }
    var aiConsent by remember { mutableStateOf(false) }
    var aiChoice by remember { mutableStateOf(false) }
    var aiMode by remember { mutableStateOf("polish") }
    var aiConfirmedDestination by remember { mutableStateOf<String?>(null) }
    var aiConsentSnapshot by remember { mutableStateOf<com.zpw.jianji.core.ai.AiOrganizeConsent?>(null) }
    var aiNotice by remember { mutableStateOf<String?>(null) }
    var aiRefineTarget by remember { mutableStateOf<AiRefineTarget?>(null) }
    var colorMenu by remember { mutableStateOf(false) }
    var customColorOpen by remember { mutableStateOf(false) }
    var checklistDraftOpen by remember { mutableStateOf(false) }
    val canOrganize = state.active?.date == null && state.active?.locked != true &&
        state.draftBlocks.none { it is DocumentBlock.Checklist } && !state.busy && !state.imageBusy &&
        !ai.organizeBusy && !ai.polishBusy
    DisposableEffect(state.active?.id) {
        onDispose { ai.clearOrganize(); ai.clearPolish() }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        PageHeader(if (editingChecklist) stringResource(R.string.editor_edit_checklist) else if (state.active?.date != null) stringResource(R.string.editor_write_diary) else stringResource(R.string.editor_write_note), state::back) {
            Text(state.saveStatus, style = MaterialTheme.typography.bodySmall, color = Pine, modifier = Modifier.padding(end = 16.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth()
            .onSizeChanged { editorViewportHeight = it.height }
            .onGloballyPositioned { editorViewportTop = it.positionInWindow().y }
            .verticalScroll(editorScroll).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            state.active?.date?.let { Text(it.format(DateTimeFormatter.ofPattern(stringResource(R.string.date_full), Locale.getDefault())), color = Muted, style = MaterialTheme.typography.bodySmall) }
            BasicTextField(value = state.draftTitle, onValueChange = { state.draftTitle = it }, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().testTag("editor-title"), textStyle = MaterialTheme.typography.titleLarge.copy(color = Ink), cursorBrush = SolidColor(Pine),
                decorationBox = { inner -> Box { if (state.draftTitle.isEmpty()) Text(stringResource(if (editingChecklist) R.string.editor_checklist_title_hint else R.string.editor_title_hint), style = MaterialTheme.typography.titleLarge, color = Muted); inner() } })
            HorizontalDivider(color = Line)
            state.draftBlocks.forEachIndexed { blockIndex, block ->
                key(block.id) {
                    when (block) {
                        is DocumentBlock.Text -> {
                            if (block.isDivider()) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    HorizontalDivider(Modifier.weight(1f), color = Line)
                                    TextButton(onClick = { state.removeDraftBlock(block.id) }, enabled = !state.busy) { Text(stringResource(R.string.editor_delete_divider)) }
                                }
                            } else {
                            val focus = remember { FocusRequester() }
                            val bring = remember { BringIntoViewRequester() }
                            var textTopInWindow by remember { mutableStateOf(0f) }
                            val value = state.draftValues[block.id] ?: TextFieldValue(block.text)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                BasicTextField(value = value, onValueChange = { state.updateText(block.id, it) }, enabled = !state.imageBusy && !state.busy,
                                    modifier = Modifier.weight(1f).heightIn(min = if (state.draftBlocks.size == 1) 220.dp else 64.dp)
                                        .focusRequester(focus).bringIntoViewRequester(bring)
                                        .onGloballyPositioned { textTopInWindow = it.positionInWindow().y }
                                        .onFocusChanged { if (it.isFocused) state.focusedTextId = block.id }
                                        .testTag(if (block.id == state.draftBlocks.first().id) "editor-body" else "editor-text-${block.id}"),
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Ink),
                                    visualTransformation = remember(block.spans) { block.visualTransformation() },
                                    cursorBrush = SolidColor(Pine),
                                    onTextLayout = { layout ->
                                        if (state.focusedTextId == block.id && editorViewportHeight > 0 && textTopInWindow > 0f) {
                                            val offset = value.selection.max.coerceIn(0, value.text.length)
                                            val caretBottom = layout.getCursorRect(offset).bottom
                                            val contentTop = textTopInWindow - editorViewportTop + editorScroll.value
                                            val caretY = contentTop + caretBottom
                                            val visibleBottom = editorScroll.value + editorViewportHeight - caretBottomPadding
                                            if (caretY > visibleBottom) {
                                                scope.launch {
                                                    editorScroll.scrollTo(
                                                        (caretY - editorViewportHeight + caretBottomPadding)
                                                            .toInt().coerceAtLeast(0)
                                                    )
                                                }
                                            }
                                        }
                                    },
                                    decorationBox = { inner -> Box { if (value.text.isEmpty()) Text(stringResource(R.string.editor_body_hint), style = MaterialTheme.typography.bodyLarge, color = Muted); inner() } })
                            }
                            LaunchedEffect(state.focusRequestId, state.imageBusy) {
                                if (!state.imageBusy && state.focusRequestId == block.id) {
                                    focus.requestFocus(); state.focusRequestId = null
                                    bring.bringIntoView()
                                }
                            }
                            LaunchedEffect(value.selection, state.focusedTextId) {
                                if (state.focusedTextId == block.id) runCatching { bring.bringIntoView() }
                            }
                            }
                        }
                        is DocumentBlock.Picture -> RecordPicture(block, if (state.imageBusy || state.busy) null else { { state.removeDraftPicture(block.id) } }, state.unlockedImages[block.fileName])
                        is DocumentBlock.Checklist -> ChecklistEditor(
                            checklist = block,
                            enabled = !state.busy && !state.imageBusy,
                            onAddGroup = { state.addChecklistGroup(block.id, it) },
                            onDeleteGroup = { state.removeChecklistGroup(block.id, it) },
                            onRenameGroup = { groupId, title -> state.renameChecklistGroup(block.id, groupId, title) },
                            onSetGroupColor = { groupId, color -> state.setChecklistGroupColor(block.id, groupId, color) },
                            onAddItem = { state.addChecklistItem(block.id, it) },
                            onDeleteItem = { state.removeChecklistItem(block.id, it) },
                            onUpdateItemText = { itemId, text -> state.updateChecklistItemText(block.id, itemId, text) },
                            onToggleItem = { itemId, checked -> state.toggleChecklistItem(block.id, itemId, checked) }
                        )
                    }
                }
            }
            HorizontalDivider(color = Line)
            if (editingChecklist) {
                val checklist = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().firstOrNull()
                val progress = checklist?.progress() ?: (0 to 0)
                Text(stringResource(R.string.editor_progress, progress.first, progress.second), style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.testTag("editor-checklist-progress"))
            } else {
                Text(stringResource(R.string.editor_chars, CharacterCount.ofBlocks(state.draftBlocks)), style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.testTag("editor-character-count"))
            }
            state.imageStatus?.let { InfoNote(it) }
            state.saveError?.let { InfoNote(it); TextButton(onClick = state::retrySave, enabled = !state.saveBusy) { Text(stringResource(R.string.editor_retry_save)) } }
            if (state.saveConflict) TextButton(onClick = state::saveConflictAsNote, enabled = !state.saveBusy && !state.busy) { Text(stringResource(R.string.editor_save_as_note)) }
            if (ai.organizeBusy) {
                InfoNote(stringResource(R.string.editor_ai_organizing))
                TextButton(onClick = ai::cancelOrganize) { Text(stringResource(R.string.editor_cancel_ai)) }
            }
            if (ai.polishBusy) {
                InfoNote(stringResource(if (ai.noteTransformMode == "condense") R.string.editor_ai_condensing else R.string.editor_ai_polishing))
                TextButton(onClick = ai::cancelPolish) { Text(stringResource(R.string.editor_cancel_ai)) }
            }
            ai.organizeError?.let { InfoNote(it); TextButton(onClick = ai::clearOrganize) { Text(stringResource(R.string.dialog_ok)) } }
            ai.polishError?.let { InfoNote(it); TextButton(onClick = ai::clearPolish) { Text(stringResource(R.string.dialog_ok)) } }
            aiNotice?.let { InfoNote(it); TextButton(onClick = { aiNotice = null }) { Text(stringResource(R.string.dialog_ok)) } }
            if(state.active?.locked == true) InfoNote(stringResource(R.string.editor_locked_note))
        }
        HorizontalDivider(color = Line)
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (editingChecklist) TextButton(onClick = { checklistDraftOpen = true }, enabled = !state.busy && !state.imageBusy, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(stringResource(R.string.checklist_draft)) }
            if (canOrganize) TextButton(onClick = {
                val destination = ai.organizeDestination()
                val entry = state.active
                if (destination == null || entry == null) {
                    aiNotice = context.getString(R.string.editor_ai_need_config_short)
                } else {
                    ai.clearOrganize(); ai.clearPolish()
                    if (ai.beginOrganizeConsent() == null || ai.beginPolishConsent() == null) {
                        aiNotice = context.getString(R.string.editor_ai_need_config_short)
                    } else {
                        aiConfirmedDestination = destination
                        aiChoice = true
                    }
                }
            }, enabled = canOrganize, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(stringResource(R.string.editor_ai)) }
            TextButton(onClick = {
                if (state.active?.locked == true) state.prepareEncryptedPicturePicker()
                onPickPicture()
            }, enabled = !state.imageBusy && (state.active?.locked != true || state.unlocked),
                contentPadding = PaddingValues(horizontal = 6.dp)) { Text(stringResource(R.string.editor_add_image)) }
            if (state.imageBusy) TextButton(onClick = state::cancelImageImport, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(stringResource(R.string.editor_cancel_import)) }
            if (!editingChecklist) {
                TextButton(
                    onClick = { state.toggleTextSpan(true) },
                    enabled = !state.busy,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.background(if (state.typingBold) Mist else Color.Transparent, RoundedCornerShape(8.dp))
                ) { Text("B", style = MaterialTheme.typography.titleMedium, fontWeight = if (state.typingBold) FontWeight.Bold else FontWeight.Normal) }
                TextButton(
                    onClick = { state.toggleTextSpan(false) },
                    enabled = !state.busy,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.background(if (state.typingHighlight) Mist else Color.Transparent, RoundedCornerShape(8.dp))
                ) { Text(stringResource(R.string.editor_highlight)) }
                Box {
                TextButton(
                    onClick = { colorMenu = true },
                    enabled = !state.busy,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.background(if (state.typingColor != null) Mist else Color.Transparent, RoundedCornerShape(8.dp))
                ) {
                        Text("A", fontWeight = FontWeight.Bold,
                            color = state.typingColor?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: Ink)
                    }
                    DropdownMenu(expanded = colorMenu, onDismissRequest = { colorMenu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.editor_color), style = MaterialTheme.typography.labelSmall, color = Muted) }, onClick = { colorMenu = false })
                        EditorTextColors.forEach { hex ->
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(16.dp).background(Color(android.graphics.Color.parseColor(hex)), RoundedCornerShape(8.dp)))
                                        Spacer(Modifier.width(8.dp))
                                        Text(hex)
                                    }
                                },
                                onClick = { colorMenu = false; state.toggleTextColor(hex) }
                            )
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.editor_custom_color)) }, onClick = { colorMenu = false; customColorOpen = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.editor_default_color)) }, onClick = { colorMenu = false; state.toggleTextColor(null) })
                    }
                }
                TextButton(onClick = state::addDivider, enabled = !state.busy, contentPadding = PaddingValues(horizontal = 6.dp)) { Text(stringResource(R.string.editor_divider)) }
                val strikeDescription = stringResource(R.string.editor_strike)
                TextButton(
                    onClick = state::toggleTextStrikethrough,
                    enabled = !state.busy,
                    contentPadding = PaddingValues(horizontal = 6.dp),
                    modifier = Modifier.background(if (state.typingStrike) Mist else Color.Transparent, RoundedCornerShape(8.dp)).semantics { contentDescription = strikeDescription }
                ) {
                    Text("S", textDecoration = TextDecoration.LineThrough, fontWeight = FontWeight.Bold)
                }
            }
            }
        }
    }
    val destination = ai.organizeDestination()
    if (checklistDraftOpen) {
        val activeEntry = state.active
        val checklistBlock = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().firstOrNull()
        if (activeEntry != null && checklistBlock != null) {
            ChecklistDraftDialog(
                ai = ai,
                state = state,
                entryId = activeEntry.id,
                blockId = checklistBlock.id,
                onDismiss = { checklistDraftOpen = false },
                onAppended = { count ->
                    checklistDraftOpen = false
                    aiNotice = context.getString(R.string.checklist_draft_appended, count)
                }
            )
        }
    }
    if (customColorOpen) {
        val initialColor = state.typingColor?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: Ink
        ColorPickerDialog(
            title = stringResource(R.string.editor_color_picker_title),
            initial = initialColor,
            onDismiss = { customColorOpen = false },
            onApply = { color ->
                customColorOpen = false
                val hex = String.format(
                    Locale.US,
                    "#%02X%02X%02X",
                    (color.red * 255).toInt(),
                    (color.green * 255).toInt(),
                    (color.blue * 255).toInt()
                )
                state.toggleTextColor(hex)
            }
        )
    }
    if (aiChoice) AlertDialog(
        onDismissRequest = { aiChoice = false },
        title = { Text(stringResource(R.string.editor_ai_choice_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.editor_ai_choice_hint), color = Muted)
                OutlinedButton(onClick = {
                    aiMode = "condense"; aiChoice = false; aiConsent = true
                }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                        Text(stringResource(R.string.editor_ai_choice_condense))
                        Text(stringResource(R.string.editor_ai_choice_condense_desc), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                OutlinedButton(onClick = {
                    aiMode = "polish"; aiChoice = false; aiConsent = true
                }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                        Text(stringResource(R.string.editor_ai_choice_polish))
                        Text(stringResource(R.string.editor_ai_choice_polish_desc), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
                OutlinedButton(onClick = {
                    aiMode = "checklist"; aiChoice = false; aiConsent = true
                }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                        Text(stringResource(R.string.editor_ai_choice_checklist))
                        Text(stringResource(R.string.editor_ai_choice_checklist_desc), style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { aiChoice = false }) { Text(stringResource(R.string.common_cancel)) } }
    )
    if (aiConsent) AlertDialog(
        onDismissRequest = { aiConsent = false },
        title = { Text(stringResource(R.string.editor_ai_confirm_title)) },
        text = {
            Text(stringResource(
                when (aiMode) {
                    "condense" -> R.string.editor_ai_consent_condense_text
                    "polish" -> R.string.editor_ai_consent_polish_text
                    else -> R.string.editor_ai_confirm_text
                },
                destination ?: stringResource(R.string.editor_ai_confirm_unknown)
            ))
        },
        confirmButton = {
            TextButton(onClick = {
                aiConsent = false
                scope.launch {
                    val draft = state.prepareAiOrganize()
                    if (draft == null) {
                        aiNotice = context.getString(R.string.editor_ai_draft_failed)
                        return@launch
                    }
                    val consent = if (aiMode == "polish" || aiMode == "condense") ai.createPolishConsentSnapshot(draft) else ai.createConsentSnapshot(draft)
                    if (consent == null) {
                        aiNotice = context.getString(R.string.editor_ai_need_config_short)
                        return@launch
                    }
                    val actualDestination = runCatching { ai.organizeDestination() }.getOrNull()
                    if (actualDestination != aiConfirmedDestination) {
                        aiNotice = context.getString(R.string.editor_ai_config_changed)
                        ai.clearOrganize(); ai.clearPolish()
                        return@launch
                    }
                    aiConsentSnapshot = consent
                    when (aiMode) {
                        "polish" -> ai.polish(consent)
                        "condense" -> ai.condense(consent)
                        else -> ai.organize(consent)
                    }
                }
            }) { Text(stringResource(R.string.editor_ai_confirm_send)) }
        },
        dismissButton = { TextButton(onClick = { aiConsent = false }) { Text(stringResource(R.string.common_cancel)) } }
    )
    ai.polishPreview?.let { note ->
        val snapshot = aiConsentSnapshot
        NotePolishPreviewDialog(
            note = note,
            mode = ai.noteTransformMode,
            onCancel = { ai.clearPolish(); aiConsentSnapshot = null },
            onSave = { title, body ->
                scope.launch {
                    if (snapshot == null) {
                        aiNotice = context.getString(if (ai.noteTransformMode == "condense") R.string.ai_condense_stale else R.string.ai_polish_stale)
                        return@launch
                    }
                    val saved = state.applyPolishedNote(
                        entryId = snapshot.entryId,
                        expectedRevision = snapshot.revision,
                        expectedLocalVersion = snapshot.localVersion,
                        title = title,
                        body = body
                    )
                    if (saved) {
                        ai.clearPolish(); aiConsentSnapshot = null
                        aiNotice = context.getString(if (ai.noteTransformMode == "condense") R.string.ai_condense_saved else R.string.ai_polish_saved)
                    } else {
                        aiNotice = context.getString(if (ai.noteTransformMode == "condense") R.string.ai_condense_failed else R.string.ai_polish_failed)
                    }
                }
            },
            onRefine = { title, body ->
                aiRefineTarget = AiRefineTarget(
                    kind = "note", title = title, body = body,
                    condense = ai.noteTransformMode == "condense"
                )
            }
        )
    }
    ai.organizePreview?.let { preview ->
        val snapshot = aiConsentSnapshot
        AiOrganizePreviewDialog(
            preview = preview,
            sourceText = snapshot?.sourceText.orEmpty(),
            onCancel = { ai.clearOrganize(); aiConsentSnapshot = null },
            onSave = { title, checklist, supplement ->
                scope.launch {
                    if (snapshot == null) {
                        aiNotice = context.getString(R.string.editor_ai_stale)
                        return@launch
                    }
                    val saved = state.applyOrganizedChecklist(
                        entryId = snapshot.entryId,
                        expectedRevision = snapshot.revision,
                        expectedLocalVersion = snapshot.localVersion,
                        title = title,
                        checklist = checklist,
                        sourceText = snapshot.sourceText,
                        supplement = supplement
                    )
                    if (saved) {
                        ai.clearOrganize(); aiConsentSnapshot = null; aiNotice = context.getString(R.string.editor_ai_saved_checklist)
                    } else {
                        aiNotice = context.getString(R.string.editor_ai_save_failed)
                    }
                }
            },
            onRefine = { title, checklist, supplement ->
                aiRefineTarget = AiRefineTarget(
                    kind = "checklist", title = title,
                    checklist = checklist, supplement = supplement
                )
            }
        )
    }
    aiRefineTarget?.let { target ->
        AiRefineDialog(
            onDismiss = { aiRefineTarget = null },
            onSubmit = { instruction ->
                val snapshot = aiConsentSnapshot
                if (snapshot == null) {
                    aiNotice = context.getString(R.string.editor_ai_stale)
                    aiRefineTarget = null
                } else {
                    when (target.kind) {
                        "note" -> ai.refinePolish(
                            consent = snapshot,
                            previous = com.zpw.jianji.core.ai.PolishedNote(target.title, target.body.orEmpty()),
                            instruction = instruction,
                            condense = target.condense
                        )
                        "checklist" -> {
                            val previous = com.zpw.jianji.core.ai.OrganizedChecklist(
                                title = target.title,
                                sections = target.checklist?.groups.orEmpty().mapNotNull { group ->
                                    val items = group.items
                                        .filter { it.text.isNotBlank() }
                                        .map { com.zpw.jianji.core.ai.OrganizedItem(it.text) }
                                    if (items.isEmpty()) null
                                    else com.zpw.jianji.core.ai.OrganizedSection(group.title, items)
                                },
                                referenceNotes = emptyList(),
                                uncertainItems = emptyList()
                            )
                            ai.refineOrganize(snapshot, previous, instruction)
                        }
                    }
                    aiRefineTarget = null
                }
            }
        )
    }
}

@Composable
fun ReadScreen(state: RecordState, backup: BackupViewModel) {
    val entry = state.active ?: return
    val checklistController = state.checklistController
    var menu by remember { mutableStateOf(false) }
    var passwordAction by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var permanentDeleting by remember { mutableStateOf(false) }
    var converting by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var exportingPlain by remember { mutableStateOf(false) }
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val context = LocalContext.current
    val clipLabel = stringResource(R.string.copy_clip_label)
    val exportPlain = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { backup.export(it, "plaintext") }
    Column(Modifier.fillMaxSize()) {
        PageHeader(if (entry.date != null) stringResource(R.string.reader_diary) else stringResource(R.string.reader_quick), state::back) {
            if (!entry.locked || state.unlocked) TextButton(onClick = state::edit) { Text(stringResource(R.string.reader_edit)) }
            Box {
                TextButton(onClick = { menu = true }, enabled = !state.busy && !state.securityBusy) { Text(stringResource(R.string.reader_more)) }
                QuietMenu(menu, { menu = false }) {
                    if (!entry.locked) {
                        if (entry.date == null && entry.document().none { it is DocumentBlock.Checklist }) QuietMenuItem(text = { Text(stringResource(R.string.menu_convert_diary)) }, onClick = { menu = false; state.refreshToday(); converting = true })
                        QuietMenuItem(text = { Text(stringResource(R.string.menu_copy_all)) }, onClick = { clipboard.setPrimaryClip(ClipData.newPlainText(clipLabel, ReadableExport.copyText(entry))); menu = false; notice = if (entry.document().pictureCount() > 0) context.getString(R.string.copy_copied_text_no_images) else context.getString(R.string.copy_copied_text) })
                        QuietMenuItem(text = { Text(stringResource(R.string.menu_encrypt)) }, onClick = { menu = false; passwordAction = if(state.passwordConfigured) "encrypt" else "setup" })
                    }
                    if (entry.locked && state.unlocked) {
                        QuietMenuItem(text = { Text(stringResource(R.string.menu_export_plain)) }, onClick = { menu = false; exportingPlain = true })
                        QuietMenuItem(text = { Text(stringResource(R.string.menu_use_unified_password)) }, onClick = { menu = false; passwordAction = "rekey" })
                        QuietMenuItem(text = { Text(stringResource(R.string.menu_lock_now)) }, onClick = { menu = false; state.lockSensitive() })
                        QuietMenuItem(text = { Text(stringResource(R.string.menu_remove_encryption)) }, onClick = { menu = false; passwordAction = "remove" })
                    }
                    if (!entry.locked) HorizontalDivider(color = Line, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    QuietMenuItem(destructive = true, text = { Text(stringResource(R.string.menu_trash)) }, onClick = { menu = false; deleting = true })
                    QuietMenuItem(destructive = true, text = { Text(stringResource(R.string.menu_delete_permanent)) }, onClick = { menu = false; permanentDeleting = true })
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if(state.securityBusy) InfoNote(stringResource(R.string.security_processing))
            entry.date?.let { Text(it.format(DateTimeFormatter.ofPattern(stringResource(R.string.date_full), Locale.getDefault())), color = Muted, style = MaterialTheme.typography.bodySmall) }
            if (entry.locked && (!state.unlocked || state.sensitiveHidden)) {
                Spacer(Modifier.height(48.dp))
                LockMark(Modifier.align(Alignment.CenterHorizontally))
                Text(stringResource(if (entry.date != null) R.string.reader_locked_diary else R.string.reader_locked_note), style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text(stringResource(R.string.reader_lock_hint), color = Muted)
                OutlinedButton(onClick = { passwordAction = "unlock" }, enabled = !state.securityBusy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.reader_unlock)) }
                backup.status?.let { InfoNote(it) }
            } else {
                if (entry.title.isNotBlank()) Text(entry.title, style = MaterialTheme.typography.headlineMedium)
                entry.document().forEach { block ->
                    when (block) {
                        is DocumentBlock.Text -> if (block.isDivider()) {
                            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Line)
                        } else if (block.text.isNotEmpty()) {
                            Text(block.annotated(), style = MaterialTheme.typography.bodyLarge)
                        }
                        is DocumentBlock.Picture -> RecordPicture(block, encryptedBytes = state.unlockedImages[block.fileName])
                        is DocumentBlock.Checklist -> ChecklistReadView(
                            checklist = block,
                            overrides = checklistController.overrides,
                            enabled = !state.busy && !state.securityBusy && !state.sensitiveHidden,
                            onToggle = checklistController::toggle
                        )
                    }
                }
                val hasChecklist = entry.document().any { it is DocumentBlock.Checklist }
                if (hasChecklist) {
                    ChecklistQueueStatus(checklistController.status, checklistController.error)
                } else {
                    Text(stringResource(R.string.reader_saved), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                if (entry.body.isBlank() && entry.document().pictureCount() == 0) Text(stringResource(R.string.reader_empty), color = Muted)
                val readChecklist = entry.document().filterIsInstance<DocumentBlock.Checklist>().firstOrNull()
                if (readChecklist != null) {
                    val progress = readChecklist.progress()
                    Text(stringResource(R.string.checklist_progress, progress.first, progress.second), style = MaterialTheme.typography.bodySmall, color = Muted)
                } else {
                    Text(stringResource(R.string.editor_chars, CharacterCount.ofBlocks(entry.document())), style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                HorizontalDivider(color = Line)
                if (!entry.locked) backup.status?.let { InfoNote(it) }
            }
        }
    }
    state.securityStatus?.let { status -> AlertDialog(onDismissRequest = { state.securityStatus = null }, title = { Text(stringResource(R.string.security_dialog_title)) }, text = { Text(status) }, confirmButton = { TextButton(onClick = { state.securityStatus = null }) { Text(stringResource(R.string.dialog_ok)) } }) }
    passwordAction?.let { action -> PasswordDialog(action, { passwordAction = null }, hint = state.passwordHint) { password, second, hint ->
        if (action == "rekey") state.rekeyActive(password) else state.securityAction(action, password, second, hint)
    } }
    if (exportingPlain) AlertDialog(onDismissRequest = { exportingPlain = false; backup.cancelPlainExport() }, title = { Text(stringResource(R.string.export_plain_title)) },
        text = { Text(stringResource(R.string.export_plain_text)) },
        confirmButton = { TextButton(onClick = { exportingPlain = false; backup.authorizePlainExport(entry); exportPlain.launch(context.getString(R.string.export_plain_filename, entry.date ?: entry.id)) }) { Text(stringResource(R.string.export_plain_confirm)) } },
        dismissButton = { TextButton(onClick = { exportingPlain = false; backup.cancelPlainExport() }) { Text(stringResource(R.string.common_cancel)) } })
    state.lastError?.let { error -> AlertDialog(onDismissRequest = { state.lastError = null }, title = { Text(stringResource(R.string.dialog_operation_failed)) }, text = { Text(error) }, confirmButton = { TextButton(onClick = { state.lastError = null }) { Text(stringResource(R.string.dialog_ok)) } }) }
    if (converting) ConvertToDiaryDialog(state) { converting = false }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text(stringResource(R.string.trash_confirm_title)) },
        text = { Text(stringResource(R.string.trash_confirm_text)) },
        confirmButton = { TextButton(onClick = { deleting = false; state.trashActive() }) { Text(stringResource(R.string.trash_confirm_action)) } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.common_cancel)) } })
    if (permanentDeleting) AlertDialog(
        onDismissRequest = { permanentDeleting = false },
        title = { Text(stringResource(R.string.permanent_delete_confirm_title)) },
        text = { Text(stringResource(R.string.permanent_delete_confirm_text)) },
        confirmButton = {
            TextButton(onClick = { permanentDeleting = false; state.permanentlyDeleteActive() }) {
                Text(stringResource(R.string.permanent_delete_confirm_action), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { permanentDeleting = false }) { Text(stringResource(R.string.common_cancel)) } }
    )
    notice?.let { message -> AlertDialog(onDismissRequest = { notice = null }, title = { Text(stringResource(R.string.notice_title)) }, text = { Text(message) }, confirmButton = { TextButton(onClick = { notice = null }) { Text(stringResource(R.string.dialog_ok)) } }) }
}
