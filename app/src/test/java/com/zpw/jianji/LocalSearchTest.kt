package com.zpw.jianji

import com.zpw.jianji.core.search.LocalSearch
import com.zpw.jianji.core.search.SearchField
import com.zpw.jianji.core.search.SearchRecordType
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class LocalSearchTest {
    private val checklist = DocumentBlock.Checklist(
        id = "checklist",
        sourceText = "原始语音：明天讨论",
        groups = listOf(ChecklistGroup("group", "工作", listOf(
            ChecklistItem("item", "写报告", note = "低脂备注")
        )))
    )
    private val entries = listOf(
        PreviewEntry("diary", LocalDate.of(2026, 11, 29), title = "Meeting Notes", blocks = listOf(DocumentBlock.Text("今天讨论 Forbush Decrease"))),
        PreviewEntry("todo", null, title = "采购", blocks = listOf(checklist)),
        PreviewEntry("secret", null, title = "绝密标题", locked = true, blocks = listOf(DocumentBlock.Text("绝密正文")))
    )

    @Test fun searchesTitleTextChecklistAndSource() {
        assertHit("Meeting", SearchField.TITLE, SearchRecordType.DIARY)
        assertHit("forbush", SearchField.TEXT, SearchRecordType.DIARY)
        assertHit("工作", SearchField.CHECKLIST_GROUP, SearchRecordType.CHECKLIST)
        assertHit("写报告", SearchField.CHECKLIST_ITEM, SearchRecordType.CHECKLIST)
        assertHit("低脂备注", SearchField.CHECKLIST_NOTE, SearchRecordType.CHECKLIST)
        assertHit("原始语音", SearchField.CHECKLIST_SOURCE, SearchRecordType.CHECKLIST)
    }

    @Test fun englishIsCaseInsensitiveAndEmptyQueryReturnsNothing() {
        assertEquals(1, LocalSearch.search(entries, "MEETING").size)
        assertTrue(LocalSearch.search(entries, "").isEmpty())
        assertTrue(LocalSearch.search(entries, "   ").isEmpty())
    }

    @Test fun lockedRecordsAreNeverReturned() {
        assertTrue(LocalSearch.search(entries, "绝密").isEmpty())
        assertTrue(LocalSearch.search(entries, "secret").isEmpty())
        assertTrue(LocalSearch.search(entries, "绝密正文").isEmpty())
    }

    @Test fun snippetContainsMatchPosition() {
        val hit = LocalSearch.search(entries, "forbush").single()
        assertEquals("forbush", hit.snippet.substring(hit.matchStart, hit.matchStart + hit.matchLength).lowercase())
        assertTrue(hit.matchStart >= 0 && hit.matchStart + hit.matchLength <= hit.snippet.length)
    }

    @Test fun resultLimitIsRespected() {
        assertEquals(1, LocalSearch.search(entries, "讨论", limit = 1).size)
        assertTrue(LocalSearch.search(entries, "讨论", limit = 0).isEmpty())
    }

    private fun assertHit(query: String, field: SearchField, type: SearchRecordType) {
        val hit = LocalSearch.search(entries, query).single()
        assertEquals(field, hit.field)
        assertEquals(type, hit.type)
    }
}
