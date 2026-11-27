package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.checklist.ChecklistLimits
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.export.*
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.repository.requireRestoreTextCapacity
import com.zpw.jianji.core.security.EncryptedPayload
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChecklistBackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val images get() = LocalImages(context)
    private val staging get() = File(context.cacheDir, "checklist-backup-test").apply { mkdirs() }
    @Before fun reset() { File(context.noBackupFilesDir, "backup-work").deleteRecursively(); staging.deleteRecursively(); staging.mkdirs() }
    private fun db() = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { images.file(it) }
    private fun sample() = DocumentBlock.Checklist(
        id = "checklist-block",
        sourceText = "原始语音",
        groups = listOf(
            ChecklistGroup("group-1", "工作", listOf(
                ChecklistItem("item-1", "写日报", completed = false, note = "周五前"),
                ChecklistItem("item-2", "发邮件", completed = true)
            )),
            ChecklistGroup("group-2", "生活", listOf(ChecklistItem("item-3", "买菜")))
        )
    )
    private fun bytes(records: List<PreviewEntry>) = ByteArrayOutputStream().also {
        BackupCodec.write(records, images::file, it, "test")
    }.toByteArray()
    private fun image(): String {
        val name = UUID.randomUUID().toString() + ".png"
        val bitmap = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888)
        images.file(name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return name
    }
    private fun plainRecord() = PreviewEntry(
        "plain-checklist", null, title = "清单标题",
        blocks = listOf(DocumentBlock.Text("说明"), sample()), createdAt = 123, updatedAt = 456, revision = 2
    )

    @Test fun plainChecklistUsesFormat3AndRoundTrips() {
        val original = plainRecord()
        val data = bytes(listOf(original))
        val json = JSONObject(data.toString(Charsets.UTF_8))
        assertEquals(3, json.getInt("schemaVersion"))
        BackupCodec.read(data.inputStream(), staging).use { decoded ->
            val restored = decoded.records.single()
            assertEquals(original.id, restored.id)
            assertEquals(original.date, restored.date)
            assertEquals(original.title, restored.title)
            assertEquals(original.blocks, restored.blocks)
            assertEquals(original.createdAt, restored.createdAt)
            assertEquals(original.updatedAt, restored.updatedAt)
            assertEquals(original.revision, restored.revision)
        }
        val downgraded = JSONObject(json.toString()).put("schemaVersion", 2).toString()
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.read(downgraded.byteInputStream(), staging) }
    }

    @Test fun duplicateConflictAndUndoWorkForChecklist() = runBlocking {
        val database = db(); val repository = repo(database); val engine = BackupEngine(context, repository)
        try {
            val original = repository.save(plainRecord(), 0)
            val duplicateData = bytes(listOf(original))
            engine.prepare(duplicateData.inputStream()).use { plan ->
                assertEquals(ImportKind.DUPLICATE, plan.rows.single().kind)
                assertEquals(0, engine.apply(plan, emptySet(), "test"))
            }
            val changedChecklist = sample().copy(groups = listOf(
                ChecklistGroup("group-1", "工作", listOf(ChecklistItem("item-1", "已改", completed = true)))
            ))
            val changed = original.copy(blocks = listOf(DocumentBlock.Text("说明"), changedChecklist), updatedAt = original.updatedAt + 1)
            engine.prepare(bytes(listOf(changed)).inputStream()).use { plan ->
                assertEquals(ImportKind.CONFLICT, plan.rows.single().kind)
                engine.apply(plan, setOf(original.id), "test")
            }
            assertEquals("已改", repository.get(original.id)!!.document().filterIsInstance<DocumentBlock.Checklist>()
                .single().groups.single().items.single().text)
            assertTrue(engine.hasRecovery())
            engine.undo()
            val undone = repository.get(original.id)!!
            assertEquals(original.title, undone.title)
            assertEquals(original.blocks, undone.blocks)
            assertEquals(original.updatedAt, undone.updatedAt)
        } finally { database.close() }
    }

    @Test fun encryptedChecklistUsesFormat3AndRestoresCiphertext() = runBlocking {
        val sourceDb = db(); val targetDb = db()
        val sourceRepo = repo(sourceDb); val targetRepo = repo(targetDb)
        val password = "backup-password-123".toCharArray()
        val token = image()
        val expectedImage = images.file(token).readBytes()
        try {
            val secure = SecureRecords(context, sourceRepo)
            secure.setup(password)
            val source = sourceRepo.save(plainRecord().copy(blocks = listOf(DocumentBlock.Text("说明"), sample(), DocumentBlock.Picture(token))), 0)
            val sealed = secure.encrypt(source, password)
            val ordinary = sourceRepo.save(PreviewEntry("ordinary", null, title = "普通", blocks = listOf(DocumentBlock.Text("公开"))), 0)
            val data = bytes(sourceRepo.list())
            assertEquals(3, JSONObject(data.toString(Charsets.UTF_8)).getInt("schemaVersion"))
            assertFalse(data.toString(Charsets.UTF_8).contains("原始语音"))
            assertFalse(data.toString(Charsets.UTF_8).contains("清单标题"))

            BackupCodec.read(data.inputStream(), staging).use { decoded ->
                val locked = decoded.records.single { it.id == sealed.id }
                assertEquals(2, EncryptedPayload.parse(locked.encryptedPayload!!).version)
                assertTrue(locked.blocks.isEmpty())
            }
            val downgraded = JSONObject(data.toString(Charsets.UTF_8)).put("schemaVersion", 2).toString()
            assertThrows(IllegalArgumentException::class.java) { BackupCodec.read(downgraded.byteInputStream(), staging) }

            val targetEngine = BackupEngine(context, targetRepo)
            targetEngine.prepare(data.inputStream()).use { plan -> assertEquals(2, targetEngine.apply(plan, emptySet(), "test")) }
            val restored = targetRepo.get(sealed.id)!!
            assertTrue(restored.locked)
            SecureRecords(context, targetRepo).unlock(restored, password).use { unlocked ->
                assertEquals("清单标题", unlocked.record.title)
                assertEquals(sample(), unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>().single())
                assertTrue(unlocked.images.isNotEmpty())
                assertArrayEquals(expectedImage, unlocked.images.values.single())
            }
            assertEquals("公开", targetRepo.get(ordinary.id)!!.body)
        } finally {
            password.fill('\u0000')
            sourceDb.close(); targetDb.close()
        }
    }

    @Test fun duplicateChecklistPayloadKeysAreRejected() {
        val data = bytes(listOf(plainRecord()))
        val raw = data.toString(Charsets.UTF_8)
        val duplicated = raw.replaceFirst("\"sourceText\":", "\"sourceText\":\"dup\",\"sourceText\":")
        assertNotEquals(raw, duplicated)
        assertThrows(Exception::class.java) { BackupCodec.read(duplicated.byteInputStream(), staging) }
    }

    @Test fun format3ApplyFailureRollsBackChecklist() = runBlocking {
        val database = db(); val repository = repo(database); val engine = BackupEngine(context, repository)
        try {
            val local = repository.save(PreviewEntry("local", null, title = "本地", blocks = listOf(DocumentBlock.Text("原文"))), 0)
            val incoming = local.copy(title = "导入", blocks = listOf(sample()), updatedAt = local.updatedAt + 1)
            engine.prepare(bytes(listOf(incoming)).inputStream()).use { plan ->
                assertEquals(ImportKind.CONFLICT, plan.rows.single().kind)
                database.openHelper.writableDatabase.execSQL(
                    "CREATE TRIGGER fail_record_insert BEFORE INSERT ON RecordEntity BEGIN SELECT RAISE(ABORT, 'injected failure'); END"
                )
                var failed = false
                try { engine.apply(plan, setOf(local.id), "test") } catch (_: Exception) { failed = true }
                database.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_record_insert")
                assertTrue(failed)
            }
            assertEquals(local, repository.get(local.id))
        } finally { database.close() }
    }

    @Test fun streamedChecklistPayloadEnforcesSizeAndDepth() {
        val raw = bytes(listOf(plainRecord())).toString(Charsets.UTF_8)
        val oversized = raw.replaceFirst(
            "\"sourceText\":\"原始语音\"",
            "\"sourceText\":\"" + "x".repeat(ChecklistLimits.MAX_PAYLOAD_BYTES + 1024) + "\""
        )
        assertNotEquals(raw, oversized)
        assertThrows(Exception::class.java) { BackupCodec.read(oversized.byteInputStream(), staging) }

        val nested = "[".repeat(ChecklistLimits.MAX_JSON_DEPTH + 2) + "null" + "]".repeat(ChecklistLimits.MAX_JSON_DEPTH + 2)
        val deep = raw.replaceFirst("\"sourceText\":\"原始语音\"", "\"sourceText\":$nested")
        assertNotEquals(raw, deep)
        val error = assertThrows(IllegalArgumentException::class.java) { BackupCodec.read(deep.byteInputStream(), staging) }
        assertTrue(error.message.orEmpty().contains("嵌套"))
    }

    @Test fun restoreTotalTextBoundaryUsesSharedLength() {
        val records = listOf(
            PreviewEntry("a", null, blocks = listOf(DocumentBlock.Text("12345"))),
            PreviewEntry("b", null, blocks = listOf(DocumentBlock.Text("67890")))
        )
        requireRestoreTextCapacity(records, 10)
        assertThrows(IllegalArgumentException::class.java) { requireRestoreTextCapacity(records, 9) }
    }

    @Test fun checklistTextCountsTowardRecordCapacity() {
        val oversized = PreviewEntry(
            "oversized", null,
            blocks = listOf(
                DocumentBlock.Text("x".repeat(BackupLimits.MAX_TEXT_CHARS)),
                sample()
            )
        )
        assertThrows(BackupCapacityException::class.java) { BackupLimits.validateRecord(oversized) }
    }
}
