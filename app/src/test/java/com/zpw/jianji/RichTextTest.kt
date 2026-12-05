package com.zpw.jianji

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.export.ReadableExport
import com.zpw.jianji.core.export.BackupCodec
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.prototype.*
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RichTextTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun repo(db: JianjiDatabase) = RecordRepository(db) { LocalImages(context).file(it) }

    private fun rich() = DocumentBlock.Text(
        text = "重点内容 <script>alert(1)</script>",
        spans = listOf(TextSpan(0, 2, bold = true, highlight = true)),
        style = TextBlockStyle.HEADING
    )

    @Test fun formattedTextRoundTripsThroughRepository() = runBlocking {
        val name = "rich-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repo = repo(db)
        try {
            val saved = repo.save(PreviewEntry("rich", null, blocks = listOf(rich())), 0)
            val loaded = repo.get(saved.id)!!.document().filterIsInstance<DocumentBlock.Text>().single()
            assertEquals(TextBlockStyle.HEADING, loaded.style)
            assertEquals(listOf(TextSpan(0, 2, bold = true, highlight = true)), loaded.spans)
            assertEquals(rich().text, loaded.text)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun formattingAdjustsWhenTextIsInsertedOrDeleted() {
        val spans = listOf(TextSpan(2, 5, bold = true))
        val inserted = adjustTextSpans("abcdef", "abXcdef", spans)
        assertEquals(listOf(TextSpan(3, 6, bold = true)), inserted)
        val deleted = adjustTextSpans("abcdef", "abdef", spans)
        assertEquals(listOf(TextSpan(2, 4, bold = true)), deleted)
    }

    @Test fun formattingSurvivesEncryptionAndUnlock() = runBlocking {
        val name = "rich-enc-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repo = repo(db)
        val secure = SecureRecords(context, repo)
        try {
            val saved = repo.save(PreviewEntry("rich", null, blocks = listOf(rich())), 0)
            secure.setup("test-password-123".toCharArray())
            val sealed = secure.encrypt(saved, "test-password-123".toCharArray())
            secure.unlock(sealed, "test-password-123".toCharArray()).use { unlocked ->
                val text = unlocked.record.document().filterIsInstance<DocumentBlock.Text>().single()
                assertEquals(TextBlockStyle.HEADING, text.style)
                assertEquals(1, text.spans.size)
                assertTrue(text.spans.single().bold)
            }
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun htmlExportFormatsAndEscapesScript() {
        val output = ByteArrayOutputStream()
        ReadableExport.zip(listOf(PreviewEntry("rich", null, blocks = listOf(rich()))), { error("no image") }, output)
        val html = ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.first { it.name.endsWith(".html") }.let { entry ->
                zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertTrue(html.contains("<strong>"))
        assertTrue(html.contains("重点"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertFalse(html.contains("<script>alert"))
    }

    @Test fun codecAcceptsTwoThousandSpansAndRejectsMore() {
        val text = "a".repeat(2000)
        val spans = (0 until 2000).map { TextSpan(it, it + 1, bold = true) }
        val block = DocumentBlock.Text(text, spans = spans)
        val decoded = TextBlockCodec.decode(TextBlockCodec.encode(block), block.id, text)
        assertEquals(2000, decoded.spans.size)
        val tooMany = DocumentBlock.Text("a".repeat(2001), spans = (0 until 2001).map { TextSpan(it, it + 1) })
        try { TextBlockCodec.encode(tooMany); fail("超过 MAX_SPANS 必须拒绝") } catch (_: Exception) { }
    }

    @Test fun codecRejectsDuplicateKeysWrongTypesAndOutOfRange() {
        val text = "abc"
        val valid = TextBlockCodec.encode(DocumentBlock.Text(text, spans = listOf(TextSpan(0, 1, bold = true))))
        fun rejected(raw: String) { try { TextBlockCodec.decode(raw, "id", text); fail("非法格式必须拒绝：$raw") } catch (_: Exception) { } }
        rejected(valid.replace("\"kind\":\"text\"", "\"kind\":\"text\",\"kind\":\"text\""))
        rejected(valid.replace("\"version\":1", "\"version\":1,\"version\":1"))
        rejected(valid.replace("\"start\":0", "\"start\":\"0\""))
        rejected(valid.replace("\"bold\":true", "\"bold\":1"))
        rejected(valid.replace("\"end\":1", "\"end\":99"))
        try { TextBlockCodec.encode(DocumentBlock.Text("abc", spans = listOf(TextSpan(2, 9)))); fail("越界 span 不能 encode") } catch (_: Exception) { }
    }

    @Test fun invalidRichBackupDoesNotModifyExistingRepositoryData() = runBlocking {
        val name = "rich-backup-invalid-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repo = repo(db)
        try {
            val saved = repo.save(PreviewEntry("existing", null, blocks = listOf(DocumentBlock.Text("保留"))), 0)
            val raw = """{"schemaVersion":4,"appVersion":"x","exportedAt":1,"records":[{"id":"bad","date":null,"title":"","createdAt":1,"updatedAt":1,"revision":1,"locked":false,"encryptedPayload":null,"isPinned":false,"trashedAt":null,"blocks":[{"id":"t","type":"text","text":"abc","payload":{"kind":"text","version":1,"style":"NORMAL","spans":[{"start":0,"end":1,"bold":true,"highlight":false,"extra":1}]}}]}],"attachments":[]}"""
            try { BackupCodec.read(raw.byteInputStream(), java.io.File(context.cacheDir, "invalid-rich-${UUID.randomUUID()}")); fail("未知格式字段必须拒绝") } catch (_: Exception) { }
            assertEquals("保留", repo.get(saved.id)!!.document().filterIsInstance<DocumentBlock.Text>().single().text)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
