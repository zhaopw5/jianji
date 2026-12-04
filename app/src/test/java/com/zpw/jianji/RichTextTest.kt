package com.zpw.jianji

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.export.ReadableExport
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
}
