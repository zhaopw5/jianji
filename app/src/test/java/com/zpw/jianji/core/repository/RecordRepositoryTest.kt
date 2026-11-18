package com.zpw.jianji.core.repository

import android.content.Context
import android.graphics.Bitmap
import com.zpw.jianji.prototype.DocumentBlock
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.prototype.PreviewEntry
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordRepositoryTest {
    @Test fun interruptedConversionRollsBackAndStaleConfirmationIsRejected() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).build()
        val repo = RecordRepository(db) { context.getFileStreamPath(it) }
        try {
            val date = LocalDate.of(2026, 11, 17)
            val diary = repo.save(PreviewEntry("diary", date, body = "原日记"), 0)
            val note = repo.save(PreviewEntry("note", null, body = "原随手记"), 0)
            try {
                db.withTransaction { repo.convert(note.id, date, true, diary.revision, note.revision); throw IllegalStateException("injected interruption") }
            } catch (_: IllegalStateException) { }
            assertEquals(diary, repo.get(diary.id)); assertEquals(note, repo.get(note.id))
            val changed = repo.save(diary.copy(title = "确认期间发生修改"), diary.revision)
            try { repo.convert(note.id, date, true, diary.revision, note.revision); fail("stale confirmation accepted") } catch (_: RecordConflictException) { }
            assertEquals(changed, repo.get(diary.id)); assertEquals(note, repo.get(note.id))
        } finally { db.close() }
    }
    @Test fun persistenceRevisionAndConversion() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "repository-${System.nanoTime()}.db"
        fun open() = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        var db = open()
        var repo = RecordRepository(db) { context.getFileStreamPath(it) }
        val note = repo.save(PreviewEntry("note", null, body = "hello"), 0)
        assertEquals(1L, note.revision)
        db.close()
        db = open()
        repo = RecordRepository(db) { context.getFileStreamPath(it) }
        try {
            assertEquals("hello", repo.get("note")!!.body)
            try { repo.save(note.copy(title = "stale"), 0); fail("stale save accepted") } catch (_: RecordConflictException) { }
            val date = LocalDate.of(2026, 11, 17)
            val diary = repo.convert("note", date, false, null)
            assertEquals("note", diary.id)
            try { repo.save(PreviewEntry("other", date, body = "collision"), 0); fail("date collision accepted") } catch (_: RecordConflictException) { }
            repo.save(PreviewEntry("empty", null), 0)
            assertNull(repo.get("empty"))
            repo.delete(diary.id, diary.revision)
            assertTrue(repo.list().isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }
    @Test fun failedAttachmentsAndOverflowLeaveBothRecordsIntact() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val file = java.io.File(context.cacheDir, java.util.UUID.randomUUID().toString() + ".png")
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val repo = RecordRepository(db) { if (it == file.name) file else java.io.File(context.cacheDir, "missing-${System.nanoTime()}") }
        try {
            val date = LocalDate.of(2026, 11, 17)
            val target = repo.save(PreviewEntry("target", date, body = "original", blocks = listOf(DocumentBlock.Text("original")) + List(12) { DocumentBlock.Picture(file.name) }), 0)
            val source = repo.save(PreviewEntry("source", null, title = "note", blocks = listOf(DocumentBlock.Picture(file.name))), 0)
            try { repo.convert(source.id, date, true, target.revision, source.revision); fail("overflow accepted") } catch (_: RecordStorageException) { }
            assertEquals(target, repo.get(target.id))
            assertEquals(source, repo.get(source.id))
            try { repo.save(target.copy(blocks = listOf(DocumentBlock.Picture("missing.png"))), target.revision); fail("missing image accepted") } catch (_: RecordStorageException) { }
            assertEquals(target, repo.get(target.id))
            val cleared = repo.save(target.copy(title = "", body = "", blocks = listOf(DocumentBlock.Text(""))), target.revision)
            assertEquals("", cleared.body)
            assertEquals(cleared, repo.get(target.id))
            val appended = repo.convert(source.id, date, true, cleared.revision, source.revision)
            assertEquals("note", appended.body)
            assertNull(repo.get(source.id))
            assertEquals(appended, repo.get(target.id))
        } finally { db.close(); file.delete() }
    }}
