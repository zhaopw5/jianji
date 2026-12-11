package com.zpw.jianji

import com.zpw.jianji.core.ai.OrganizedChecklist
import com.zpw.jianji.core.ai.OrganizedItem
import com.zpw.jianji.core.ai.OrganizedSection
import com.zpw.jianji.core.checklist.appendOrganized
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChecklistAppendTest {
    @Test fun appendsNewGroupsAndPreservesExistingOnes() {
        val existing = ChecklistGroup(
            id = "old",
            title = "生活",
            items = listOf(ChecklistItem("milk", "买牛奶", completed = true)),
            color = "#F0E7D9"
        )
        val checklist = DocumentBlock.Checklist(groups = listOf(existing), sourceText = "旧原文", id = "block")
        val organized = OrganizedChecklist(
            title = "整理结果",
            sections = listOf(
                OrganizedSection("工作", listOf(OrganizedItem("整理周报"), OrganizedItem("回复邮件"))),
                OrganizedSection("", listOf(OrganizedItem("预约体检")))
            ),
            referenceNotes = emptyList(),
            uncertainItems = emptyList()
        )
        val (updated, count) = checklist.appendOrganized(organized, "新的待办草稿", "待办清单")
        assertEquals(3, count)
        assertEquals(3, updated.groups.size)
        assertEquals(listOf("生活", "工作", "待办清单"), updated.groups.map { it.title })
        assertTrue(updated.groups.first() === existing)
        assertEquals("旧原文\n\n新的待办草稿", updated.sourceText)
        assertTrue(updated.groups.drop(1).flatMap { it.items }.none { it.completed })
    }

    @Test fun emptySectionsDoNotChangeChecklist() {
        val checklist = DocumentBlock.Checklist(groups = listOf(ChecklistGroup("g", "工作", listOf(ChecklistItem("i", "任务")))))
        val organized = OrganizedChecklist("", emptyList(), emptyList(), emptyList())
        val (updated, count) = checklist.appendOrganized(organized, "没有任务", "待办清单")
        assertEquals(0, count)
        assertEquals(checklist, updated)
    }
}
