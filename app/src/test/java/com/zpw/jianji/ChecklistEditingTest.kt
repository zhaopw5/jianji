package com.zpw.jianji

import android.content.Context
import android.os.Looper
import android.graphics.Bitmap
import androidx.room.Room
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference
import com.zpw.jianji.core.images.LocalImages
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.prototype.TextBlockStyle
import com.zpw.jianji.prototype.TextSpan
import com.zpw.jianji.prototype.displayTextForRead
import com.zpw.jianji.prototype.isDivider
import com.zpw.jianji.prototype.normalizedOrderedParagraphs
import com.zpw.jianji.prototype.orderedNumberAt
import com.zpw.jianji.prototype.progress
import com.zpw.jianji.prototype.organizeSourceText
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ChecklistEditingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { LocalImages(context).file(it) }
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 30_000_000_000
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            if (System.nanoTime() > deadline) fail("等待待办编辑保存超时")
            Thread.sleep(10)
        }
    }

    @Test fun aiSnapshotRejectsDraftChangeAndStaleRevision() = runBlocking {
        val name = "checklist-ai-stale-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(DocumentBlock.Text("原文内容"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val draft = state.prepareAiOrganize()!!
            state.updateText(state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().id, TextFieldValue("用户修改后"))
            val checklist = DocumentBlock.Checklist(groups = listOf(ChecklistGroup("g", "工作", listOf(ChecklistItem("i", "任务")))))
            assertFalse(state.applyOrganizedChecklist(draft.entryId, draft.revision, draft.localVersion, "旧结果", checklist, draft.sourceText, ""))
            assertEquals("用户修改后", state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().text)
            assertFalse(state.applyOrganizedChecklist(draft.entryId, draft.revision + 1, draft.localVersion, "旧结果", checklist, draft.sourceText, ""))
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun paragraphStyleSplitsOnlyCurrentParagraphAndPreservesSelection() = runBlocking {
        val name = "paragraph-style-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val original = "第一段\n第二段\n第三段"
        val saved = repository.save(PreviewEntry("paragraphs", null, blocks = listOf(
            DocumentBlock.Text(original, spans = listOf(TextSpan(0, 3, bold = true)))
        )), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val id = state.active!!.document().filterIsInstance<DocumentBlock.Text>().single().id
            state.draftValues[id] = TextFieldValue(original, TextRange(6, 7))
            state.applyParagraphStyle(TextBlockStyle.HEADING)
            val blocks = state.draftBlocks.filterIsInstance<DocumentBlock.Text>()
            assertEquals(listOf("第一段\n", "第二段", "\n第三段"), blocks.map { it.text })
            assertEquals(listOf(TextBlockStyle.NORMAL, TextBlockStyle.HEADING, TextBlockStyle.NORMAL), blocks.map { it.style })
            assertEquals(original, blocks.joinToString("") { it.text })
            assertEquals(TextRange(2, 3), state.draftValues[blocks[1].id]?.selection)
            assertTrue(blocks[1].spans.isNotEmpty() || blocks[1].text.isNotBlank())
            assertTrue(state.persistNow())
            val stored = repository.get("paragraphs")!!.document().filterIsInstance<DocumentBlock.Text>()
            assertEquals(TextBlockStyle.HEADING, stored[1].style)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun typingHighlightAppliesUntilToggledOff() = runBlocking {
        val name = "typing-format-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("typing", null, blocks = listOf(DocumentBlock.Text(""))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val id = state.active!!.document().filterIsInstance<DocumentBlock.Text>().single().id
            state.draftValues[id] = TextFieldValue("", TextRange(0))
            state.toggleTextSpan(false)
            state.updateText(id, TextFieldValue("高", TextRange(1)))
            val highlighted = state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single()
            assertTrue(highlighted.spans.any { it.start == 0 && it.end == 1 && it.highlight })
            state.toggleTextSpan(false)
            state.updateText(id, TextFieldValue("高亮", TextRange(2)))
            val plain = state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single()
            assertFalse(plain.spans.any { it.start == 1 && it.end == 2 && (it.bold || it.highlight) })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun typingBoldAppliesToInsertedText() = runBlocking {
        val name = "typing-bold-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("typing-bold", null, blocks = listOf(DocumentBlock.Text(""))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val id = state.active!!.document().filterIsInstance<DocumentBlock.Text>().single().id
            state.draftValues[id] = TextFieldValue("", TextRange(0))
            state.toggleTextSpan(true)
            state.updateText(id, TextFieldValue("粗", TextRange(1)))
            assertTrue(state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().spans.any { it.bold && it.start == 0 && it.end == 1 })
            state.toggleTextSpan(true)
            state.updateText(id, TextFieldValue("粗体", TextRange(2)))
            assertFalse(state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().spans.any { it.start == 1 && it.end == 2 && it.bold })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun textColorAppliesToTypingAndSelection() = runBlocking {
        val name = "typing-color-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("typing-color", null, blocks = listOf(DocumentBlock.Text(""))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val id = state.active!!.document().filterIsInstance<DocumentBlock.Text>().single().id
            state.draftValues[id] = TextFieldValue("", TextRange(0))
            state.toggleTextColor("#C0392B")
            state.updateText(id, TextFieldValue("红", TextRange(1)))
            assertEquals("#C0392B", state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().spans.single { it.start == 0 }.color)
            state.toggleTextColor(null)
            state.toggleTextColor("#2F6F9F")
            state.draftValues[id] = TextFieldValue("红色", TextRange(0, 2))
            state.toggleTextColor("#2F6F9F")
            assertEquals("#2F6F9F", state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().spans.single().color)
            state.toggleTextColor(null)
            assertTrue(state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().spans.none { it.color != null })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun dividerCanBeInsertedAndRemoved() = runBlocking {
        val name = "divider-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("divider", null, blocks = listOf(DocumentBlock.Text("正文"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            state.addDivider()
            val divider = state.draftBlocks.filterIsInstance<DocumentBlock.Text>().firstOrNull { it.isDivider() }
            assertNotNull(divider)
            state.removeDraftBlock(divider!!.id)
            assertTrue(state.draftBlocks.filterIsInstance<DocumentBlock.Text>().none { it.isDivider() })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun legacyMultilineOrderedBlocksReadAsConsecutiveNumbers() {
        val legacy = listOf(
            DocumentBlock.Text("甲\n乙\n丙", style = TextBlockStyle.ORDERED),
            DocumentBlock.Text("丁", style = TextBlockStyle.ORDERED)
        ).normalizedOrderedParagraphs()
        assertEquals(listOf("甲\n", "乙\n", "丙", "丁"), legacy.filterIsInstance<DocumentBlock.Text>().map { it.text })
        assertEquals(listOf(1, 2, 3, 4), legacy.indices.map { orderedNumberAt(legacy, it) })
        val withBlank = listOf(DocumentBlock.Text("一\n\n二", style = TextBlockStyle.ORDERED)).normalizedOrderedParagraphs()
        assertEquals(listOf(1, null, 2), withBlank.indices.map { orderedNumberAt(withBlank, it) })
        val blankHeading = listOf(
            DocumentBlock.Text("一", style = TextBlockStyle.ORDERED),
            DocumentBlock.Text(" ", style = TextBlockStyle.HEADING),
            DocumentBlock.Text("二", style = TextBlockStyle.ORDERED)
        )
        assertEquals(listOf(1, null, 1), blankHeading.indices.map { orderedNumberAt(blankHeading, it) })
        val blankQuote = listOf(
            DocumentBlock.Text("一", style = TextBlockStyle.ORDERED),
            DocumentBlock.Text(" ", style = TextBlockStyle.QUOTE),
            DocumentBlock.Text("二", style = TextBlockStyle.ORDERED)
        )
        assertEquals(listOf(1, null, 1), blankQuote.indices.map { orderedNumberAt(blankQuote, it) })
        val interrupted = listOf(
            DocumentBlock.Text("一", style = TextBlockStyle.ORDERED),
            DocumentBlock.Text("普通", style = TextBlockStyle.NORMAL),
            DocumentBlock.Text("二", style = TextBlockStyle.ORDERED)
        )
        assertEquals(listOf(1, null, 1), interrupted.indices.map { orderedNumberAt(interrupted, it) })
    }

    @Test fun orderedReadTextNumbersConsecutiveParagraphBlocks() {
        val first = DocumentBlock.Text("一", style = TextBlockStyle.ORDERED)
        val second = DocumentBlock.Text("二", style = TextBlockStyle.ORDERED)
        assertEquals("1. 一", first.displayTextForRead(1))
        assertEquals("2. 二", second.displayTextForRead(2))
    }

    @Test fun multiParagraphSelectionCreatesOneOrderedBlockPerParagraph() = runBlocking {
        val name = "paragraph-ordered-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("ordered", null, blocks = listOf(DocumentBlock.Text("一\n二\n三"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val id = state.active!!.document().filterIsInstance<DocumentBlock.Text>().single().id
            state.draftValues[id] = TextFieldValue("一\n二\n三", TextRange(0, 5))
            state.applyParagraphStyle(TextBlockStyle.ORDERED)
            val blocks = state.draftBlocks.filterIsInstance<DocumentBlock.Text>()
            assertEquals(listOf("一\n", "二\n", "三"), blocks.map { it.text })
            assertTrue(blocks.all { it.style == TextBlockStyle.ORDERED })
            assertEquals("1. 一\n", blocks[0].displayTextForRead(1))
            assertEquals("2. 二\n", blocks[1].displayTextForRead(2))
            assertEquals("3. 三", blocks[2].displayTextForRead(3))
            assertEquals(TextRange(0, 2), state.draftValues[blocks[0].id]?.selection)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun pressingOrderedAgainRemovesNumberingFromFocusedParagraph() = runBlocking {
        val name = "paragraph-toggle-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("toggle", null, blocks = listOf(DocumentBlock.Text("一\n二"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val id = state.active!!.document().filterIsInstance<DocumentBlock.Text>().single().id
            state.draftValues[id] = TextFieldValue("一\n二", TextRange(0, 3))
            state.applyParagraphStyle(TextBlockStyle.ORDERED)
            assertEquals(listOf(TextBlockStyle.ORDERED, TextBlockStyle.ORDERED), state.draftBlocks.filterIsInstance<DocumentBlock.Text>().map { it.style })
            state.applyParagraphStyle(TextBlockStyle.ORDERED)
            val blocks = state.draftBlocks.filterIsInstance<DocumentBlock.Text>()
            assertEquals(TextBlockStyle.NORMAL, blocks.first().style)
            assertEquals(TextBlockStyle.ORDERED, blocks.last().style)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun selectionEndingAtNextParagraphDoesNotFormatNextParagraph() = runBlocking {
        val name = "paragraph-boundary-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("boundary", null, blocks = listOf(DocumentBlock.Text("一\n二"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val id = state.active!!.document().filterIsInstance<DocumentBlock.Text>().single().id
            // End immediately after the newline: this has already reached paragraph 2.
            state.draftValues[id] = TextFieldValue("一\n二", TextRange(0, 2))
            state.applyParagraphStyle(TextBlockStyle.HEADING)
            val blocks = state.draftBlocks.filterIsInstance<DocumentBlock.Text>()
            assertEquals(listOf("一", "\n二"), blocks.map { it.text })
            assertEquals(TextBlockStyle.HEADING, blocks[0].style)
            assertEquals(TextBlockStyle.NORMAL, blocks[1].style)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun orderedBlocksAreNormalizedOnReopen() = runBlocking {
        val name = "paragraph-reopen-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("reopen", null, blocks = listOf(
            DocumentBlock.Text("甲\n乙\n丙", style = TextBlockStyle.ORDERED)
        )), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val blocks = state.draftBlocks.filterIsInstance<DocumentBlock.Text>()
            assertEquals(listOf("甲\n", "乙\n", "丙"), blocks.map { it.text })
            assertEquals(listOf(TextBlockStyle.ORDERED, TextBlockStyle.ORDERED, TextBlockStyle.ORDERED), blocks.map { it.style })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun editPlacesCursorAtLastTextAndExposesDatabasePath() = runBlocking {
        val name = "checklist-cursor-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(
            DocumentBlock.Text("第一段"),
            DocumentBlock.Text("最后一段")
        )), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val last = state.draftBlocks.filterIsInstance<DocumentBlock.Text>().last()
            assertEquals(last.id, state.focusedTextId)
            assertEquals(last.text.length, state.draftValues[last.id]?.selection?.end)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun aiSnapshotFreezesEditingWhileSaving() = runBlocking {
        val name = "checklist-ai-freeze-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(DocumentBlock.Text("原文内容"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val textId = state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().id
            state.updateText(textId, TextFieldValue("已修改但未保存"))
            val draftRef = AtomicReference<com.zpw.jianji.core.ai.AiOrganizeDraft?>()
            val job = launch(start = CoroutineStart.UNDISPATCHED) { draftRef.set(state.prepareAiOrganize()) }
            assertTrue("准备 AI 快照期间必须冻结编辑", state.busy)
            state.updateText(textId, TextFieldValue("保存中修改"))
            assertEquals("已修改但未保存", state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().text)
            job.join()
            val draft = draftRef.get()
            assertNotNull(draft)
            assertEquals("已修改但未保存", draft!!.sourceText)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun aiSnapshotSourceFiltersBlankTextAndIgnoresPicturePositions() = runBlocking {
        val name = "checklist-ai-source-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val images = LocalImages(context)
        val imageName = UUID.randomUUID().toString() + ".png"
        Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).also { bitmap ->
            images.file(imageName).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        val blocks = listOf(
            DocumentBlock.Picture(imageName),
            DocumentBlock.Text(""),
            DocumentBlock.Text("第一段"),
            DocumentBlock.Picture(imageName),
            DocumentBlock.Text("   "),
            DocumentBlock.Text("第二段"),
            DocumentBlock.Picture(imageName)
        )
        val saved = repository.save(PreviewEntry("todo", null, blocks = blocks), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved); state.edit()
            val draft = state.prepareAiOrganize()!!
            assertEquals("第一段\n\n第二段", draft.sourceText)
            assertEquals("第一段\n\n第二段", state.draftBlocks.organizeSourceText())
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun aiPreviewSavePersistsSourceGroupsAndSupplement() = runBlocking {
        val name = "checklist-ai-save-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(DocumentBlock.Text("原文内容"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved)
            state.edit()
            val draft = state.prepareAiOrganize()!!
            val checklist = DocumentBlock.Checklist(
                id = "ai-checklist",
                groups = listOf(ChecklistGroup("ai-group", "工作", listOf(ChecklistItem("ai-item", "写报告")))),
                sourceText = null
            )
            assertTrue(state.applyOrganizedChecklist(
                entryId = draft.entryId,
                expectedRevision = draft.revision,
                expectedLocalVersion = draft.localVersion,
                title = "整理结果",
                checklist = checklist,
                sourceText = draft.sourceText,
                supplement = "参考思路\n- 先查文献"
            ))
            val stored = repository.get("todo")!!.document()
            val storedChecklist = stored.filterIsInstance<DocumentBlock.Checklist>().single()
            assertEquals("原文内容", storedChecklist.sourceText)
            assertEquals("整理结果", repository.get("todo")!!.title)
            assertEquals("写报告", storedChecklist.groups.single().items.single().text)
            assertFalse(storedChecklist.groups.single().items.single().completed)
            assertTrue(stored.filterIsInstance<DocumentBlock.Text>().any { it.text.contains("先查文献") })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun failedOrganizedSaveRestoresOriginalDraft() = runBlocking {
        val name = "checklist-ai-failure-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(DocumentBlock.Text("原文内容"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved)
            state.edit()
            val draft = state.prepareAiOrganize()!!
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_ai_save BEFORE UPDATE ON RecordEntity BEGIN SELECT RAISE(ABORT, 'injected'); END"
            )
            val checklist = DocumentBlock.Checklist(groups = listOf(ChecklistGroup("g", "工作", listOf(ChecklistItem("i", "任务")))))
            assertFalse(state.applyOrganizedChecklist(
                entryId = draft.entryId,
                expectedRevision = draft.revision,
                expectedLocalVersion = draft.localVersion,
                title = "不应保存",
                checklist = checklist,
                sourceText = draft.sourceText,
                supplement = ""
            ))
            assertEquals("原文内容", state.draftBlocks.filterIsInstance<DocumentBlock.Text>().single().text)
            assertTrue(state.draftBlocks.none { it is DocumentBlock.Checklist })
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_ai_save")
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun newChecklistStaysBlankAndCrudPersistsInOrder() = runBlocking {
        val name = "checklist-edit-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.newChecklist()
            val id = state.active!!.id
            var block = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().single()
            val groupId = block.groups.single().id
            assertTrue("新建清单默认没有事项", block.groups.single().items.isEmpty())
            assertNull("空白新清单不能落库", repository.get(id))
            assertEquals(0 to 0, block.progress())

            state.addChecklistItem(block.id, groupId)
            block = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().single()
            val firstItem = block.groups.single().items.single().id
            state.draftTitle = "本周采购"
            state.renameChecklistGroup(block.id, groupId, "生活")
            state.updateChecklistItemText(block.id, firstItem, "牛奶")
            state.updateChecklistItemNote(block.id, firstItem, "低脂")
            state.addChecklistItem(block.id, groupId)
            block = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().single()
            val secondItem = block.groups.single().items.last().id
            state.updateChecklistItemText(block.id, secondItem, "面包")
            assertTrue(state.persistNow())

            val saved = repository.get(id)!!
            assertEquals("本周采购", saved.title)
            val savedChecklist = saved.document().filterIsInstance<DocumentBlock.Checklist>().single()
            assertEquals("生活", savedChecklist.groups.single().title)
            assertEquals(listOf("牛奶", "面包"), savedChecklist.groups.single().items.map { it.text })
            assertEquals("低脂", savedChecklist.groups.single().items.first().note)

            state.removeChecklistItem(block.id, firstItem)
            state.addChecklistGroup(block.id)
            block = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().single()
            val newGroup = block.groups.last()
            assertEquals(2, block.groups.size)
            state.addChecklistItem(block.id, newGroup.id)
            state.renameChecklistGroup(block.id, newGroup.id, "工作")
            block = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().single()
            state.updateChecklistItemText(block.id, block.groups.last().items.single().id, "写报告")
            state.persistNow()
            val after = repository.get(id)!!.document().filterIsInstance<DocumentBlock.Checklist>().single()
            assertEquals(listOf("面包"), after.groups.first().items.map { it.text })
            assertEquals("工作", after.groups.last().title)
            assertEquals("写报告", after.groups.last().items.single().text)

            state.removeChecklistGroup(block.id, newGroup.id)
            state.persistNow()
            assertEquals(1, repository.get(id)!!.document().filterIsInstance<DocumentBlock.Checklist>()
                .single().groups.size)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun failedEditorSaveKeepsDraftAndReportsError() = runBlocking {
        val name = "checklist-edit-failure-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val original = DocumentBlock.Checklist(
            groups = listOf(ChecklistGroup("group", "工作", listOf(ChecklistItem("item", "旧事项"))))
        )
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(original)), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved)
            state.edit()
            val block = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().single()
            val itemId = block.groups.single().items.single().id
            state.updateChecklistItemText(block.id, itemId, "未保存的新文字")
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_checklist_edit BEFORE UPDATE ON RecordEntity BEGIN SELECT RAISE(ABORT, 'injected'); END"
            )
            assertFalse(state.persistNow())
            assertTrue(state.saveError != null)
            assertEquals("未保存的新文字", state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>()
                .single().groups.single().items.single().text)
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_checklist_edit")
        } finally {
            state.lastError = null
            db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun encryptedChecklistEditingUsesSecureSaveAndKeepsSource() = runBlocking {
        val name = "checklist-edit-encrypted-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val password = "checklist-password-123".toCharArray()
        val secure = SecureRecords(context, repository)
        val state = RecordState(context, repository)
        try {
            secure.setup(password)
            val source = "原始会议记录"
            val original = DocumentBlock.Checklist(
                groups = listOf(ChecklistGroup("group", "工作", listOf(ChecklistItem("item", "旧事项")))),
                sourceText = source
            )
            val saved = repository.save(PreviewEntry("encrypted-todo", null, blocks = listOf(original)), 0)
            val sealed = secure.encrypt(saved, password)
            await { state.ready }
            state.open(sealed)
            state.securityAction("unlock", password.copyOf())
            await { state.unlocked && !state.securityBusy }
            state.edit()
            val block = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().single()
            val itemId = block.groups.single().items.single().id
            state.updateChecklistItemText(block.id, itemId, "新事项")
            state.updateChecklistItemNote(block.id, itemId, "加密备注")
            state.persistNow()
            state.lockSensitive()
            await { !state.unlocked && !state.securityBusy }

            val locked = repository.get("encrypted-todo")!!
            assertTrue(locked.locked)
            assertTrue(locked.blocks.isEmpty())
            secure.unlock(locked, password).use { unlocked ->
                val checklist = unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>().single()
                assertEquals(source, checklist.sourceText)
                assertEquals("新事项", checklist.groups.single().items.single().text)
                assertEquals("加密备注", checklist.groups.single().items.single().note)
            }
        } finally {
            password.fill('\u0000'); db.close(); context.deleteDatabase(name)
        }
    }
}
