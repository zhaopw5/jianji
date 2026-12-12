package com.zpw.jianji.feature.editor

import android.content.Context
import android.util.Log
import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.repository.*
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.settings.UserPreferences
import com.zpw.jianji.core.settings.localizedString
import com.zpw.jianji.R
import com.zpw.jianji.prototype.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.catch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import com.zpw.jianji.core.security.*
import com.zpw.jianji.core.ai.AiOrganizeDraft
import com.zpw.jianji.core.checklist.ChecklistLimits
import com.zpw.jianji.core.checklist.appendOrganized
import com.zpw.jianji.feature.checklist.ChecklistController
import com.zpw.jianji.feature.checklist.FlushResult

/** Where a picture should be inserted after the system picker returned and the session was locked. */
data class LockedImageImport(val recordId: String, val textId: String, val offset: Int, val uri: Uri)
/** A checklist save has a ciphertext projection for entries and an in-memory view only while unlocked. */
data class ChecklistSaveResult(val stored: PreviewEntry, val view: PreviewEntry?)

class RecordState(context: Context, val repository: RecordRepository, private val clock: Clock = Clock.systemDefaultZone(), private val closeDatabaseOnClear: Boolean = false) : ViewModel() {
    private val app = context.applicationContext
    fun localized(id: Int, vararg args: Any): String = app.localizedString(id, *args)
    private val preferences = UserPreferences(app)
    private val secure by lazy { SecureRecords(app, repository) }
    /** Checklist queue is owned by the ViewModel, not by ReadScreen composition. */
    val checklistController by lazy { ChecklistController(this, viewModelScope) }
    private var sessionPassword: CharArray? = null
    var unlocked by mutableStateOf(false); private set
    /** UI-only lock overlay: hide plaintext immediately while an already-running save keeps its session. */
    var sensitiveHidden by mutableStateOf(false); private set
    val unlockedImages = mutableStateMapOf<String, ByteArray>()
    var securityStatus by mutableStateOf<String?>(null)
    var securityBusy by mutableStateOf(false); private set
    var passwordConfigured by mutableStateOf(false); private set
    var passwordHint by mutableStateOf<String?>(null); private set
    var cleanupPending by mutableStateOf(false); private set
    var cleanupBusy by mutableStateOf(false); private set
    var permanentDeleteBusy by mutableStateOf(false); private set
    var cleanupStatus by mutableStateOf<String?>(null); private set
    var lastInteraction by mutableLongStateOf(System.currentTimeMillis())
    private var securityGeneration = 0
    private val ownSavedRevisions = mutableMapOf<String, Long>()
    private val writes = Mutex()
    private var debounce: Job? = null
    private var localVersion = 0L
    private var committedVersion = 0L
    private var returnToRead = false
    private var imageJob: Job? = null
    private var importToken = 0
    private var editorToken = 0
    private var observer: Job? = null
    private var checklistQueueDraining = false
    private var deferredLock: (() -> Unit)? = null
    private var pendingOpenEntry: PreviewEntry? = null
    var legacyCount by mutableStateOf(0); private set
    var ready by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var saveBusy by mutableStateOf(false); private set
    var saveError by mutableStateOf<String?>(null); private set
    var saveConflict by mutableStateOf(false); private set
    var lastError by mutableStateOf<String?>(null)
    var today by mutableStateOf(LocalDate.now(clock)); private set
    var section by mutableStateOf(Section.QUICKNOTE)
    var month by mutableStateOf(YearMonth.from(today))
    var page by mutableStateOf(Page.HOME)
    val entries = mutableStateListOf<PreviewEntry>()
    var active by mutableStateOf<PreviewEntry?>(null); private set
    private var titleState by mutableStateOf("")
    var draftTitle: String
        get() = titleState
        set(value) { if (!busy && titleState != value) { titleState = value; changed() } }
    var draftBlocks by mutableStateOf<List<DocumentBlock>>(listOf(DocumentBlock.Text())); private set
    var draftBody: String
        get() = draftBlocks.plainText()
        set(value) {
            if (busy) return
            if (draftBlocks.any { it is DocumentBlock.Checklist }) {
                saveError = localized(R.string.rec_save_checklist_conflict)
                return
            }
            draftBlocks = listOf(DocumentBlock.Text(value)); draftValues.clear(); changed()
        }
    val draftValues = mutableStateMapOf<String, TextFieldValue>()
    var focusedTextId by mutableStateOf<String?>(null)
    var typingBold by mutableStateOf(false); private set
    var typingHighlight by mutableStateOf(false); private set
    var typingColor by mutableStateOf<String?>(null); private set
    var typingColorCleared by mutableStateOf(false); private set
    var typingStrike by mutableStateOf(false); private set
    var focusRequestId by mutableStateOf<String?>(null)
    var imageBusy by mutableStateOf(false); private set
    var imageStatus by mutableStateOf<String?>(null)
    /** A picture picked for a locked record. It survives the automatic lock only as a URI, never as plaintext. */
    var pendingLockedImport by mutableStateOf<LockedImageImport?>(null); private set
    private var savedVersionState by mutableStateOf(0L)
    private var localVersionState by mutableStateOf(0L)
    val saveStatus: String get() = when {
        saveError != null -> localized(R.string.rec_save_failed)
        imageBusy -> localized(R.string.rec_image_importing)
        saveBusy || localVersionState != savedVersionState -> localized(R.string.rec_saving)
        (active?.revision ?: 0) > 0 -> localized(R.string.rec_saved)
        else -> localized(R.string.rec_empty_draft)
    }

    init { load() }
    fun load() {
        if (busy || ready) return
        busy = true; lastError = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { SensitiveOperations.mutex.withLock { secure.finishPendingCleanup() } }
                passwordConfigured = withContext(Dispatchers.IO) { secure.hasPassword() }
                passwordHint = withContext(Dispatchers.IO) { secure.passwordHint() }
                val loaded = withContext(Dispatchers.IO) { repository.list() }
                val pref = withContext(Dispatchers.IO) { preferences.read() }
                entries.clear(); entries.addAll(loaded)
                section = runCatching { Section.valueOf(pref.section.orEmpty()) }.getOrDefault(Section.QUICKNOTE)
                month = runCatching { YearMonth.parse(pref.month) }.getOrDefault(YearMonth.from(today))
                loaded.firstOrNull { it.id == pref.editorId && !it.locked }?.let { entry ->
                    beginDraft(entry, false)
                    val block = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == pref.blockId }
                    if (block != null) {
                        draftValues[block.id] = TextFieldValue(block.text, TextRange(pref.cursor.coerceIn(0, block.text.length)))
                        focusedTextId = block.id; focusRequestId = block.id
                    }
                    imageStatus = localized(R.string.rec_image_position_restored)
                }
                withContext(Dispatchers.IO) { LocalImages(app).recover(repository.referencedAttachments()) }
                legacyCount = withContext(Dispatchers.IO) { (LocalImages(app).legacyNames().toSet() - repository.referencedAttachments()).size }
                ready = true
                refreshCleanupStatus()
                observer?.cancel()
                observer = viewModelScope.launch {
                    repository.observe().catch { lastError = localized(R.string.rec_list_refresh_failed) }.collect { rows ->
                        entries.clear(); entries.addAll(rows)
                        if (page == Page.READ && !busy && !unlocked) active?.let { record ->
                            rows.firstOrNull { it.id == record.id }?.let { active = it }
                        }
                    }
                }
            } catch (e: Exception) {
                // Log only failure metadata/stack. Never log user content, passwords, keys or hints.
                Log.e("RecordState", "本地记录数据库打开或读取失败：${e.javaClass.name}", e)
                lastError = localized(R.string.rec_local_read_failed)
            }
            finally { busy = false }
        }
    }
    private fun changed() {
        if (page != Page.EDIT || !ready || (active?.locked == true && !unlocked)) return
        lastInteraction = System.currentTimeMillis()
        localVersion++; localVersionState = localVersion; saveError = null
        debounce?.cancel()
        debounce = viewModelScope.launch { delay(300); launchSave() }
    }
    private fun launchSave() { viewModelScope.launch { persistNow() } }
    fun retrySave() { saveError = null; launchSave() }
    suspend fun persistNow(): Boolean = writes.withLock {
        val entry = active ?: return@withLock true
        if (page != Page.EDIT) return@withLock true
        if (committedVersion == localVersion && saveError == null) return@withLock true
        val version = localVersion
        val token = editorToken
        val snapshot = entry.copy(title = draftTitle, body = draftBody, blocks = draftBlocks.toList())
        val passwordCopy = if(entry.locked) sessionPassword?.copyOf() else null
        val imageCopies = if(entry.locked) unlockedImages.mapValues { it.value.copyOf() } else emptyMap()
        saveBusy = true
        try {
            val saved = withContext(Dispatchers.IO) {
                if (entry.locked) secure.saveUnlocked(entry, snapshot.title, snapshot.blocks, imageCopies, requireNotNull(passwordCopy))
                else repository.save(snapshot, entry.revision)
            }
            ownSavedRevisions[entry.id] = saved.revision
            if (token != editorToken) return@withLock false
            active = if (entry.locked && unlocked) saved.copy(title = snapshot.title, body = snapshot.body, blocks = snapshot.blocks) else saved
            if (saved.revision > 0) {
                val i = entries.indexOfFirst { it.id == saved.id }
                if (i < 0) entries.add(saved) else entries[i] = saved
            }
            committedVersion = version; savedVersionState = version; saveError = null; saveConflict = false
            persistPreferences(saved.takeIf { it.revision > 0 }?.id)
            com.zpw.jianji.widget.ChecklistWidgetProvider.refresh(app)
            true
        } catch (_: RecordConflictException) {
            saveConflict = true
            saveError = localized(R.string.rec_save_changed); false
        } catch (_: Exception) {
            saveError = localized(R.string.rec_save_storage_failed); false
        } finally { passwordCopy?.fill('\u0000'); imageCopies.values.forEach { it.fill(0) }; saveBusy = false }
    }

    /**
     * Narrow checklist save bridge. UI/queue logic stays in feature/checklist; this method only
     * chooses plain Repository vs encrypted SecureRecords.saveUnlocked for the current record.
     */
    suspend fun saveChecklist(entry: PreviewEntry): ChecklistSaveResult = writes.withLock {
        if (!entry.locked) {
            val saved = repository.save(entry, entry.revision)
            return@withLock ChecklistSaveResult(saved, null)
        }
        check(unlocked || checklistQueueDraining) { "加密记录当前未解锁" }
        val password = requireNotNull(sessionPassword?.copyOf()) { "解锁状态已失效" }
        val images = unlockedImages.mapValues { it.value.copyOf() }
        try {
            val sealed = withContext(Dispatchers.IO) {
                secure.saveUnlocked(entry, entry.title, entry.document(), images, password)
            }
            ChecklistSaveResult(
                stored = sealed,
                view = sealed.copy(title = entry.title, body = entry.document().plainText(), blocks = entry.document())
            )
        } finally {
            password.fill('\u0000')
            images.values.forEach { it.fill(0) }
        }
    }

    /** Store only the ciphertext projection in entries; active receives plaintext only while unlocked. */
    fun applyChecklistEntry(result: ChecklistSaveResult) {
        val stored = result.stored
        val index = entries.indexOfFirst { it.id == stored.id }
        if (index >= 0) entries[index] = stored else entries.add(stored)
        if (active?.id != stored.id) return
        active = if (stored.locked && ((unlocked && page == Page.READ) || checklistQueueDraining) && result.view != null) result.view else stored
        com.zpw.jianji.widget.ChecklistWidgetProvider.refresh(app)
    }
    private suspend fun persistPreferences(editorId: String? = if (page == Page.EDIT) active?.takeIf { it.revision > 0 }?.id else null) {
        val blockId = focusedTextId
        val cursor = draftValues[blockId]?.selection?.end ?: 0
        val currentSection = section.name; val currentMonth = month.toString()
        withContext(Dispatchers.IO) { preferences.write(currentSection, currentMonth, editorId, blockId, cursor) }
    }
    fun rememberNavigation() {
        if (!ready) return
        viewModelScope.launch { writes.withLock { runCatching { persistPreferences() } } }
    }
    fun onBackground() {
        securityGeneration++
        if (unlocked) { lockSensitive(); return }
        if (!ready) return
        debounce?.cancel()
        viewModelScope.launch { if (persistNow()) writes.withLock { runCatching { persistPreferences() } } }
    }
    fun refreshToday() { today = LocalDate.now(clock) }
    private fun openNow(entry: PreviewEntry) {
        checklistController.clearUi()
        if (deferredLock == null) sensitiveHidden = false
        active = entry
        page = Page.READ
    }

    /** Wait for already-submitted checklist writes before navigation/editing changes. */
    private fun withChecklistSettled(action: () -> Unit) {
        if (busy || securityBusy) return
        busy = true
        viewModelScope.launch {
            var settled = false
            try {
                val result = checklistController.flush()
                if (result == FlushResult.COMPLETED || result == FlushResult.FAILED) {
                    // A processed failure is safe to leave; the controller keeps the error visible.
                    if (result == FlushResult.FAILED) lastError = localized(R.string.rec_checklist_leave_failed)
                    action()
                    settled = true
                } else {
                    lastError = when (result) {
                        FlushResult.TIMED_OUT -> localized(R.string.rec_checklist_timeout_leave)
                        FlushResult.CANCELLED -> localized(R.string.rec_checklist_cancel_leave)
                        else -> null
                    }
                }
            } finally {
                busy = false
                if (settled) runPendingOpenIfReady()
                runDeferredLockIfReady()
            }
        }
    }

    private fun runPendingOpenIfReady() {
        if (!ready || busy || securityBusy) return
        val target = pendingOpenEntry ?: return
        pendingOpenEntry = null
        openNow(target)
    }

    private fun runDeferredLockIfReady() {
        if (!unlocked || busy || securityBusy) return
        val action = deferredLock ?: return
        deferredLock = null
        lockSensitive(action)
    }

    /** Hide the plaintext UI immediately; active is cleared after accepted saves have drained. */
    private fun hideSensitiveView() {
        titleState = ""; draftBlocks = listOf(DocumentBlock.Text()); draftValues.clear()
        typingBold = false; typingHighlight = false; typingColor = null; typingColorCleared = false; typingStrike = false
        focusedTextId = null; focusRequestId = null
        unlocked = false
        if (page == Page.EDIT) page = Page.READ
    }

    fun open(entry: PreviewEntry) {
        if (!ready) return
        if (busy || securityBusy) { pendingOpenEntry = entry; return }
        if (checklistController.hasPending() || checklistController.status == com.zpw.jianji.feature.checklist.ChecklistSaveStatus.FAILED) {
            withChecklistSettled { openNow(entry) }
        } else {
            openNow(entry)
        }
    }
    fun newEntry() { refreshToday(); newEntry(if (section == Section.DIARY) today else null) }
    fun newEntry(date: LocalDate?) {
        if (!ready || busy || imageBusy) return
        val found = date?.let { d -> entries.firstOrNull { it.date == d } }
        val action = {
            if (found?.locked == true) openNow(found) else beginDraft(found ?: PreviewEntry(UUID.randomUUID().toString(), date), false)
        }
        if (checklistController.hasPending() || checklistController.status == com.zpw.jianji.feature.checklist.ChecklistSaveStatus.FAILED) {
            withChecklistSettled(action)
        } else {
            action()
        }
    }
    fun edit() {
        val entry = active ?: return
        if ((!entry.locked || unlocked) && !busy) {
            if (checklistController.hasPending() || checklistController.status == com.zpw.jianji.feature.checklist.ChecklistSaveStatus.FAILED) {
                withChecklistSettled { active?.let { beginDraft(it, true) } }
            } else {
                beginDraft(entry, true)
            }
        }
    }
    fun newChecklist() {
        if (!ready || busy || imageBusy) return
        refreshToday()
        val action = {
            val checklist = DocumentBlock.Checklist(groups = listOf(ChecklistGroup()))
            beginDraft(PreviewEntry(UUID.randomUUID().toString(), null, blocks = listOf(checklist)), false)
        }
        if (checklistController.hasPending() || checklistController.status == com.zpw.jianji.feature.checklist.ChecklistSaveStatus.FAILED) {
            withChecklistSettled(action)
        } else {
            action()
        }
    }
    fun renameChecklistGroup(blockId: String, groupId: String, title: String) {
        updateChecklist(blockId) { checklist ->
            checklist.copy(groups = checklist.groups.map { if (it.id == groupId) it.copy(title = title) else it })
        }
    }
    fun addChecklistGroup(blockId: String, color: String? = null) {
        updateChecklist(blockId) { checklist ->
            if (checklist.groups.size >= ChecklistLimits.MAX_GROUPS) {
                saveError = localized(R.string.rec_groups_limit); checklist
            } else checklist.copy(groups = checklist.groups + ChecklistGroup(color = color))
        }
    }
    fun removeChecklistGroup(blockId: String, groupId: String) {
        updateChecklist(blockId) { checklist -> checklist.copy(groups = checklist.groups.filterNot { it.id == groupId }) }
    }
    fun setChecklistGroupColor(blockId: String, groupId: String, color: String?) {
        updateChecklist(blockId) { checklist ->
            checklist.copy(groups = checklist.groups.map { if (it.id == groupId) it.copy(color = color) else it })
        }
    }
    fun addChecklistItem(blockId: String, groupId: String) {
        updateChecklist(blockId) { checklist ->
            val total = checklist.groups.sumOf { it.items.size }
            if (total >= ChecklistLimits.MAX_ITEMS) {
                saveError = localized(R.string.rec_items_limit); checklist
            } else checklist.copy(groups = checklist.groups.map {
                if (it.id == groupId) it.copy(items = it.items + ChecklistItem()) else it
            })
        }
    }
    fun updateChecklistItemText(blockId: String, itemId: String, text: String) {
        updateChecklist(blockId) { checklist ->
            checklist.copy(groups = checklist.groups.map { group ->
                group.copy(items = group.items.map { if (it.id == itemId) it.copy(text = text) else it })
            })
        }
    }
    fun updateChecklistItemNote(blockId: String, itemId: String, note: String) {
        updateChecklist(blockId) { checklist ->
            checklist.copy(groups = checklist.groups.map { group ->
                group.copy(items = group.items.map { if (it.id == itemId) it.copy(note = note.ifBlank { null }) else it })
            })
        }
    }
    fun toggleChecklistItem(blockId: String, itemId: String, completed: Boolean) {
        updateChecklist(blockId) { checklist ->
            checklist.copy(groups = checklist.groups.map { group ->
                group.copy(items = group.items.map { if (it.id == itemId) it.copy(completed = completed) else it })
            })
        }
    }
    fun removeChecklistItem(blockId: String, itemId: String) {
        updateChecklist(blockId) { checklist ->
            checklist.copy(groups = checklist.groups.map { group ->
                group.copy(items = group.items.filterNot { it.id == itemId })
            })
        }
    }
    private fun updateChecklist(blockId: String, transform: (DocumentBlock.Checklist) -> DocumentBlock.Checklist) {
        if (busy || imageBusy) return
        val current = draftBlocks.firstOrNull { it is DocumentBlock.Checklist && it.id == blockId } as? DocumentBlock.Checklist ?: return
        val updated = transform(current)
        if (updated == current) return
        draftBlocks = draftBlocks.map { if (it.id == blockId) updated else it }
        changed()
    }

    /**
     * Saves the current draft before an AI request and freezes the values that the eventual
     * preview must still match. The service sends only organizeSourceText(), not the title.
     */
    suspend fun prepareAiOrganize(): AiOrganizeDraft? {
        if (!ready || page != Page.EDIT || busy || imageBusy) return null
        val entry = active ?: return null
        if (entry.locked || entry.date != null || draftBlocks.any { it is DocumentBlock.Checklist }) return null
        // Freeze editor/navigation only while taking and persisting the stable snapshot. The AI
        // network request itself must not hold this lock.
        busy = true
        try {
            debounce?.cancel()
            if (!persistNow()) return null
            if (committedVersion != localVersion) return null
            val saved = active ?: return null
            return AiOrganizeDraft(
                entryId = saved.id,
                revision = saved.revision,
                localVersion = localVersion,
                title = draftTitle,
                sourceText = draftBlocks.organizeSourceText()
            )
        } finally {
            busy = false
        }
    }

    /**
     * Applies an AI preview only after the user explicitly confirms. All request-start snapshot
     * values must still match; the original draft is restored if persistence fails.
     */
    suspend fun applyOrganizedChecklist(
        entryId: String,
        expectedRevision: Long,
        expectedLocalVersion: Long,
        title: String,
        checklist: DocumentBlock.Checklist,
        sourceText: String,
        supplement: String
    ): Boolean {
        val current = active ?: return false
        if (page != Page.EDIT || busy || imageBusy) return false
        if (current.id != entryId || current.revision != expectedRevision || localVersion != expectedLocalVersion || current.locked) return false
        val oldTitle = titleState
        val oldBlocks = draftBlocks
        val oldValues = draftValues.toMap()
        val oldVersion = localVersion
        val oldCommitted = committedVersion
        val oldSaved = savedVersionState
        debounce?.cancel()
        val pictures = oldBlocks.filterIsInstance<DocumentBlock.Picture>()
        val newBlocks = buildList {
            add(checklist.copy(sourceText = sourceText.takeIf { it.isNotBlank() }))
            if (supplement.isNotBlank()) add(DocumentBlock.Text(supplement))
            addAll(pictures)
        }
        titleState = title.ifBlank { localized(R.string.rec_default_checklist_title) }
        draftBlocks = newBlocks
        draftValues.clear()
        focusedTextId = null
        focusRequestId = null
        changed()
        val saved = persistNow()
        if (!saved) {
            titleState = oldTitle
            draftBlocks = oldBlocks
            draftValues.clear(); draftValues.putAll(oldValues)
            localVersion = oldVersion; localVersionState = oldVersion
            committedVersion = oldCommitted; savedVersionState = oldSaved
            return false
        }
        return true
    }

    fun appendOrganizedChecklist(
        entryId: String,
        blockId: String,
        organized: com.zpw.jianji.core.ai.OrganizedChecklist,
        sourceText: String
    ): Int {
        if (busy || imageBusy) return 0
        val currentEntry = active ?: return 0
        if (currentEntry.id != entryId || page != Page.EDIT) return 0
        val current = draftBlocks.filterIsInstance<DocumentBlock.Checklist>().firstOrNull { it.id == blockId } ?: return 0
        val (updated, itemCount) = current.appendOrganized(organized, sourceText, localized(R.string.checklist_default_title))
        if (itemCount == 0) return 0
        draftBlocks = draftBlocks.map { if (it.id == blockId) updated else it }
        changed()
        return itemCount
    }

    suspend fun applyPolishedNote(
        entryId: String,
        expectedRevision: Long,
        expectedLocalVersion: Long,
        title: String,
        body: String
    ): Boolean {
        val current = active ?: return false
        if (page != Page.EDIT || busy || imageBusy) return false
        if (current.id != entryId || current.revision != expectedRevision || localVersion != expectedLocalVersion || current.locked) return false
        if (body.isBlank()) return false
        val oldTitle = titleState
        val oldBlocks = draftBlocks
        val oldValues = draftValues.toMap()
        val oldVersion = localVersion
        val oldCommitted = committedVersion
        val oldSaved = savedVersionState
        debounce?.cancel()
        val pictures = oldBlocks.filterIsInstance<DocumentBlock.Picture>()
        val newBlocks = listOf(DocumentBlock.Text(body)) + pictures
        titleState = title.ifBlank { oldTitle }
        draftBlocks = newBlocks
        draftValues.clear()
        focusedTextId = null
        focusRequestId = null
        changed()
        val saved = persistNow()
        if (!saved) {
            titleState = oldTitle
            draftBlocks = oldBlocks
            draftValues.clear(); draftValues.putAll(oldValues)
            localVersion = oldVersion; localVersionState = oldVersion
            committedVersion = oldCommitted; savedVersionState = oldSaved
            return false
        }
        return true
    }

    private fun normalizeOrderedBlocks(blocks: List<DocumentBlock>): List<DocumentBlock> = blocks.normalizedOrderedParagraphs()

    private fun beginDraft(entry: PreviewEntry, reading: Boolean) {
        editorToken++; checklistController.clearUi(); if (deferredLock == null) sensitiveHidden = false; active = entry; titleState = entry.title; draftBlocks = normalizeOrderedBlocks(entry.document().withTextSlots()); draftValues.clear()
        typingBold = false; typingHighlight = false; typingColor = null; typingColorCleared = false; typingStrike = false
        LocalImages.protectDraft(draftBlocks.filterIsInstance<DocumentBlock.Picture>().map { it.fileName })
        localVersion = 0; committedVersion = 0; savedVersionState = 0; localVersionState = 0
        saveError = null; saveConflict = false; imageStatus = null; returnToRead = reading
        focusedTextId = draftBlocks.filterIsInstance<DocumentBlock.Text>().lastOrNull()?.id
        focusedTextId?.let { id ->
            val text = draftBlocks.filterIsInstance<DocumentBlock.Text>().last { it.id == id }
            draftValues[id] = TextFieldValue(text.text, TextRange(text.text.length))
        }
        focusRequestId = focusedTextId; page = Page.EDIT
    }
    fun finishEditing() {
        if (busy) return
        if (imageBusy) { imageStatus = localized(R.string.rec_image_busy); return }
        busy = true; debounce?.cancel()
        viewModelScope.launch {
            try {
                do { if (!persistNow()) return@launch } while (committedVersion != localVersion)
                writes.withLock {
                    if (!returnToRead) active?.date?.let { month = YearMonth.from(it) }
                    persistPreferences(null)
                    page = if (returnToRead) Page.READ else Page.HOME
                }
            } catch (_: Exception) { saveError = localized(R.string.rec_exit_position_failed) }
            finally { busy = false; runDeferredLockIfReady(); runPendingOpenIfReady() }
        }
    }
    fun refreshCleanupStatus() {
        try {
            cleanupPending = repository.pendingCleanupFiles().isNotEmpty() || secure.pendingCiphertextCleanup().isNotEmpty()
        } catch (e: Exception) {
            cleanupPending = true
            cleanupStatus = localized(R.string.rec_cleanup_log_error, e.message ?: localized(R.string.rec_reason_read_failed))
        }
    }

    fun retryPendingCleanup() {
        if (cleanupBusy || permanentDeleteBusy) return
        cleanupBusy = true
        cleanupStatus = null
        viewModelScope.launch {
            try {
                val imageOk = withContext(Dispatchers.IO) { repository.retryPendingCleanup() }
                val cipherOk = withContext(Dispatchers.IO) { secure.retryPendingCiphertextCleanup() }
                cleanupStatus = if (imageOk && cipherOk) localized(R.string.rec_cleanup_done)
                else localized(R.string.rec_cleanup_pending)
            } catch (e: Exception) {
                cleanupStatus = localized(R.string.rec_cleanup_incomplete, e.message ?: localized(R.string.rec_reason_logs_failed))
            } finally {
                cleanupBusy = false
                refreshCleanupStatus()
            }
        }
    }

    fun deleteActive() {
        val entry = active ?: return
        if (busy) return
        busy = true; lastError = null
        viewModelScope.launch {
            try { writes.withLock {
                val filesClean = withContext(Dispatchers.IO) {
                    repository.permanentlyDelete(entry.id, entry.revision) { bins -> secure.addPendingCiphertextCleanup(bins) }
                }
                val cipherClean = runCatching { withContext(Dispatchers.IO) { secure.cleanupUnreferencedCiphertext() } }.getOrDefault(false)
                entries.removeAll { it.id == entry.id }; active = null; page = Page.HOME; persistPreferences(null); com.zpw.jianji.widget.ChecklistWidgetProvider.refresh(app)
                refreshCleanupStatus()
                if (!filesClean || !cipherClean) lastError = localized(R.string.rec_delete_pending)
            } } catch (_: Exception) { lastError = localized(R.string.rec_delete_failed) }
            finally { busy = false; runDeferredLockIfReady(); runPendingOpenIfReady() }
        }
    }
    fun trashActive() {
        val entry = active ?: return
        if (busy) return
        busy = true; lastError = null
        viewModelScope.launch {
            try { writes.withLock {
                withContext(Dispatchers.IO) { repository.trash(entry.id, entry.revision) }
                entries.removeAll { it.id == entry.id }; active = null; page = Page.HOME; persistPreferences(null); com.zpw.jianji.widget.ChecklistWidgetProvider.refresh(app)
            } } catch (_: Exception) { lastError = localized(R.string.rec_trash_open_failed) }
            finally { busy = false; runDeferredLockIfReady(); runPendingOpenIfReady() }
        }
    }
    fun trashEntry(entry: PreviewEntry) {
        if (busy) return
        busy = true; lastError = null
        viewModelScope.launch {
            try { writes.withLock {
                withContext(Dispatchers.IO) { repository.trash(entry.id, entry.revision) }
                entries.removeAll { it.id == entry.id }
                if (active?.id == entry.id) { active = null; page = Page.HOME; persistPreferences(null) }
            } } catch (_: Exception) { lastError = localized(R.string.rec_trash_failed) }
            finally { busy = false; runDeferredLockIfReady(); runPendingOpenIfReady() }
        }
    }

    fun restoreFromTrash(entry: PreviewEntry) {
        viewModelScope.launch {
            try { withContext(Dispatchers.IO) { repository.restoreFromTrash(entry.id, entry.revision) }; load(); com.zpw.jianji.widget.ChecklistWidgetProvider.refresh(app) }
            catch (_: Exception) { lastError = localized(R.string.rec_restore_failed) }
        }
    }
    fun permanentlyDeleteActive() {
        val entry = active ?: return
        if (busy || permanentDeleteBusy || cleanupBusy) return
        permanentDeleteBusy = true
        lastError = null
        viewModelScope.launch {
            try {
                val filesClean = withContext(Dispatchers.IO) {
                    repository.permanentlyDelete(entry.id, entry.revision) { bins -> secure.addPendingCiphertextCleanup(bins) }
                }
                val cipherClean = runCatching { withContext(Dispatchers.IO) { secure.cleanupUnreferencedCiphertext() } }.getOrDefault(false)
                entries.removeAll { it.id == entry.id }
                if (active?.id == entry.id) {
                    active = null
                    page = Page.HOME
                }
                refreshCleanupStatus()
                com.zpw.jianji.widget.ChecklistWidgetProvider.refresh(app)
                if (!filesClean || !cipherClean) lastError = localized(R.string.rec_permanent_pending)
            } catch (_: Exception) {
                lastError = localized(R.string.rec_permanent_failed)
            } finally {
                permanentDeleteBusy = false
            }
        }
    }

    fun permanentlyDeleteFromTrash(entry: PreviewEntry) {
        if (permanentDeleteBusy || cleanupBusy) return
        permanentDeleteBusy = true
        viewModelScope.launch {
            try {
                val filesClean = withContext(Dispatchers.IO) {
                    repository.permanentlyDelete(entry.id, entry.revision) { bins -> secure.addPendingCiphertextCleanup(bins) }
                }
                val cipherClean = runCatching { withContext(Dispatchers.IO) { secure.cleanupUnreferencedCiphertext() } }.getOrDefault(false)
                entries.removeAll { it.id == entry.id }
                refreshCleanupStatus()
                com.zpw.jianji.widget.ChecklistWidgetProvider.refresh(app)
                if (!filesClean || !cipherClean) lastError = localized(R.string.rec_permanent_pending)
            } catch (_: Exception) { lastError = localized(R.string.rec_permanent_failed) }
            finally { permanentDeleteBusy = false }
        }
    }
    fun togglePin(entry: PreviewEntry) {
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) { repository.setPinned(entry.id, !entry.isPinned, entry.revision) }
                if (active?.id == updated.id) active = updated
                load()
            } catch (_: Exception) { lastError = localized(R.string.rec_pin_failed) }
        }
    }
    suspend fun convertNoteToDiary(date: LocalDate, append: Boolean, expectedTargetRevision: Long?): ConversionResult {
        if (busy) return ConversionResult.CONFLICT
        val note = active ?: return ConversionResult.NOT_A_NOTE
        if (note.date != null || note.locked) return ConversionResult.NOT_A_NOTE
        refreshToday(); if (date > today) return ConversionResult.FUTURE_DATE
        val target = entries.firstOrNull { it.date == date }
        if (target?.locked == true) return ConversionResult.LOCKED
        if (target != null && !append) return ConversionResult.CONFLICT
        
        busy = true
        return try { writes.withLock {
            val converted = withContext(Dispatchers.IO) { repository.convert(note.id, date, append, expectedTargetRevision, note.revision) }
            val all = withContext(Dispatchers.IO) { repository.list() }
            entries.clear(); entries.addAll(all); active = converted; section = Section.DIARY; month = YearMonth.from(date); page = Page.READ
            runCatching { persistPreferences(null) }
            ConversionResult.SUCCESS
        } } catch (_: Exception) { lastError = localized(R.string.rec_convert_failed); ConversionResult.CONFLICT }
        finally { busy = false; runDeferredLockIfReady(); runPendingOpenIfReady() }
    }
    fun updateText(id: String, value: TextFieldValue) {
        if (busy) return
        val previous = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == id } ?: return
        draftValues[id] = value
        if (previous.text != value.text) {
            var prefix = 0
            while (prefix < previous.text.length && prefix < value.text.length && previous.text[prefix] == value.text[prefix]) prefix++
            var suffix = 0
            while (suffix < previous.text.length - prefix && suffix < value.text.length - prefix &&
                previous.text[previous.text.length - 1 - suffix] == value.text[value.text.length - 1 - suffix]) suffix++
            val insertedStart = prefix
            val insertedEnd = value.text.length - suffix
            val adjusted = adjustTextSpans(previous.text, value.text, previous.spans)
            draftBlocks = draftBlocks.map {
                if (it.id == id) previous.copy(
                    text = value.text,
                    spans = if (insertedEnd > insertedStart) adjusted.applySpanAttributes(
                        insertedStart, insertedEnd, value.text.length,
                        bold = true.takeIf { typingBold },
                        highlight = true.takeIf { typingHighlight },
                        color = typingColor,
                        clearColor = typingColorCleared,
                        strikethrough = true.takeIf { typingStrike }
                    ) else adjusted
                ) else it
            }
            changed()
        }
    }

    /** Applies bold/highlight to the current selection of the focused text block. */
    fun toggleTextSpan(bold: Boolean) {
        if (busy) return
        val id = focusedTextId ?: return
        val value = draftValues[id] ?: return
        val start = value.selection.min.coerceIn(0, value.text.length)
        val end = value.selection.max.coerceIn(0, value.text.length)
        if (start >= end) {
            if (bold) typingBold = !typingBold else typingHighlight = !typingHighlight
            return
        }
        val current = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == id } ?: return
        val spans = if (bold) current.spans.toggleBold(start, end, current.text.length)
        else current.spans.toggleHighlight(start, end, current.text.length)
        draftBlocks = draftBlocks.map { if (it.id == id) current.copy(spans = spans) else it }
        if (bold) typingBold = spans.rangeFullyFormatted(start, end, bold = true)
        else typingHighlight = spans.rangeFullyFormatted(start, end, highlight = true)
        changed()
    }

    /** Applies a font color to the selection, or arms it for subsequent typing. */
    fun toggleTextColor(color: String?) {
        if (busy) return
        val id = focusedTextId ?: return
        val value = draftValues[id] ?: return
        val start = value.selection.min.coerceIn(0, value.text.length)
        val end = value.selection.max.coerceIn(0, value.text.length)
        if (start >= end) {
            typingColor = color
            typingColorCleared = color == null
            return
        }
        val current = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == id } ?: return
        val spans = current.spans.applyTextColor(start, end, current.text.length, color)
        draftBlocks = draftBlocks.map { if (it.id == id) current.copy(spans = spans) else it }
        typingColor = color
        typingColorCleared = color == null
        changed()
    }

    fun toggleTextStrikethrough() {
        if (busy) return
        val id = focusedTextId ?: return
        val value = draftValues[id] ?: return
        val start = value.selection.min.coerceIn(0, value.text.length)
        val end = value.selection.max.coerceIn(0, value.text.length)
        if (start >= end) {
            typingStrike = !typingStrike
            return
        }
        val current = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == id } ?: return
        val spans = current.spans.toggleStrikethrough(start, end, current.text.length)
        draftBlocks = draftBlocks.map { if (it.id == id) current.copy(spans = spans) else it }
        typingStrike = spans.rangeFullyStruck(start, end)
        changed()
    }

    fun setTextStyle(blockId: String, style: TextBlockStyle) {
        if (busy) return
        draftBlocks = draftBlocks.map { if (it.id == blockId && it is DocumentBlock.Text) it.copy(style = style) else it }
        changed()
    }

    /** Applies heading/quote/ordered style to the current paragraph (or all selected paragraphs). */
    fun applyParagraphStyle(style: TextBlockStyle) {
        if (busy) return
        val id = focusedTextId ?: draftBlocks.filterIsInstance<DocumentBlock.Text>().lastOrNull()?.id ?: return
        val current = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == id } ?: return
        // Standard note-app behavior: pressing an active paragraph style again removes it.
        val targetStyle = if (style != TextBlockStyle.NORMAL && current.style == style) TextBlockStyle.NORMAL else style
        val value = draftValues[id]
        val start = value?.selection?.min?.coerceIn(0, current.text.length) ?: current.text.length
        val end = value?.selection?.max?.coerceIn(start, current.text.length) ?: start
        val lineStart = current.text.lastIndexOf('\n', (start - 1).coerceAtLeast(0)).let { if (it < 0) 0 else it + 1 }
        // A selection that ends exactly after a newline has already reached the next paragraph;
        // do not include that next paragraph.
        val effectiveEnd = if (end > lineStart && end <= current.text.length && current.text[end - 1] == '\n') end - 1 else end
        val lineEnd = current.text.indexOf('\n', effectiveEnd.coerceAtMost(current.text.length)).let { if (it < 0) current.text.length else it }
        if (lineStart == 0 && lineEnd == current.text.length) {
            // A whole-block style still splits multi-line content into one block per paragraph so
            // editor and reader number every paragraph consistently.
            if (!current.text.contains('\n') || targetStyle == TextBlockStyle.NORMAL) {
                setTextStyle(id, targetStyle)
                return
            }
        }
        val index = draftBlocks.indexOfFirst { it.id == id }
        val prefix = current.text.substring(0, lineStart)
        val selected = current.text.substring(lineStart, lineEnd)
        val suffix = current.text.substring(lineEnd)
        val parts = selected.split('\n')
        val selectedBlocks = mutableListOf<DocumentBlock.Text>()
        var offset = lineStart
        parts.forEachIndexed { partIndex, part ->
            val chunk = part + if (partIndex < parts.lastIndex) "\n" else ""
            val chunkStyle = if (part.isBlank()) TextBlockStyle.NORMAL else targetStyle
            selectedBlocks.add(
                DocumentBlock.Text(
                    text = chunk,
                    id = if (selectedBlocks.isEmpty()) current.id else UUID.randomUUID().toString(),
                    spans = current.spans.sliceSpans(offset, offset + chunk.length),
                    style = chunkStyle
                )
            )
            offset += chunk.length
        }
        val replacement = buildList {
            if (prefix.isNotEmpty()) add(DocumentBlock.Text(prefix, UUID.randomUUID().toString(), current.spans.sliceSpans(0, lineStart), current.style))
            addAll(selectedBlocks)
            if (suffix.isNotEmpty()) add(DocumentBlock.Text(suffix, UUID.randomUUID().toString(), current.spans.sliceSpans(lineEnd, current.text.length), current.style))
        }
        draftBlocks = draftBlocks.take(index) + replacement + draftBlocks.drop(index + 1)
        draftValues.clear()
        // Keep the cursor/selection in the paragraph where it started.
        var focusBlock = selectedBlocks.first()
        var localStart = 0
        var localEnd = 0
        var consumed = 0
        for (block in selectedBlocks) {
            val length = block.text.length
            if (start < lineStart + consumed + length || block === selectedBlocks.last()) {
                focusBlock = block
                localStart = (start - lineStart - consumed).coerceIn(0, length)
                localEnd = (end - lineStart - consumed).coerceIn(localStart, length)
                break
            }
            consumed += length
        }
        draftValues[focusBlock.id] = TextFieldValue(focusBlock.text, TextRange(localStart, localEnd))
        focusedTextId = focusBlock.id
        focusRequestId = focusBlock.id
        changed()
    }
    fun addDivider() {
        if (busy) return
        val index = draftBlocks.indexOfFirst { it.id == focusedTextId }.let { if (it < 0) draftBlocks.size else it + 1 }
        val blocks = draftBlocks.toMutableList()
        val divider = DocumentBlock.Text(DividerMark)
        val insertAt = index.coerceIn(0, blocks.size)
        blocks.add(insertAt, divider)
        val next = DocumentBlock.Text()
        blocks.add(insertAt + 1, next)
        draftBlocks = blocks
        focusedTextId = next.id
        focusRequestId = next.id
        draftValues[next.id] = TextFieldValue("", TextRange(0))
        changed()
    }

    fun removeDraftBlock(blockId: String) {
        if (busy) return
        draftBlocks = draftBlocks.filterNot { it.id == blockId }
        draftValues.remove(blockId)
        if (draftBlocks.none { it is DocumentBlock.Text }) draftBlocks = draftBlocks + DocumentBlock.Text()
        changed()
    }

    fun addPicture(fileName: String, textId: String, offset: Int) {        if (busy) return
        
        draftBlocks = insertPicture(draftBlocks, textId, offset, fileName)
        LocalImages.protectDraft(listOf(fileName))
        val left = draftBlocks.first { it.id == textId } as DocumentBlock.Text
        draftValues[textId] = TextFieldValue(left.text, TextRange(left.text.length))
        focusedTextId = draftBlocks[draftBlocks.indexOf(left) + 2].id; focusRequestId = focusedTextId; changed()
    }
    fun removeDraftPicture(id: String) {
        if (busy) return
        draftBlocks = removePicture(draftBlocks, id)
        draftValues.keys.toList().forEach { key ->
            val block = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == key }
            if (block == null) draftValues.remove(key) else if (draftValues[key]?.text != block.text) draftValues[key] = TextFieldValue(block.text, TextRange(block.text.length))
        }
        changed()
    }
    private data class PickerTarget(val recordId: String, val textId: String, val offset: Int)
    private var pickerTarget: PickerTarget? = null
    /** Captures the caret position before the picker opens, because returning may have locked the session. */
    fun prepareEncryptedPicturePicker() {
        val record = active ?: return
        if (!record.locked) { pickerTarget = null; return }
        val text = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == focusedTextId }
            ?: draftBlocks.filterIsInstance<DocumentBlock.Text>().lastOrNull() ?: return
        pickerTarget = PickerTarget(record.id, text.id, draftValues[text.id]?.selection?.max ?: text.text.length)
    }
    fun importPicture(context: Context, uri: Uri?) {
        val target = pickerTarget
        pickerTarget = null
        if (uri == null || !ready || imageBusy) return
        val record = active ?: return
        if (target != null && target.recordId == record.id && record.locked) {
            if (!unlocked || page != Page.EDIT) {
                pendingLockedImport = LockedImageImport(record.id, target.textId, target.offset, uri)
                imageStatus = localized(R.string.rec_image_locked_reenter)
            } else {
                importEncryptedPicture(uri, target.textId, target.offset)
            }
            return
        }
        if (busy || page != Page.EDIT) return
        
        val text = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == focusedTextId }
            ?: draftBlocks.filterIsInstance<DocumentBlock.Text>().lastOrNull() ?: return
        val offset = draftValues[text.id]?.selection?.max ?: text.text.length
        if (record.locked) {
            // Defensive path for a locked record whose target was not recorded (for example a rebuilt screen).
            if (!unlocked) {
                pendingLockedImport = LockedImageImport(record.id, text.id, offset, uri)
                imageStatus = localized(R.string.rec_image_locked_reenter)
                return
            }
            importEncryptedPicture(uri, text.id, offset)
            return
        }
        val token = editorToken; val generation = ++importToken
        imageBusy = true; imageStatus = null
        imageJob = viewModelScope.launch {
            var store: LocalImages? = null; var imported: String? = null
            try {
                withContext(Dispatchers.IO) { val ctx = currentCoroutineContext(); store = LocalImages(app); imported = store!!.importImage(uri) { ctx.ensureActive() } }
                if (token != editorToken || page != Page.EDIT) return@launch
                addPicture(imported!!, text.id, offset); imported = null
                imageStatus = localized(R.string.rec_image_inserted_saving)
                imageBusy = false
                launchSave()
            } catch (_: CancellationException) { }
            catch (_: Exception) { imageStatus = localized(R.string.rec_image_import_failed) }
            finally {
                withContext(NonCancellable + Dispatchers.IO) { imported?.let { runCatching { store?.delete(it) } } }
                if (generation == importToken) imageBusy = false
            }
        }
    }
    /** Normalizes straight into memory and persists only ciphertext: no plaintext picture is written to disk. */
    private fun importEncryptedPicture(uri: Uri, textId: String, offset: Int) {
        val password = sessionPassword?.copyOf()
        val recordId = active?.id
        if (password == null || recordId == null) { imageStatus = localized(R.string.rec_unlock_expired); return }
        val token = editorToken; val generation = ++importToken
        imageBusy = true; imageStatus = null
        imageJob = viewModelScope.launch {
            var imageName: String? = null
            try {
                val normalized = withContext(Dispatchers.IO) { LocalImages(app).normalizeImage(uri) }
                if (token != editorToken || page != Page.EDIT || !unlocked || active?.id != recordId) { normalized.bytes.fill(0); return@launch }
                val name = UUID.randomUUID().toString() + normalized.extension
                imageName = name
                unlockedImages[name] = normalized.bytes
                addPicture(name, textId, offset)
                imageStatus = localized(R.string.rec_image_inserted_encrypting)
                imageBusy = false
                launchSave()
            } catch (_: CancellationException) { }
            catch (_: Exception) {
                imageName?.let { unlockedImages.remove(it)?.fill(0) }
                imageStatus = localized(R.string.rec_image_import_failed)
            } finally { password.fill('\u0000'); if (generation == importToken) imageBusy = false }
        }
    }
    fun cancelLockedImport() {
        pendingLockedImport = null
        imageStatus = localized(R.string.rec_image_cancelled)
    }
    /** Re-authenticates after the picker round trip, restores the edit position and encrypts the picture. */
    fun resumeLockedImport(password: CharArray) {
        val request = pendingLockedImport
        if (request == null) { password.fill('\u0000'); return }
        pendingLockedImport = null
        imageBusy = true; imageStatus = localized(R.string.rec_image_recovering)
        viewModelScope.launch {
            var pendingPassword = password
            var unlockedResult: UnlockedRecord? = null
            var imageName: String? = null
            try {
                // The automatic final save may still be running; wait instead of dropping the picked picture.
                var waited = 0L
                while ((securityBusy || busy || saveBusy) && waited < 60_000) { delay(50); waited += 50 }
                if (securityBusy || busy || saveBusy) {
                    pendingLockedImport = request
                    imageStatus = localized(R.string.rec_image_wait_save)
                    return@launch
                }
                if (page != Page.READ && page != Page.EDIT) {
                    imageStatus = localized(R.string.rec_image_left)
                    return@launch
                }
                if (active?.id != request.recordId) {
                    imageStatus = localized(R.string.rec_image_switched)
                    return@launch
                }
                securityBusy = true; busy = true
                val current = withContext(Dispatchers.IO) { repository.get(request.recordId) } ?: error("记录不存在或已被删除")
                check(current.locked) { "这条记录已经不再加密" }
                val result = withContext(Dispatchers.IO) { secure.unlock(current, pendingPassword) }
                unlockedResult = result
                val normalized = withContext(Dispatchers.IO) { LocalImages(app).normalizeImage(request.uri) }
                sessionPassword?.fill('\u0000'); sessionPassword = pendingPassword.copyOf()
                unlockedImages.values.forEach { it.fill(0) }; unlockedImages.clear(); unlockedImages.putAll(result.images)
                unlockedResult = null
                unlocked = true; deferredLock = null; lastInteraction = System.currentTimeMillis()
                beginDraft(result.record, true)
                // addPicture refuses edits while the exit/save guard is set; the insert is our own atomic step.
                busy = false
                val target = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == request.textId }
                    ?: draftBlocks.filterIsInstance<DocumentBlock.Text>().lastOrNull() ?: error("找不到文字插入位置")
                val name = UUID.randomUUID().toString() + normalized.extension
                imageName = name
                unlockedImages[name] = normalized.bytes
                addPicture(name, target.id, request.offset)
                imageStatus = localized(R.string.rec_image_inserted_encrypting)
                imageStatus = if (persistNow()) localized(R.string.rec_image_encrypted_added) else localized(R.string.rec_image_added_not_encrypted)
            } catch (_: javax.crypto.AEADBadTagException) {
                imageName?.let { unlockedImages.remove(it)?.fill(0) }
                imageStatus = localized(R.string.rec_image_wrong_password)
            } catch (e: Exception) {
                imageName?.let { unlockedImages.remove(it)?.fill(0) }
                if (unlocked) { clearSensitiveMemory(); active = active?.copy(locked = true); if (page == Page.EDIT) page = Page.READ }
                imageStatus = localized(R.string.rec_image_insert_failed, e.message ?: localized(R.string.rec_reason_password_storage))
            } finally {
                unlockedResult?.close()
                pendingPassword.fill('\u0000')
                securityBusy = false; busy = false; imageBusy = false
                runDeferredLockIfReady()
                runPendingOpenIfReady()
            }
        }
    }
    /** Converts one imported record to the app's current password group without resetting any records. */
    fun rekeyActive(newPassword: CharArray) {
        val record = active
        val oldPassword = sessionPassword?.copyOf()
        if (record == null || !record.locked || !unlocked || oldPassword == null || page != Page.READ) {
            oldPassword?.fill('\u0000'); newPassword.fill('\u0000'); return
        }
        if (securityBusy || busy || saveBusy) { oldPassword.fill('\u0000'); newPassword.fill('\u0000'); return }
        securityBusy = true; busy = true; securityStatus = null
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.IO) { secure.rekeyRecord(record, oldPassword, newPassword) }
                clearSensitiveMemory()
                val rows = withContext(Dispatchers.IO) { repository.list() }
                entries.clear(); entries.addAll(rows)
                active = updated
                securityStatus = localized(R.string.rec_rekey_done)
            } catch (e: Exception) {
                clearSensitiveMemory()
                runCatching { withContext(Dispatchers.IO) { repository.list() } }.getOrNull()?.let { rows ->
                    entries.clear(); entries.addAll(rows); active = record.let { r -> rows.firstOrNull { it.id == r.id } }
                }
                securityStatus = localized(R.string.rec_rekey_failed, e.message ?: localized(R.string.rec_reason_password_storage))
            } finally {
                oldPassword.fill('\u0000'); newPassword.fill('\u0000'); securityBusy = false; busy = false
                if (!unlocked) deferredLock = null
                if (unlocked) runDeferredLockIfReady()
            }
        }
    }
    fun cancelImageImport() { imageJob?.cancel(); imageStatus = localized(R.string.rec_image_cancel_cleanup) }
    fun saveConflictAsNote() {
        if (active?.locked == true) { saveError = localized(R.string.rec_conflict_plain); return }
        if (!saveConflict || busy || imageBusy || saveBusy) return
        active = PreviewEntry(UUID.randomUUID().toString(), null)
        returnToRead = false; section = Section.QUICKNOTE; saveConflict = false; saveError = null
        localVersion++; localVersionState = localVersion; committedVersion = -1
        launchSave()
    }
    fun recoverLegacyPictures() {
        if (!ready || busy) return
        busy = true; lastError = null
        viewModelScope.launch {
            try { writes.withLock {
                val recovered = withContext(Dispatchers.IO) {
                    val images = LocalImages(app)
                    val remaining = images.legacyNames().toSet() - repository.referencedAttachments()
                    remaining.chunked(12).forEachIndexed { i, names ->
                        val blocks = listOf(DocumentBlock.Text(localized(R.string.legacy_image_text))) +
                            names.flatMap { listOf(DocumentBlock.Picture(images.copyLegacy(it)), DocumentBlock.Text()) }
                        repository.save(PreviewEntry(UUID.randomUUID().toString(), null, title = localized(R.string.legacy_image_title, i + 1), blocks = blocks), 0)
                    }
                    repository.list()
                }
                entries.clear(); entries.addAll(recovered); legacyCount = 0; section = Section.QUICKNOTE
                lastError = localized(R.string.rec_legacy_restored)
            } } catch (_: Exception) { lastError = localized(R.string.rec_legacy_partial) }
            finally { busy = false; runDeferredLockIfReady(); runPendingOpenIfReady() }
        }
    }
    fun back() {
        if (busy) return
        if (unlocked && page == Page.READ) { lockSensitive { page = Page.HOME }; return }
        when (page) {
            Page.EDIT -> finishEditing()
            Page.AI_CONFIG, Page.AI_HISTORY, Page.AI_MEMORY -> page = Page.AI
            Page.DATA, Page.PRIVACY -> page = Page.SETTINGS
            Page.TRASH -> page = Page.DATA
            Page.READ -> {
                if (checklistController.hasPending() || checklistController.status == com.zpw.jianji.feature.checklist.ChecklistSaveStatus.FAILED) {
                    withChecklistSettled { page = Page.HOME }
                } else {
                    page = Page.HOME
                }
            }
            else -> page = Page.HOME
        }
    }
    fun setPasswordHint(password: CharArray, hint: String) {
        if (securityBusy || busy || saveBusy) { password.fill('\u0000'); return }
        securityBusy = true
        securityStatus = null
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { secure.updateHint(password, hint) }
                passwordHint = withContext(Dispatchers.IO) { secure.passwordHint() }
                securityStatus = localized(R.string.rec_hint_saved)
            } catch (_: Exception) {
                securityStatus = localized(R.string.rec_hint_failed)
            } finally {
                password.fill('\u0000')
                securityBusy = false
            }
        }
    }

    fun securityAction(action: String, password: CharArray, confirmation: CharArray = charArrayOf(), hint: String? = null) {
        if (securityBusy || busy || saveBusy) { password.fill('\u0000'); confirmation.fill('\u0000'); return }
        val record = active
        val generation = securityGeneration
        securityBusy = true; busy = true; securityStatus = null
        viewModelScope.launch {
            var pendingUnlock: UnlockedRecord? = null
            try {
                withContext(Dispatchers.IO) {
                    when (action) {
                        "setup" -> { require(password.contentEquals(confirmation)); secure.setup(password); if (!hint.isNullOrBlank()) secure.updateHint(password, hint) }
                        "encrypt" -> { check(record != null); secure.encrypt(record, password) }
                        "change" -> { require(confirmation.size >= 10); secure.changePassword(password, confirmation); if (!hint.isNullOrBlank()) secure.updateHint(confirmation, hint) }
                        "remove" -> { check(record != null); secure.removeEncryption(record, password) }
                        "unlock" -> Unit
                    }
                }
                if (action == "unlock") {
                    withContext(Dispatchers.IO) { pendingUnlock = secure.unlock(requireNotNull(record), password) }
                    val result = requireNotNull(pendingUnlock)
                    if (generation != securityGeneration) { securityStatus = localized(R.string.rec_unlock_cleared); return@launch }
                    sessionPassword?.fill('\u0000'); sessionPassword = password.copyOf()
                    unlockedImages.values.forEach { it.fill(0) }; unlockedImages.clear(); unlockedImages.putAll(result.images)
                    active = result.record; unlocked = true; sensitiveHidden = false; deferredLock = null; lastInteraction = System.currentTimeMillis()
                    pendingUnlock = null
                    securityStatus = localized(R.string.rec_unlocked_once)
                } else {
                    clearSensitiveMemory()
                    val rows = withContext(Dispatchers.IO) { repository.list() }; entries.clear(); entries.addAll(rows)
                    active = record?.let { r -> rows.firstOrNull { it.id == r.id } }
                    passwordConfigured = withContext(Dispatchers.IO) { secure.hasPassword() }
                    passwordHint = withContext(Dispatchers.IO) { secure.passwordHint() }
                    legacyCount = withContext(Dispatchers.IO) { LocalImages(app).legacyNames().size }
                    securityStatus = when (action) { "setup" -> localized(R.string.rec_password_set); "encrypt" -> localized(R.string.rec_encrypted); "change" -> localized(R.string.rec_password_changed); else -> localized(R.string.rec_decrypted) }
                }
            } catch (e: PasswordGroupMismatchException) {
                clearSensitiveMemory()
                runCatching { withContext(Dispatchers.IO) { repository.list() } }.getOrNull()?.let { rows -> entries.clear(); entries.addAll(rows); active = record?.let { r -> rows.firstOrNull { it.id == r.id } } }
                securityStatus = e.message
            } catch (_: Exception) {
                clearSensitiveMemory()
                runCatching { withContext(Dispatchers.IO) { repository.list() } }.getOrNull()?.let { rows -> entries.clear(); entries.addAll(rows); active = record?.let { r -> rows.firstOrNull { it.id == r.id } } }
                securityStatus = localized(R.string.rec_security_failed)
            }
            finally { pendingUnlock?.close(); password.fill('\u0000'); confirmation.fill('\u0000'); securityBusy = false; busy = false; runDeferredLockIfReady() }
        }
    }
    private fun clearSensitiveMemory() {
        sensitiveHidden = false
        deferredLock = null
        sessionPassword?.fill('\u0000'); sessionPassword = null; unlocked = false
        unlockedImages.values.forEach { it.fill(0) }; unlockedImages.clear()
        titleState = ""; draftBlocks = listOf(DocumentBlock.Text()); draftValues.clear(); focusedTextId = null; focusRequestId = null
        if (active?.locked == true) active = active!!.copy(title = "", body = "", blocks = emptyList())
        for (index in entries.indices) {
            if (entries[index].locked) entries[index] = entries[index].copy(title = "", body = "", blocks = emptyList())
        }
        checklistController.clearUi()
    }
    fun lockSensitive(afterLock: () -> Unit = {}) {
        if (!unlocked) return
        if (busy || securityBusy) {
            // Hide the plaintext now; keep the session alive only for the already-running operation.
            sensitiveHidden = true
            deferredLock = afterLock
            return
        }
        val record = active ?: return
        val password = sessionPassword?.copyOf()
        val snapshot = if (page == Page.EDIT) record.copy(title = draftTitle, body = draftBody, blocks = draftBlocks.toList()) else record
        val bytes = unlockedImages.mapValues { it.value.copyOf() }
        val dirty = page == Page.EDIT && localVersion != committedVersion
        debounce?.cancel()
        if (!checklistController.hasPending()) {
            // Preserve the existing immediate-lock behavior when no checklist request is pending.
            busy = true; securityBusy = true
            clearSensitiveMemory(); editorToken++
            active = entries.firstOrNull { it.id == record.id } ?: record.copy(title = "", body = "", blocks = emptyList())
            if (page == Page.EDIT) page = Page.READ
            securityStatus = localized(R.string.rec_locked)
            afterLock()
            if (dirty && password != null) {
                viewModelScope.launch {
                    try {
                        val saved = writes.withLock { withContext(Dispatchers.IO + NonCancellable) {
                            val latest = repository.get(snapshot.id) ?: error("记录不存在")
                            check(latest.revision == snapshot.revision || latest.revision == ownSavedRevisions[snapshot.id]) { "记录在锁定前被其他操作修改" }
                            secure.saveUnlocked(snapshot.copy(revision = latest.revision), snapshot.title, snapshot.blocks, bytes, password)
                        } }
                        if (active?.id == saved.id && !unlocked) active = saved
                        val i = entries.indexOfFirst { it.id == saved.id }; if (i >= 0) entries[i] = saved
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        securityStatus = localized(R.string.rec_locked_unsaved)
                    } finally {
                        password.fill('\u0000'); bytes.values.forEach { it.fill(0) }
                        busy = false; securityBusy = false
                        runDeferredLockIfReady()
                        runPendingOpenIfReady()
                    }
                }
            } else {
                password?.fill('\u0000'); bytes.values.forEach { it.fill(0) }
                busy = false; securityBusy = false
                runDeferredLockIfReady()
                runPendingOpenIfReady()
            }
            return
        }
        checklistQueueDraining = true
        hideSensitiveView()
        securityBusy = true; busy = true
        securityStatus = localized(R.string.rec_locking)
        viewModelScope.launch {
            var warning: String? = null
            var flushResult: FlushResult? = null
            try {
                // The UI is already hidden; finish accepted writes before clearing the session.
                flushResult = checklistController.flush()
                if (dirty && password != null) {
                    try {
                        writes.withLock { withContext(Dispatchers.IO + NonCancellable) {
                            val latest = repository.get(snapshot.id) ?: error("记录不存在")
                            check(latest.revision == snapshot.revision || latest.revision == ownSavedRevisions[snapshot.id]) { "记录在锁定前被其他操作修改" }
                            secure.saveUnlocked(snapshot.copy(revision = latest.revision), snapshot.title, snapshot.blocks, bytes, password)
                        } }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        warning = localized(R.string.rec_locked_unsaved)
                    }
                }
                clearSensitiveMemory()
                editorToken++
                active = entries.firstOrNull { it.id == record.id } ?: record.copy(title = "", body = "", blocks = emptyList())
                if (page == Page.EDIT) page = Page.READ
                securityStatus = when (flushResult) {
                    FlushResult.FAILED -> localized(R.string.rec_locked_checklist_failed)
                    FlushResult.TIMED_OUT -> localized(R.string.rec_locked_checklist_timeout)
                    FlushResult.CANCELLED -> localized(R.string.rec_locked_checklist_cancelled)
                    FlushResult.COMPLETED -> warning ?: localized(R.string.rec_locked)
                    null -> warning ?: localized(R.string.rec_locked)
                }
                afterLock()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                securityStatus = localized(R.string.rec_lock_failed)
            } finally {
                checklistQueueDraining = false
                password?.fill('\u0000')
                bytes.values.forEach { it.fill(0) }
                securityBusy = false; busy = false
                runDeferredLockIfReady()
                runPendingOpenIfReady()
            }
        }
    }
    override fun onCleared() {
        checklistController.close()
        clearSensitiveMemory()
        if (closeDatabaseOnClear) CoroutineScope(Dispatchers.IO).launch { writes.withLock { repository.db.close() } }
    }
    companion object {
        const val DATABASE_NAME = JianjiDatabase.NAME
        fun factory(context: Context) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val app = context.applicationContext
                val db = JianjiDatabase.open(app)
                @Suppress("UNCHECKED_CAST")
                return RecordState(app, RecordRepository(db) { LocalImages(app).file(it) }, closeDatabaseOnClear = true) as T
            }
        }
    }
}
