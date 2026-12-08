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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.focus.onFocusChanged
import com.zpw.jianji.feature.settings.BackupViewModel
import com.zpw.jianji.feature.ai.AiViewModel
import com.zpw.jianji.feature.ai.AiOrganizePreviewDialog
import com.zpw.jianji.feature.checklist.ChecklistReadView
import com.zpw.jianji.feature.checklist.ChecklistEditor
import com.zpw.jianji.feature.checklist.ChecklistQueueStatus
import com.zpw.jianji.core.export.ReadableExport
import com.zpw.jianji.core.text.CharacterCount
import android.content.Intent
import kotlinx.coroutines.launch

private val EditorTextColors = listOf("#C0392B", "#D68910", "#2E7D5B", "#2F6F9F", "#7B5EA7", "#5D4037")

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
        Text("内容已隐藏", style = MaterialTheme.typography.titleLarge)
        Text("锁定完成后可重新解锁查看。", color = Muted)
    }
}

@Composable
fun EditorScreen(state: RecordState, ai: AiViewModel, onPickPicture: () -> Unit) {
    val editingChecklist = state.draftBlocks.any { it is DocumentBlock.Checklist }
    val scope = rememberCoroutineScope()
    var aiConsent by remember { mutableStateOf(false) }
    var aiConfirmedDestination by remember { mutableStateOf<String?>(null) }
    var aiConsentSnapshot by remember { mutableStateOf<com.zpw.jianji.core.ai.AiOrganizeConsent?>(null) }
    var aiNotice by remember { mutableStateOf<String?>(null) }
    var colorMenu by remember { mutableStateOf(false) }
    val canOrganize = state.active?.date == null && state.active?.locked != true &&
        state.draftBlocks.none { it is DocumentBlock.Checklist } && !state.busy && !state.imageBusy &&
        !ai.organizeBusy
    DisposableEffect(state.active?.id) {
        onDispose { ai.clearOrganize() }
    }
    Column(Modifier.fillMaxSize().imePadding()) {
        PageHeader(if (editingChecklist) "编辑待办清单" else if (state.active?.date != null) "写日记" else "写随手记", state::back) {
            Text(state.saveStatus, style = MaterialTheme.typography.bodySmall, color = Pine, modifier = Modifier.padding(end = 16.dp))
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            state.active?.date?.let { Text(it.format(DateTimeFormatter.ofPattern("yyyy年M月d日 · EEEE", Locale.CHINA)), color = Muted, style = MaterialTheme.typography.bodySmall) }
            BasicTextField(value = state.draftTitle, onValueChange = { state.draftTitle = it }, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().testTag("editor-title"), textStyle = MaterialTheme.typography.titleLarge.copy(color = Ink), cursorBrush = SolidColor(Pine),
                decorationBox = { inner -> Box { if (state.draftTitle.isEmpty()) Text(if (editingChecklist) "清单标题（可选）" else "标题（可选）", style = MaterialTheme.typography.titleLarge, color = Muted); inner() } })
            HorizontalDivider(color = Line)
            state.draftBlocks.forEachIndexed { blockIndex, block ->
                key(block.id) {
                    when (block) {
                        is DocumentBlock.Text -> {
                            val focus = remember { FocusRequester() }
                            val bring = remember { BringIntoViewRequester() }
                            val value = state.draftValues[block.id] ?: TextFieldValue(block.text)
                            var orderedNumber = orderedNumberAt(state.draftBlocks, blockIndex)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                if (orderedNumber != null) {
                                    Text("$orderedNumber.", modifier = Modifier.padding(top = 2.dp, end = 8.dp), color = Pine, style = MaterialTheme.typography.bodyLarge)
                                }
                                BasicTextField(value = value, onValueChange = { state.updateText(block.id, it) }, enabled = !state.imageBusy && !state.busy,
                                    modifier = Modifier.weight(1f).heightIn(min = if (state.draftBlocks.size == 1) 220.dp else 64.dp)
                                        .focusRequester(focus).bringIntoViewRequester(bring)
                                        .onFocusChanged { if (it.isFocused) state.focusedTextId = block.id }
                                        .testTag(if (block.id == state.draftBlocks.first().id) "editor-body" else "editor-text-${block.id}"),
                                    textStyle = when (block.style) {
                                        TextBlockStyle.HEADING -> MaterialTheme.typography.headlineSmall.copy(color = Ink)
                                        TextBlockStyle.QUOTE -> MaterialTheme.typography.bodyLarge.copy(color = Muted)
                                        TextBlockStyle.ORDERED -> MaterialTheme.typography.bodyLarge.copy(color = Ink)
                                        TextBlockStyle.NORMAL -> MaterialTheme.typography.bodyLarge.copy(color = Ink)
                                    },
                                    visualTransformation = remember(block.spans, block.style) { block.visualTransformation() },
                                    cursorBrush = SolidColor(Pine),
                                    onTextLayout = {
                                        if (state.focusedTextId == block.id) scope.launch { runCatching { bring.bringIntoView() } }
                                    },
                                    decorationBox = { inner -> Box { if (value.text.isEmpty()) Text("在这里继续写……", style = MaterialTheme.typography.bodyLarge, color = Muted); inner() } })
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
                        is DocumentBlock.Picture -> RecordPicture(block, if (state.imageBusy || state.busy) null else { { state.removeDraftPicture(block.id) } }, state.unlockedImages[block.fileName])
                        is DocumentBlock.Checklist -> ChecklistEditor(
                            checklist = block,
                            enabled = !state.busy && !state.imageBusy,
                            onAddGroup = { state.addChecklistGroup(block.id) },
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
                Text("已完成 ${progress.first}/${progress.second} 项", style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.testTag("editor-checklist-progress"))
            } else {
                Text("${CharacterCount.ofBlocks(state.draftBlocks)} 字", style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.testTag("editor-character-count"))
            }
            state.imageStatus?.let { InfoNote(it) }
            state.saveError?.let { InfoNote(it); TextButton(onClick = state::retrySave, enabled = !state.saveBusy) { Text("重试保存") } }
            if (state.saveConflict) TextButton(onClick = state::saveConflictAsNote, enabled = !state.saveBusy && !state.busy) { Text("另存为随手记") }
            if (ai.organizeBusy) {
                InfoNote("AI 正在整理当前随手记文字…")
                TextButton(onClick = ai::cancelOrganize) { Text("取消 AI 整理") }
            }
            ai.organizeError?.let { InfoNote(it); TextButton(onClick = ai::clearOrganize) { Text("知道了") } }
            aiNotice?.let { InfoNote(it); TextButton(onClick = { aiNotice = null }) { Text("知道了") } }
            if(state.active?.locked == true) InfoNote("当前内容以密文保存。插入图片会经过系统选择器，返回后需再次输入密码完成加密插入；离开应用后自动锁定。")
        }
        HorizontalDivider(color = Line)
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canOrganize) TextButton(onClick = {
                val destination = ai.organizeDestination()
                val entry = state.active
                if (destination == null || entry == null) {
                    aiNotice = "请先在 AI 助手中保存连接配置。"
                } else {
                    ai.clearOrganize()
                    if (ai.beginOrganizeConsent() == null) {
                        aiNotice = "请先在 AI 助手中保存连接配置。"
                    } else {
                        aiConfirmedDestination = destination
                        aiConsent = true
                    }
                }
            }, enabled = canOrganize, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("AI 整理") }
            TextButton(onClick = {
                if (state.active?.locked == true) state.prepareEncryptedPicturePicker()
                onPickPicture()
            }, enabled = !state.imageBusy && (state.active?.locked != true || state.unlocked),
                contentPadding = PaddingValues(horizontal = 6.dp)) { Text("＋ 图片") }
            if (state.imageBusy) TextButton(onClick = state::cancelImageImport, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("取消导入") }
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
                ) { Text("高亮") }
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
                        DropdownMenuItem(text = { Text("字体颜色", style = MaterialTheme.typography.labelSmall, color = Muted) }, onClick = { colorMenu = false })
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
                        DropdownMenuItem(text = { Text("默认颜色") }, onClick = { colorMenu = false; state.toggleTextColor(null) })
                    }
                }
                TextButton(onClick = { state.applyParagraphStyle(TextBlockStyle.ORDERED) }, enabled = !state.busy, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("1. 编号") }
                TextButton(onClick = { state.applyParagraphStyle(TextBlockStyle.QUOTE) }, enabled = !state.busy, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("引用") }
                TextButton(onClick = { state.applyParagraphStyle(TextBlockStyle.HEADING) }, enabled = !state.busy, contentPadding = PaddingValues(horizontal = 6.dp)) { Text("节标题") }
            }
            }
        }
    }
    val destination = ai.organizeDestination()
    if (aiConsent) AlertDialog(
        onDismissRequest = { aiConsent = false },
        title = { Text("AI 整理确认") },
        text = {
            Text("只发送当前随手记的正文文字（不发送标题、图片、其他记录或聊天历史）。接收服务：${destination ?: "未配置"}\n\n确认后会先保存当前草稿并显示预览，只有你点击“保存为待办清单”才会修改记录。")
        },
        confirmButton = {
            TextButton(onClick = {
                aiConsent = false
                scope.launch {
                    val draft = state.prepareAiOrganize()
                    if (draft == null) {
                        aiNotice = "当前草稿未能保存，未发送 AI 请求。"
                        return@launch
                    }
                    val consent = ai.createConsentSnapshot(draft)
                    if (consent == null) {
                        aiNotice = "请先在 AI 助手中保存连接配置。"
                        return@launch
                    }
                    val actualDestination = runCatching { ai.organizeDestination() }.getOrNull()
                    if (actualDestination != aiConfirmedDestination) {
                        aiNotice = "AI 连接配置已变化，请重新确认后再发送。"
                        ai.clearOrganize()
                        return@launch
                    }
                    aiConsentSnapshot = consent
                    ai.organize(consent)
                }
            }) { Text("确认发送") }
        },
        dismissButton = { TextButton(onClick = { aiConsent = false }) { Text("取消") } }
    )
    ai.organizePreview?.let { preview ->
        val snapshot = aiConsentSnapshot
        AiOrganizePreviewDialog(
            preview = preview,
            sourceText = snapshot?.sourceText.orEmpty(),
            onCancel = { ai.clearOrganize(); aiConsentSnapshot = null },
            onSave = { title, checklist, supplement ->
                scope.launch {
                    if (snapshot == null) {
                        aiNotice = "AI 整理结果已失效，未保存。"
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
                        ai.clearOrganize(); aiConsentSnapshot = null; aiNotice = "已保存为待办清单。"
                    } else {
                        aiNotice = "保存失败或原记录已变化，AI 整理结果未覆盖原记录。"
                    }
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
    var converting by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var exportingPlain by remember { mutableStateOf(false) }
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    val context = LocalContext.current
    val exportPlain = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { backup.export(it, "plaintext") }
    Column(Modifier.fillMaxSize()) {
        PageHeader(if (entry.date != null) "日记" else "随手记", state::back) {
            if (!entry.locked || state.unlocked) TextButton(onClick = state::edit) { Text("编辑") }
            Box {
                TextButton(onClick = { menu = true }, enabled = !state.busy && !state.securityBusy) { Text("更多") }
                QuietMenu(menu, { menu = false }) {
                    if (!entry.locked) {
                        if (entry.date == null && entry.document().none { it is DocumentBlock.Checklist }) QuietMenuItem(text = { Text("转成日记") }, onClick = { menu = false; state.refreshToday(); converting = true })
                        QuietMenuItem(text = { Text("复制全文") }, onClick = { clipboard.setPrimaryClip(ClipData.newPlainText("简记试用文字", ReadableExport.copyText(entry))); menu = false; notice = if (entry.document().pictureCount() > 0) "已复制文字，图片不包含在剪贴板中。" else "已复制文字" })
                        QuietMenuItem(text = { Text("加密记录") }, onClick = { menu = false; passwordAction = if(state.passwordConfigured) "encrypt" else "setup" })
                    }
                    if (entry.locked && state.unlocked) {
                        QuietMenuItem(text = { Text("导出明文 TXT（本次授权）") }, onClick = { menu = false; exportingPlain = true })
                        QuietMenuItem(text = { Text("改用当前统一密码") }, onClick = { menu = false; passwordAction = "rekey" })
                        QuietMenuItem(text = { Text("立即锁定") }, onClick = { menu = false; state.lockSensitive() })
                        QuietMenuItem(text = { Text("解除加密") }, onClick = { menu = false; passwordAction = "remove" })
                    }
                    if (!entry.locked) HorizontalDivider(color = Line, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                    QuietMenuItem(destructive = true, text = { Text("放入回收站") }, onClick = { menu = false; deleting = true })
                }
            }
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if(state.securityBusy) InfoNote("正在处理加密操作，请稍候…")
            entry.date?.let { Text(it.format(DateTimeFormatter.ofPattern("yyyy年M月d日 · EEEE", Locale.CHINA)), color = Muted, style = MaterialTheme.typography.bodySmall) }
            if (entry.locked && (!state.unlocked || state.sensitiveHidden)) {
                Spacer(Modifier.height(48.dp))
                LockMark(Modifier.align(Alignment.CenterHorizontally))
                Text(if (entry.date != null) "这篇日记已加密" else "这条随手记已加密", style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.CenterHorizontally))
                Text("标题、正文和图片均已锁定。", color = Muted)
                OutlinedButton(onClick = { passwordAction = "unlock" }, enabled = !state.securityBusy, modifier = Modifier.fillMaxWidth()) { Text("输入密码解锁") }
                backup.status?.let { InfoNote(it) }
            } else {
                if (entry.title.isNotBlank()) Text(entry.title, style = MaterialTheme.typography.headlineMedium)
                val displayBlocks = entry.document().normalizedOrderedParagraphs()
                displayBlocks.forEachIndexed { blockIndex, block ->
                    when (block) {
                        is DocumentBlock.Text -> if (block.text.isNotEmpty()) {
                            val style = when (block.style) {
                                TextBlockStyle.HEADING -> MaterialTheme.typography.headlineSmall
                                TextBlockStyle.QUOTE -> MaterialTheme.typography.bodyLarge.copy(color = Muted)
                                else -> MaterialTheme.typography.bodyLarge
                            }
                            val orderedNumber = orderedNumberAt(displayBlocks, blockIndex)
                            if (orderedNumber != null) Text(block.displayTextForRead(orderedNumber), style = style)
                            else Text(block.annotated(), style = style)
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
                    Text("已保存到本机", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                if (entry.body.isBlank() && entry.document().pictureCount() == 0) Text("暂无正文", color = Muted)
                val readChecklist = entry.document().filterIsInstance<DocumentBlock.Checklist>().firstOrNull()
                if (readChecklist != null) {
                    val progress = readChecklist.progress()
                    Text("已完成 ${progress.first}/${progress.second} 项", style = MaterialTheme.typography.bodySmall, color = Muted)
                } else {
                    Text("${CharacterCount.ofBlocks(entry.document())} 字", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                HorizontalDivider(color = Line)
                if (!entry.locked) backup.status?.let { InfoNote(it) }
            }
        }
    }
    state.securityStatus?.let { status -> AlertDialog(onDismissRequest = { state.securityStatus = null }, title = { Text("隐私与安全") }, text = { Text(status) }, confirmButton = { TextButton(onClick = { state.securityStatus = null }) { Text("知道了") } }) }
    passwordAction?.let { action -> PasswordDialog(action, { passwordAction = null }, hint = state.passwordHint) { password, second, hint ->
        if (action == "rekey") state.rekeyActive(password) else state.securityAction(action, password, second, hint)
    } }
    if (exportingPlain) AlertDialog(onDismissRequest = { exportingPlain = false; backup.cancelPlainExport() }, title = { Text("导出明文 TXT？") },
        text = { Text("本次会把这条记录的标题和正文写成明文 TXT，保存到你选择的位置。文件离开应用保护范围，无法收回；图片不包含在 TXT 中。授权仅本次有效，锁定后需重新解锁才能再次导出。") },
        confirmButton = { TextButton(onClick = { exportingPlain = false; backup.authorizePlainExport(entry); exportPlain.launch("简记_明文_${entry.date ?: entry.id}.txt") }) { Text("确认本次导出") } },
        dismissButton = { TextButton(onClick = { exportingPlain = false; backup.cancelPlainExport() }) { Text("取消") } })
    state.lastError?.let { error -> AlertDialog(onDismissRequest = { state.lastError = null }, title = { Text("操作未完成") }, text = { Text(error) }, confirmButton = { TextButton(onClick = { state.lastError = null }) { Text("知道了") } }) }
    if (converting) ConvertToDiaryDialog(state) { converting = false }
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("放入回收站？") },
        text = { Text("记录会保留在回收站，图片和密文不会立即删除；可在回收站恢复或再次确认永久删除。") },
        confirmButton = { TextButton(onClick = { deleting = false; state.trashActive() }) { Text("确认放入回收站") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } })
    notice?.let { message -> AlertDialog(onDismissRequest = { notice = null }, title = { Text("提示") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { notice = null }) { Text("知道了") } }) }
}
