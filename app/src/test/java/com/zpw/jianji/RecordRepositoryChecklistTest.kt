package com.zpw.jianji

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.checklist.ChecklistCodec
import com.zpw.jianji.core.database.BlockEntity
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.database.RecordEntity
import com.zpw.jianji.core.repository.RecordConflictException
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.repository.RecordStorageException
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordRepositoryChecklistTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { File(context.cacheDir, it) }
    private fun sample(id: String = "block-1") = DocumentBlock.Checklist(
        id = id,
        sourceText = "原始语音",
        groups = listOf(
            ChecklistGroup("group-1", "购物", listOf(
                ChecklistItem("item-1", "牛奶", completed = false, note = "低脂"),
                ChecklistItem("item-2", "面包", completed = true)
            )),
            ChecklistGroup("group-2", "工作", listOf(ChecklistItem("item-3", "写日报")))
        )
    )

    @Test fun checklistPersistsLoadsUpdatesTogglesAndReorders() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repo = repo(db)
        try {
            val saved = repo.save(PreviewEntry("todo", null, title = "购物", blocks = listOf(DocumentBlock.Text("说明"), sample())), 0)
            assertEquals(1, saved.revision)
            val read = repo.get("todo")!!
            assertEquals(listOf("说明"), read.document().filterIsInstance<DocumentBlock.Text>().map { it.text })
            assertEquals(sample(), read.document().filterIsInstance<DocumentBlock.Checklist>().single())
            assertTrue(read.body.contains("购物"))
            assertTrue(read.body.contains("[ ] 牛奶（低脂）"))
            assertTrue(read.body.contains("[x] 面包"))
            assertTrue(read.body.contains("原始内容：原始语音"))

            val original = read.document().filterIsInstance<DocumentBlock.Checklist>().single()
            val edited = original.copy(groups = original.groups.map { group ->
                group.copy(items = group.items.map { item ->
                    if (item.id == "item-1") item.copy(text = "低脂牛奶", completed = true) else item
                })
            })
            val editedEntry = read.copy(blocks = listOf(read.document().first { it is DocumentBlock.Text }, edited))
            val savedAgain = repo.save(editedEntry, read.revision)
            assertEquals(2, savedAgain.revision)
            val reread = repo.get("todo")!!
            val editedItem = reread.document().filterIsInstance<DocumentBlock.Checklist>().single()
                .groups.first { it.id == "group-1" }.items.first { it.id == "item-1" }
            assertEquals("低脂牛奶", editedItem.text)
            assertTrue(editedItem.completed)

            val reordered = edited.copy(groups = edited.groups.reversed().map { group -> group.copy(items = group.items.reversed()) })
            repo.save(reread.copy(blocks = listOf(reread.document().first { it is DocumentBlock.Text }, reordered)), reread.revision)
            val final = repo.get("todo")!!.document().filterIsInstance<DocumentBlock.Checklist>().single()
            assertEquals(listOf("group-2", "group-1"), final.groups.map { it.id })
            assertEquals(listOf("item-2", "item-1"), final.groups.first { it.id == "group-1" }.items.map { it.id })
        } finally { db.close() }
    }

    @Test fun restoreBatchPreservesChecklistIdsOrderAndCompletion() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repo = repo(db)
        try {
            val incoming = PreviewEntry("restored", null, title = "恢复清单", blocks = listOf(sample("restored-block")))
            repo.restoreBatch(listOf(incoming), emptySet(), emptyMap())
            val read = repo.get("restored")!!
            val checklist = read.document().filterIsInstance<DocumentBlock.Checklist>().single()
            assertEquals("restored-block", checklist.id)
            assertEquals(listOf("group-1", "group-2"), checklist.groups.map { it.id })
            assertEquals(listOf("item-1", "item-2"), checklist.groups[0].items.map { it.id })
            assertEquals(listOf(false, true), checklist.groups[0].items.map { it.completed })
            assertEquals("低脂", checklist.groups[0].items[0].note)
        } finally { db.close() }
    }

    @Test fun blankChecklistIsNotPersistedAndDiaryRejectsChecklist() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repo = repo(db)
        try {
            val blank = repo.save(PreviewEntry("empty", null, blocks = listOf(DocumentBlock.Checklist(id = "empty-block"))), 0)
            assertEquals(0, blank.revision)
            assertNull(repo.get("empty"))

            var rejected = false
            try {
                repo.save(PreviewEntry("diary", LocalDate.of(2026, 11, 24), blocks = listOf(sample())), 0)
            } catch (_: RecordStorageException) { rejected = true }
            assertTrue("待办清单只能用于随手记", rejected)
            assertNull(repo.get("diary"))
        } finally { db.close() }
    }

    @Test fun staleRevisionAndConversionDoNotTouchChecklist() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repo = repo(db)
        try {
            val saved = repo.save(PreviewEntry("todo", null, title = "购物", blocks = listOf(sample())), 0)
            var conflict = false
            try { repo.save(saved.copy(title = "迟到的覆盖"), 0) } catch (_: RecordConflictException) { conflict = true }
            assertTrue(conflict)
            assertEquals(saved, repo.get("todo"))

            var converted = false
            try { repo.convert("todo", LocalDate.of(2026, 11, 24), false, null) } catch (_: RecordStorageException) { converted = true }
            assertTrue("待办清单不能转成日记", converted)
            assertEquals(saved, repo.get("todo"))

            repo.delete(saved.id, saved.revision)
            assertNull(repo.get("todo"))
            assertTrue(db.records().blocks(saved.id).isEmpty())
        } finally { db.close() }
    }

    @Test fun moreThanOneChecklistIsRejectedOnSaveAndRestore() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repo = repo(db)
        try {
            val twoChecklists = listOf(sample("block-one"), sample("block-two"))
            var saveRejected = false
            try {
                repo.save(PreviewEntry("two-checklists", null, blocks = twoChecklists), 0)
            } catch (_: RecordStorageException) { saveRejected = true }
            assertTrue("一条随手记最多只能有一个待办清单", saveRejected)
            assertNull(repo.get("two-checklists"))

            var restoreRejected = false
            try {
                repo.restoreBatch(listOf(PreviewEntry("restored-two-checklists", null, blocks = twoChecklists)), emptySet(), emptyMap())
            } catch (_: RecordStorageException) { restoreRejected = true }
            assertTrue("恢复也必须拒绝多个待办清单", restoreRejected)
            assertNull(repo.get("restored-two-checklists"))
        } finally { db.close() }
    }

    @Test fun lockedRowDoesNotExposeChecklistFromOrdinaryBlocks() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repo = repo(db)
        try {
            db.records().insert(RecordEntity("locked", null, "", true, 1, 2, 1, encryptedPayload = "{}"))
            db.records().insertBlocks(listOf(BlockEntity("locked", 0, "block-1", null, null, ChecklistCodec.encode(sample()))))
            val locked = repo.get("locked")!!
            assertTrue(locked.locked)
            assertTrue(locked.blocks.isEmpty())
            assertEquals("", locked.body)
            assertTrue(locked.document().none { it is DocumentBlock.Checklist })
        } finally { db.close() }
    }
}
