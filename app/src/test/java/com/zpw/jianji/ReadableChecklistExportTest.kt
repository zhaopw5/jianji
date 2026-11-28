package com.zpw.jianji

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.export.ReadableExport
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.prototype.progress
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReadableChecklistExportTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val imageRoot get() = File(context.cacheDir, "readable-checklist-test").apply { mkdirs() }
    @Before fun reset() { imageRoot.deleteRecursively(); imageRoot.mkdirs() }

    private fun checklist() = DocumentBlock.Checklist(
        id = "checklist",
        sourceText = "原始 & <script>源</script>",
        groups = listOf(
            ChecklistGroup("g1", "科研 <b>计划</b>", listOf(
                ChecklistItem("i1", "研究 \"正电子\" & Forbush", completed = false),
                ChecklistItem("i2", "阅读 <img src=x onerror=alert(1)>", completed = true, note = "备注 <script>note</script>")
            )),
            ChecklistGroup("g2", "生活 & 事务", listOf(ChecklistItem("i3", "缴纳电费", completed = false)))
        )
    )

    private fun record(): Pair<PreviewEntry, String> {
        val imageName = UUID.randomUUID().toString() + ".png"
        File(imageRoot, imageName).writeBytes(byteArrayOf(1, 2, 3, 4))
        val entry = PreviewEntry(
            "plain-checklist", null,
            title = "标题 <script>alert(\"x\")</script> & '",
            createdAt = 123, updatedAt = 456, revision = 2,
            blocks = listOf(
                DocumentBlock.Text("开头 <普通>"),
                checklist(),
                DocumentBlock.Picture(imageName),
                DocumentBlock.Text("结尾 & 结束")
            )
        )
        return entry to imageName
    }

    @Test fun txtAndCopyKeepChecklistTextOrderNotesAndSource() {
        val (entry, _) = record()
        val txt = ReadableExport.text(entry)
        assertTrue(txt.contains("科研 <b>计划</b>"))
        assertTrue(txt.contains("[ ] 研究 \"正电子\" & Forbush"))
        assertTrue(txt.contains("[x] 阅读 <img src=x onerror=alert(1)>"))
        assertTrue(txt.contains("    备注：备注 <script>note</script>"))
        assertTrue(txt.contains("生活 & 事务"))
        assertTrue(txt.contains("[ ] 缴纳电费"))
        assertTrue(txt.contains("原始语音记录：\n原始 & <script>源</script>"))
        assertTrue(txt.contains("开头 <普通>"))
        assertTrue(txt.contains("[图片："))
        assertTrue(txt.indexOf("开头") < txt.indexOf("科研"))
        assertTrue(txt.indexOf("科研") < txt.indexOf("生活"))
        assertTrue(txt.indexOf("生活") < txt.indexOf("[图片："))
        assertTrue(txt.indexOf("[图片：") < txt.indexOf("结尾"))

        val copy = ReadableExport.copyText(entry)
        assertTrue(copy.contains("标题 <script>alert(\"x\")</script> & '"))
        assertTrue(copy.contains("[ ] 研究 \"正电子\" & Forbush"))
        assertTrue(copy.contains("[x] 阅读"))
        assertTrue(copy.contains("原始语音记录："))
        assertFalse("复制全文不包含图片占位", copy.contains("[图片："))
    }

    @Test fun htmlEscapesAllUserTextAndUsesReadOnlyCheckboxes() {
        val (entry, imageName) = record()
        val output = ByteArrayOutputStream()
        ReadableExport.zip(listOf(entry), { File(imageRoot, it) }, output)
        val entries = linkedMapOf<String, String>()
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            while (true) {
                val item = zip.nextEntry ?: break
                if (!item.isDirectory) entries[item.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        val html = entries.getValue("records/${entry.id}.html")
        val txt = entries.getValue("records/${entry.id}.txt")
        assertTrue(txt.contains("[ ] 研究"))
        assertTrue(entries.containsKey("images/$imageName"))

        assertFalse("HTML 不得出现未转义 script", html.contains("<script>"))
        assertFalse("HTML 不得出现未转义 img 注入", html.contains("<img src=x"))
        assertTrue(html.contains("&lt;script&gt;"))
        assertTrue(html.contains("&amp;"))
        assertTrue(html.contains("&quot;"))
        assertTrue(html.contains("科研 &lt;b&gt;计划&lt;/b&gt;"))
        assertTrue(html.contains("备注：备注 &lt;script&gt;note&lt;/script&gt;"))
        assertTrue(html.contains("原始语音记录："))
        assertTrue(html.contains("原始 &amp; &lt;script&gt;源&lt;/script&gt;"))
        assertTrue(html.contains("type=\"checkbox\" disabled"))
        assertTrue(html.contains("checked"))
        assertFalse(html.contains("javascript:"))
        assertFalse(html.contains("src=\"http"))
        assertTrue(html.indexOf("开头") < html.indexOf("科研"))
        assertTrue(html.indexOf("科研") < html.indexOf("生活"))
        assertTrue(html.indexOf("生活") < html.indexOf("images/$imageName"))
        assertTrue(html.indexOf("images/$imageName") < html.indexOf("结尾"))
    }

    @Test fun zipExcludesLockedRecordsEvenIfTheyCarryBlocks() {
        val (entry, _) = record()
        val locked = PreviewEntry(
            "locked", null, title = "SECRET TITLE", body = "SECRET BODY", locked = true,
            blocks = listOf(DocumentBlock.Text("SECRET BLOCK"))
        )
        val output = ByteArrayOutputStream()
        ReadableExport.zip(listOf(entry, locked), { File(imageRoot, it) }, output)
        val names = linkedMapOf<String, String>()
        ZipInputStream(output.toByteArray().inputStream()).use { zip ->
            while (true) {
                val item = zip.nextEntry ?: break
                if (!item.isDirectory) names[item.name] = zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        assertFalse(names.containsKey("records/locked.txt"))
        assertFalse(names.containsKey("records/locked.html"))
        assertFalse(names.values.any { it.contains("SECRET") })
        assertTrue(names.getValue("skipped-locked.txt").contains("locked"))
    }

    @Test fun blankPlaceholdersAndEmptyGroupsProduceNoCheckboxes() {
        val checklist = DocumentBlock.Checklist(
            id = "blank",
            groups = listOf(
                ChecklistGroup("empty", ""),
                ChecklistGroup("blank", "", listOf(
                    ChecklistItem("b1", "", completed = false),
                    ChecklistItem("b2", "", completed = true)
                ))
            )
        )
        assertEquals(0 to 0, checklist.progress())
        val entry = PreviewEntry("blank", null, blocks = listOf(checklist))
        val txt = ReadableExport.text(entry)
        assertFalse(txt.contains("[ ]"))
        assertFalse(txt.contains("[x]"))
        assertFalse(txt.contains("empty"))
        assertFalse(txt.contains("blank"))

        val output = ByteArrayOutputStream()
        ReadableExport.zip(listOf(entry), { File(imageRoot, it) }, output)
        val html = zipText(output.toByteArray(), "records/${entry.id}.html")
        assertFalse(html.contains("type=\"checkbox\""))
        assertFalse(html.contains("<h2>"))
        assertFalse(html.contains("<ul>"))
    }

    @Test fun noteOnlyItemsCountAndSourceTrailingWhitespaceIsPreserved() {
        val checklist = DocumentBlock.Checklist(
            id = "note-source",
            sourceText = "原始语音  \n",
            groups = listOf(ChecklistGroup("g", "组", listOf(
                ChecklistItem("note", "", completed = false, note = "只有备注")
            )))
        )
        assertEquals(0 to 1, checklist.progress())
        val entry = PreviewEntry("note-source", null, blocks = listOf(checklist))
        val txt = ReadableExport.text(entry)
        assertTrue(txt.contains("[ ] \n    备注：只有备注"))
        assertTrue(txt.contains("原始语音记录：\n原始语音  \n"))
        assertTrue(ReadableExport.copyText(entry).contains("原始语音  \n"))
        assertTrue(ReadableExport.checklistText(checklist).endsWith("原始语音  \n"))

        val output = ByteArrayOutputStream()
        ReadableExport.zip(listOf(entry), { File(imageRoot, it) }, output)
        val html = zipText(output.toByteArray(), "records/${entry.id}.html")
        assertTrue(html.contains("type=\"checkbox\" disabled"))
        assertTrue(html.contains("备注：只有备注"))
        assertTrue(html.contains("原始语音  \n"))
    }

    private fun zipText(bytes: ByteArray, name: String): String {
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val item = zip.nextEntry ?: break
                if (item.name == name) return zip.readBytes().toString(Charsets.UTF_8)
            }
        }
        error("ZIP entry missing: $name")
    }
}
