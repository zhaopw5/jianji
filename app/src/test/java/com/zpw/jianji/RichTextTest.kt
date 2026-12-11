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

    @Test fun clearColorRemovesInheritedColorFromInsertedRange() {
        val red = "#C0392B"
        val spans = listOf(TextSpan(0, 4, color = red))
        val cleared = spans.applySpanAttributes(1, 3, 6, clearColor = true)
        assertTrue(cleared.none { it.start < 3 && it.end > 1 && it.color != null })
        val inherited = spans.applySpanAttributes(1, 3, 6)
        assertTrue(inherited.any { it.start <= 1 && it.end >= 3 && it.color == red })
    }

    @Test fun strikethroughTogglesAndRoundTrips() {
        val spans = emptyList<TextSpan>().toggleStrikethrough(0, 3, 10)
        assertEquals(listOf(TextSpan(0, 3, strikethrough = true)), spans)
        val removed = spans.toggleStrikethrough(0, 3, 10)
        assertTrue(removed.isEmpty())

        val block = DocumentBlock.Text("abc", spans = spans)
        val decoded = TextBlockCodec.decode(TextBlockCodec.encode(block), block.id, block.text)
        assertEquals(spans, decoded.spans)
        val annotated = block.annotated()
        assertEquals(androidx.compose.ui.text.style.TextDecoration.LineThrough, annotated.spanStyles.single().item.textDecoration)
    }

    @Test fun strikethroughPreservesBoldAndColor() {
        val base = listOf(TextSpan(0, 5, bold = true, color = "#C0392B"))
        val struck = base.toggleStrikethrough(1, 4, 10)
        assertTrue(struck.all { it.bold && it.color == "#C0392B" })
        assertTrue(struck.any { it.strikethrough && it.start <= 1 && it.end >= 4 })
    }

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

    @Test fun boldAndHighlightToggleIndependently() {
        var spans = emptyList<TextSpan>()
        spans = spans.toggleBold(0, 4, 10)
        assertEquals(listOf(TextSpan(0, 4, bold = true)), spans)
        spans = spans.toggleHighlight(2, 7, 10)
        assertEquals(listOf(TextSpan(0, 2, bold = true), TextSpan(2, 4, bold = true, highlight = true), TextSpan(4, 7, highlight = true)), spans)
        spans = spans.toggleBold(2, 7, 10)
        assertEquals(listOf(TextSpan(0, 2, bold = true), TextSpan(2, 7, bold = true, highlight = true)), spans)
        spans = spans.toggleHighlight(2, 7, 10)
        assertEquals(listOf(TextSpan(0, 7, bold = true)), spans)
    }

    @Test fun boldPartialSelectionBecomesFullyBoldThenRemoves() {
        val base = listOf(TextSpan(2, 5, bold = true))
        val applied = base.toggleBold(0, 8, 10)
        assertEquals(listOf(TextSpan(0, 8, bold = true)), applied)
        val removed = applied.toggleBold(0, 8, 10)
        assertTrue(removed.isEmpty())
    }

    @Test fun highlightUsesBackgroundWithoutUnderline() {
        val annotated = DocumentBlock.Text("重点", spans = listOf(TextSpan(0, 2, highlight = true))).annotated()
        assertEquals(1, annotated.spanStyles.size)
        assertNull(annotated.spanStyles.single().item.textDecoration)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFFFF3B0), annotated.spanStyles.single().item.background)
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

    @Test fun textColorRoundTripsAndIsAppliedToSpanStyle() {
        val block = DocumentBlock.Text("彩色", spans = listOf(TextSpan(0, 2, color = "#C0392B")))
        val decoded = TextBlockCodec.decode(TextBlockCodec.encode(block), block.id, block.text)
        assertEquals("#C0392B", decoded.spans.single().color)
        val styled = decoded.annotated().spanStyles.single()
        assertEquals(androidx.compose.ui.graphics.Color(0xFFC0392B), styled.item.color)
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
        rejected(valid.replace("\"version\":3", "\"version\":3,\"version\":3"))
        rejected(valid.replace("\"start\":0", "\"start\":\"0\""))
        rejected(valid.replace("\"bold\":true", "\"bold\":1"))
        rejected(valid.replace("\"color\":null", "\"color\":123"))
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
