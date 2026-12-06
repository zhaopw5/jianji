package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.export.*
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.prototype.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.json.JSONObject
import java.io.*
import java.time.LocalDate
import java.util.UUID
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackupRoundTripTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val images get() = LocalImages(context)
    private val staging get() = File(context.cacheDir, "codec-test").apply { mkdirs() }
    @Before fun resetRecovery() { File(context.noBackupFilesDir, "backup-work").deleteRecursively() }
    private fun image(): String {
        val name = UUID.randomUUID().toString() + ".png"
        val bitmap = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        images.file(name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        return name
    }
    private fun record(name: String = image()) = PreviewEntry(UUID.randomUUID().toString(), LocalDate.of(2026, 11, 18), "标题🖼", createdAt = 123, updatedAt = 456, revision = 2,
        blocks = listOf(DocumentBlock.Text("中文\nemoji 😀"), DocumentBlock.Picture(name), DocumentBlock.Text("图片后 <script>alert(1)</script>")))
    private fun bytes(records: List<PreviewEntry>) = ByteArrayOutputStream().also { BackupCodec.write(records, images::file, it, "test") }.toByteArray()
    private fun db() = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).build()
    private fun repo(db: JianjiDatabase) = RecordRepository(db, images::file)

    @Test fun schemaFourPreservesOrderedParagraphNumbersAfterRestore() {
        val original = PreviewEntry(UUID.randomUUID().toString(), null, blocks = listOf(
            DocumentBlock.Text("甲\n乙\n丙", style = TextBlockStyle.ORDERED),
            DocumentBlock.Text("丁", style = TextBlockStyle.ORDERED)
        ))
        val input = bytes(listOf(original))
        BackupCodec.read(input.inputStream(), staging).use { decoded ->
            val blocks = decoded.records.single().document().normalizedOrderedParagraphs()
            assertEquals(listOf(1, 2, 3, 4), blocks.indices.map { orderedNumberAt(blocks, it) })
        }
    }

    @Test fun schemaFourRoundTripsFormattingPinAndTrash() {        val original = PreviewEntry(
            id = UUID.randomUUID().toString(), date = null, title = "富文本", createdAt = 1, updatedAt = 2, revision = 3,
            blocks = listOf(DocumentBlock.Text("重点", spans = listOf(TextSpan(0, 2, bold = true)), style = TextBlockStyle.HEADING)),
            isPinned = true, trashedAt = 99L
        )
        val input = bytes(listOf(original))
        assertTrue(String(input, Charsets.UTF_8).contains("\"schemaVersion\":4"))
        BackupCodec.read(input.inputStream(), staging).use { decoded ->
            val restored = decoded.records.single()
            assertTrue(restored.isPinned)
            assertEquals(99L, restored.trashedAt)
            val text = restored.document().filterIsInstance<DocumentBlock.Text>().single()
            assertEquals(TextBlockStyle.HEADING, text.style)
            assertEquals(listOf(TextSpan(0, 2, bold = true)), text.spans)
        }
    }

    @Test fun jsonRoundTripIncludesPicturesOrderAndTimestamps() {
        val original = record(); val input = bytes(listOf(original))
        BackupCodec.read(input.inputStream(), staging).use { decoded ->
            val restored = decoded.records.single()
            assertEquals(original.id, restored.id); assertEquals(original.date, restored.date)
            assertEquals(original.blocks, restored.blocks); assertEquals(original.createdAt, restored.createdAt)
            assertEquals(original.updatedAt, restored.updatedAt)
            val picture = original.document().filterIsInstance<DocumentBlock.Picture>().single().fileName
            assertEquals(BackupCodec.hash(images.file(picture)), BackupCodec.hash(decoded.attachments.getValue(picture)))
        }
    }
    @Test fun corruptUnknownDuplicateAndUnsafeBackupsAreRejectedBeforeRestore() {
        val valid = JSONObject(String(bytes(listOf(record())), Charsets.UTF_8))
        val variants = listOf(
            JSONObject(valid.toString()).put("schemaVersion", 9).toString(),
            JSONObject(valid.toString()).apply { getJSONArray("records").put(getJSONArray("records").getJSONObject(0)) }.toString(),
            JSONObject(valid.toString()).apply { getJSONArray("attachments").getJSONObject(0).put("sha256", "0".repeat(64)) }.toString(),
            JSONObject(valid.toString()).apply { getJSONArray("attachments").getJSONObject(0).put("fileName", "../../secret.png") }.toString(),
            valid.toString().dropLast(5)
        )
        variants.forEach { text -> assertThrows(Exception::class.java) { BackupCodec.read(text.byteInputStream(), staging) } }
        assertTrue(staging.listFiles().orEmpty().isEmpty())
    }
    @Test fun importIntoEmptyDatabaseIsCompleteAndSecondImportIsIdempotent() = runBlocking {
        val database = db(); val repository = repo(database); val engine = BackupEngine(context, repository)
        try {
            val original = record(); val data = bytes(listOf(original))
            engine.prepare(data.inputStream()).use { plan -> assertEquals(ImportKind.NEW, plan.rows.single().kind); assertEquals(1, engine.apply(plan, emptySet(), "test")) }
            val restored = repository.list().single()
            assertEquals(original.id, restored.id); assertEquals(original.updatedAt, restored.updatedAt)
            assertEquals(original.document().plainText(), restored.body)
            assertEquals(1, restored.document().pictureCount())
            val restoredImage = restored.document().filterIsInstance<DocumentBlock.Picture>().single().fileName
            assertTrue(images.file(restoredImage).isFile)
            engine.prepare(data.inputStream()).use { plan -> assertEquals(ImportKind.DUPLICATE, plan.rows.single().kind); assertEquals(0, engine.apply(plan, emptySet(), "test")) }
            assertEquals(1, repository.list().size)
        } finally { database.close() }
    }
    @Test fun conflictsDefaultKeepThenReplaceAndUndoRestoresOriginal() = runBlocking {
        val database = db(); val repository = repo(database); val engine = BackupEngine(context, repository)
        try {
            val original = repository.save(record().copy(title = "本机"), 0)
            val backup = original.copy(title = "备份", updatedAt = original.updatedAt + 1)
            val data = bytes(listOf(backup))
            engine.prepare(data.inputStream()).use { plan -> assertEquals(ImportKind.CONFLICT, plan.rows.single().kind); assertEquals(0, engine.apply(plan, emptySet(), "test")) }
            assertEquals("本机", repository.get(original.id)!!.title)
            engine.prepare(data.inputStream()).use { plan -> engine.apply(plan, setOf(backup.id), "test") }
            assertEquals("备份", repository.get(original.id)!!.title); assertTrue(engine.hasRecovery())
            engine.undo()
            assertEquals("本机", repository.get(original.id)!!.title)
            assertEquals(original.updatedAt, repository.get(original.id)!!.updatedAt)
        } finally { database.close() }
    }
    @Test fun stalePreviewAndInterruptedDatabaseTransactionLeaveLocalUntouched() = runBlocking {
        val database = db(); val repository = repo(database); val engine = BackupEngine(context, repository)
        try {
            val original = repository.save(PreviewEntry("a", null, body = "local"), 0)
            val incoming = PreviewEntry("b", null, body = "new")
            engine.prepare(bytes(listOf(incoming)).inputStream()).use { plan ->
                repository.save(original.copy(title = "changed"), original.revision)
                try { engine.apply(plan, emptySet(), "test"); fail("stale plan accepted") } catch (_: IllegalStateException) { }
            }
            val before = repository.list()
            try {
                database.withTransaction { repository.restoreBatch(listOf(incoming), setOf(original.id), before.associate { it.id to it.revision }); error("injected interruption") }
            } catch (_: IllegalStateException) { }
            assertEquals(before, repository.list())
        } finally { database.close() }
    }
    @Test fun readableArchiveEscapesHtmlAndCarriesImagesButSkipsLockedText() {
        val ordinary = record().copy(title = "<script>bad</script>")
        val locked = PreviewEntry("locked", null, "PRIVATE", "SECRET", true)
        val output = ByteArrayOutputStream(); ReadableExport.zip(listOf(ordinary, locked), images::file, output)
        val entries = linkedMapOf<String, ByteArray>()
        ZipInputStream(output.toByteArray().inputStream()).use { zip -> while (true) { val e = zip.nextEntry ?: break; entries[e.name] = zip.readBytes() } }
        val html = String(entries.getValue("records/${ordinary.id}.html"), Charsets.UTF_8)
        assertFalse(html.contains("<script>")); assertTrue(html.contains("&lt;script&gt;"))
        assertEquals(1, entries.keys.count { it.startsWith("images/") })
        assertFalse(entries.keys.any { it == "records/locked.txt" })
        assertFalse(entries.values.any { String(it).contains("SECRET") })
        assertTrue(ReadableExport.text(ordinary).contains("[图片："))
    }
    @Test fun failedSecondRestoreDoesNotConsumeFirstUndoPoint() = runBlocking {
        val database = db(); val repository = repo(database); val engine = BackupEngine(context, repository)
        try {
            val original = repository.save(PreviewEntry("a", null, title = "最初", body = "文字"), 0)
            val first = bytes(listOf(original.copy(title = "第一次恢复", updatedAt = original.updatedAt + 1)))
            engine.prepare(first.inputStream()).use { engine.apply(it, setOf("a"), "test") }
            val second = bytes(listOf(record()))
            engine.prepare(second.inputStream()).use { plan ->
                plan.backup.attachments.values.forEach { it.delete() }
                try { engine.apply(plan, emptySet(), "test"); fail("invalid attachment accepted") } catch (_: Exception) { }
            }
            assertEquals("第一次恢复", repository.get("a")!!.title)
            engine.undo()
            assertEquals("最初", repository.get("a")!!.title)
        } finally { database.close() }
    }
    @Test fun backupRestoresAfterRemovingOnlyTheTestDatabaseAndSourceImage() = runBlocking {
        val name = "br-${UUID.randomUUID().toString().take(8)}.db"
        fun open() = Room.databaseBuilder(context, JianjiDatabase::class.java, name).build()
        var database = open()
        try {
            val repository = repo(database)
            val original = repository.save(record(), 0)
            val output = ByteArrayOutputStream(); BackupEngine(context, repository).export(output, "test")
            val source = original.document().filterIsInstance<DocumentBlock.Picture>().single().fileName
            val originalHash = BackupCodec.hash(images.file(source))
            database.close(); context.deleteDatabase(name); images.delete(source)
            database = open()
            val restoredRepository = repo(database); val engine = BackupEngine(context, restoredRepository)
            assertTrue(restoredRepository.list().isEmpty())
            engine.prepare(output.toByteArray().inputStream()).use { engine.apply(it, emptySet(), "test") }
            val restored = restoredRepository.list().single()
            assertEquals(original.id, restored.id); assertEquals(original.date, restored.date); assertEquals(original.body, restored.body)
            val filename = restored.document().filterIsInstance<DocumentBlock.Picture>().single().fileName
            assertEquals(originalHash, BackupCodec.hash(images.file(filename)))
        } finally { database.close(); context.deleteDatabase(name) }
    }
    @Test fun tooManyEmptyBlocksRejectedWithinGlobalMemoryBudget() {
        val root = JSONObject(String(bytes(emptyList()), Charsets.UTF_8))
        val records = org.json.JSONArray()
        repeat(51) { index ->
            val blocks = org.json.JSONArray()
            repeat(1000) { blocks.put(JSONObject().put("id", "b$it").put("type", "text").put("text", "")) }
            records.put(JSONObject().put("id", "r$index").put("date", JSONObject.NULL).put("title", "")
                .put("createdAt", 0).put("updatedAt", 0).put("revision", 1).put("locked", false).put("blocks", blocks))
        }
        root.put("records", records)
        assertThrows(Exception::class.java) { BackupCodec.read(root.toString().byteInputStream(), staging) }
        assertTrue(staging.listFiles().orEmpty().isEmpty())
    }
    @Test fun legacyOversizedTitleCanShrinkAndStillExportReadably() = runBlocking {
        val database = db(); val repository = repo(database)
        try {
            val text = "x".repeat(BackupLimits.MAX_TITLE_CHARS + 200)
            database.records().insert(com.zpw.jianji.core.database.RecordEntity("legacy", null, text, false, 1, 2, 1))
            database.records().insertBlocks(listOf(com.zpw.jianji.core.database.BlockEntity("legacy", 0, "text", "body", null)))
            val old = repository.get("legacy")!!
            val smaller = repository.save(old.copy(title = text.dropLast(100)), old.revision)
            assertEquals(text.length - 100, smaller.title.length)
            val output = ByteArrayOutputStream(); ReadableExport.zip(listOf(smaller), images::file, output)
            assertTrue(output.size() > 0)
            assertThrows(BackupCapacityException::class.java) { bytes(listOf(smaller)) }
            Unit
        } finally { database.close() }
    }
}
