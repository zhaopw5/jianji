package com.zpw.jianji.prototype

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import java.time.Clock
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import android.content.Context
import android.net.Uri
import com.zpw.jianji.core.images.LocalImages

enum class Section { DIARY, QUICKNOTE }
enum class Page { HOME, READ, EDIT, AI, AI_CONFIG, AI_HISTORY, SETTINGS, DATA, PRIVACY }
enum class ConversionResult { SUCCESS, CONFLICT, LOCKED, FUTURE_DATE, NOT_A_NOTE, TOO_MANY_IMAGES }

// These are deliberately memory-only samples, not database entities or encrypted payloads.
data class PreviewEntry(
    val id: String,
    val date: LocalDate?,
    val title: String = "",
    val body: String = "",
    val locked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val blocks: List<DocumentBlock> = emptyList()
) {
    fun document(): List<DocumentBlock> = blocks.ifEmpty { listOf(DocumentBlock.Text(body, id + "-body")) }
}

class PrototypeState(private val clock: Clock = Clock.systemDefaultZone()) : ViewModel() {
    var today by mutableStateOf(LocalDate.now(clock))
        private set
    var section by mutableStateOf(Section.QUICKNOTE)
    var page by mutableStateOf(Page.HOME)
    var month by mutableStateOf(YearMonth.from(today))
    val entries = mutableStateListOf(
        PreviewEntry(today.toString(), today, "把日子过得慢一点", "今天把手机放在一旁，认真喝完了一杯茶。\n\n窗外的树影一点点挪动，才发现，平常的一天也有许多值得记住的小事。\n\n不必每一天都有答案，先把此刻写下来。"),
        PreviewEntry(today.minusDays(1).toString(), today.minusDays(1), locked = true),
        PreviewEntry(today.minusDays(2).toString(), today.minusDays(2), "散步的时候", "傍晚和朋友沿着河边走了很久。风有些凉，聊起了最近读过的书。"),
        PreviewEntry("sample-note-1", null, "一个小小的想法", "下次读论文时，先用自己的话写出它试图回答的问题。", createdAt = 2000),
        PreviewEntry("sample-note-2", null, body = "路过的那家旧书店，周末想再去坐一会儿。", createdAt = 1000)
    )
    var active by mutableStateOf<PreviewEntry?>(null)
    var draftTitle by mutableStateOf("")
    var draftBlocks by mutableStateOf<List<DocumentBlock>>(listOf(DocumentBlock.Text()))
        private set
    var draftBody: String
        get() = draftBlocks.plainText()
        set(value) { draftBlocks = listOf(DocumentBlock.Text(value)); draftValues.clear() }
    val draftValues = mutableStateMapOf<String, TextFieldValue>()
    var focusedTextId by mutableStateOf<String?>(null)
    var focusRequestId by mutableStateOf<String?>(null)
    var imageBusy by mutableStateOf(false)
        private set
    var imageStatus by mutableStateOf<String?>(null)
    private var imageJob: Job? = null
    private var imageGeneration = 0
    private var editorToken = 0
    private var returnToRead = false

    fun open(entry: PreviewEntry) { active = entry; page = Page.READ }
    fun newEntry() {
        refreshToday()
        newEntry(if (section == Section.DIARY) today else null)
    }
    fun refreshToday() { today = LocalDate.now(clock) }
    fun newEntry(date: LocalDate?) {
        val existing = if (date != null) entries.firstOrNull { it.date == date } else null
        if (existing?.locked == true) { open(existing); return }
        active = existing ?: PreviewEntry(date?.toString() ?: UUID.randomUUID().toString(), date)
        draftTitle = active!!.title
        beginDraft(active!!)
        returnToRead = false
        page = Page.EDIT
    }
    fun edit() {
        val entry = active ?: return
        if (entry.locked) return
        draftTitle = entry.title; beginDraft(entry)
        returnToRead = true; page = Page.EDIT
    }
    fun finishEditing() {
        if (imageBusy) { imageStatus = "图片正在导入，请稍候；也可以取消导入。"; return }
        val entry = active ?: return
        val index = entries.indexOfFirst { it.id == entry.id }
        if (index >= 0 || draftTitle.isNotBlank() || draftBody.isNotBlank() || draftBlocks.pictureCount() > 0) {
            val updated = entry.copy(title = draftTitle, body = draftBody, blocks = draftBlocks.toList())
            if (index >= 0) entries[index] = updated else entries.add(updated)
            active = updated
            if (!returnToRead && updated.date != null) month = YearMonth.from(updated.date)
        }
        page = if (returnToRead) Page.READ else Page.HOME
    }
    fun deleteActive() {
        entries.removeAll { it.id == active?.id }
        active = null; page = Page.HOME
    }
    fun convertNoteToDiary(date: LocalDate, append: Boolean = false): ConversionResult {
        val note = entries.firstOrNull { it.id == active?.id && it.date == null && !it.locked }
            ?: return ConversionResult.NOT_A_NOTE
        refreshToday()
        if (date > today) return ConversionResult.FUTURE_DATE
        val existing = entries.firstOrNull { it.date == date }
        if (existing?.locked == true) return ConversionResult.LOCKED
        if (existing != null && !append) return ConversionResult.CONFLICT
        if (note.document().pictureCount() + (existing?.document()?.pictureCount() ?: 0) > 12) return ConversionResult.TOO_MANY_IMAGES
        val target = if (existing == null) note.copy(id = date.toString(), date = date) else {
            val addition = listOf(note.title, note.body).filter { it.isNotEmpty() }.joinToString("\n\n")
            val merged = existing.document() + (if (note.title.isNotEmpty()) listOf(DocumentBlock.Text(note.title)) else emptyList()) + note.document()
            existing.copy(body = listOf(existing.body, addition).filter { it.isNotEmpty() }.joinToString("\n\n"), blocks = merged)
        }
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            entries.removeAll { it.id == note.id || it.id == existing?.id }
            entries.add(target)
            active = target
            section = Section.DIARY
            month = YearMonth.from(date)
            page = Page.READ
        }
        return ConversionResult.SUCCESS
    }
    private fun beginDraft(entry: PreviewEntry) {
        editorToken++
        draftBlocks = entry.document()
        draftValues.clear()
        focusedTextId = draftBlocks.filterIsInstance<DocumentBlock.Text>().lastOrNull()?.id
        focusRequestId = focusedTextId
        imageStatus = null
    }
    fun updateText(id: String, value: TextFieldValue) {
        draftValues[id] = value
        draftBlocks = draftBlocks.map { if (it is DocumentBlock.Text && it.id == id) it.copy(text = value.text) else it }
    }
    fun addPicture(fileName: String, textId: String, offset: Int) {
        require(draftBlocks.pictureCount() < 12) { "每条记录最多插入 12 张图片。" }
        draftBlocks = insertPicture(draftBlocks, textId, offset, fileName)
        val left = draftBlocks.first { it.id == textId } as DocumentBlock.Text
        draftValues[textId] = TextFieldValue(left.text, TextRange(left.text.length))
        focusedTextId = draftBlocks[draftBlocks.indexOf(left) + 2].id
        focusRequestId = focusedTextId
    }
    fun removeDraftPicture(id: String) {
        draftBlocks = removePicture(draftBlocks, id)
        draftValues.keys.toList().forEach { key ->
            val text = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == key }
            if (text == null) draftValues.remove(key)
            else if (draftValues[key]?.text != text.text) draftValues[key] = TextFieldValue(text.text, TextRange(text.text.length))
        }
    }
    fun importPicture(context: Context, uri: Uri?) {
        if (uri == null || page != Page.EDIT || imageBusy) return
        if (draftBlocks.pictureCount() >= 12) { imageStatus = "每条记录最多插入 12 张图片。"; return }
        val text = draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.id == focusedTextId }
            ?: draftBlocks.filterIsInstance<DocumentBlock.Text>().last()
        val offset = draftValues[text.id]?.selection?.max ?: text.text.length
        val token = editorToken
        val generation = ++imageGeneration
        imageBusy = true; imageStatus = null
        imageJob = viewModelScope.launch {
            var store: LocalImages? = null
            var imported: String? = null
            try {
                withContext(Dispatchers.IO) {
                    val importContext = currentCoroutineContext()
                    store = LocalImages(context.applicationContext)
                    imported = store!!.importImage(uri) { importContext.ensureActive() }
                }
                if (page != Page.EDIT || token != editorToken) return@launch
                addPicture(imported!!, text.id, offset)
                imported = null
                imageStatus = "图片已插入，图文内容仅本次运行保留。"
            } catch (_: CancellationException) { }
            catch (_: Exception) { if (generation == imageGeneration) imageStatus = "图片未能导入：请选择有效图片，单张不超过 20MB。" }
            finally {
                withContext(NonCancellable + Dispatchers.IO) { imported?.let { runCatching { store?.delete(it) } } }
                if (generation == imageGeneration) imageBusy = false
            }
        }
    }
    fun cancelImageImport() { imageJob?.cancel(); imageStatus = "已请求取消，正在清理导入图片…" }
    fun back() {
        when (page) {
            Page.EDIT -> finishEditing()
            Page.AI_CONFIG, Page.AI_HISTORY -> page = Page.AI
            Page.DATA, Page.PRIVACY -> page = Page.SETTINGS
            else -> page = Page.HOME
        }
    }
}
