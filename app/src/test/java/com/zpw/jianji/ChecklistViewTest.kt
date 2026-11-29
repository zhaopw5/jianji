package com.zpw.jianji

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.zpw.jianji.core.ai.OrganizedChecklist
import com.zpw.jianji.core.ai.OrganizedItem
import com.zpw.jianji.core.ai.OrganizedSection
import com.zpw.jianji.feature.ai.AiOrganizePreviewContent
import com.zpw.jianji.feature.checklist.ChecklistCardSummary
import com.zpw.jianji.feature.checklist.ChecklistEditor
import com.zpw.jianji.feature.checklist.ChecklistReadView
import com.zpw.jianji.feature.editor.SensitiveContentGate
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.ui.JianjiTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChecklistViewTest {
    @get:Rule val compose = createComposeRule()

    private fun checklist() = DocumentBlock.Checklist(
        id = "checklist",
        sourceText = "原始语音内容",
        groups = listOf(ChecklistGroup("group", "工作", listOf(
            ChecklistItem("i1", "第一项", note = "备注"),
            ChecklistItem("i2", "第二项", completed = true)
        )))
    )

    @Test fun readViewShowsProgressAndTogglesCheckbox() {
        var overrides by mutableStateOf<Map<String, Boolean>>(emptyMap())
        compose.setContent {
            JianjiTheme {
                ChecklistReadView(
                    checklist = checklist(),
                    overrides = overrides,
                    enabled = true,
                    onToggle = { blockId, itemId, completed -> overrides = overrides + ("$blockId:$itemId" to completed) }
                )
            }
        }
        compose.onNodeWithText("已完成 1/2 项").assertExists()
        compose.onNodeWithText("第一项").assertExists()
        compose.onNodeWithText("备注：备注").assertExists()
        compose.onNodeWithText("原始语音记录：原始语音内容").assertDoesNotExist()
        compose.onNodeWithTag("checklist-source-toggle").performClick()
        compose.onNodeWithText("原始语音记录：原始语音内容").assertExists()
        compose.onNodeWithTag("checklist-checkbox-i1").performClick()
        compose.runOnIdle { assertEquals(true, overrides["checklist:i1"]) }
        compose.onNodeWithText("已完成 2/2 项").assertExists()
    }

    @Test fun cardSummaryShowsTitleAndProgressWithoutItems() {
        compose.setContent { JianjiTheme { ChecklistCardSummary(checklist()) } }
        compose.onNodeWithText("工作 · 已完成 1/2 项").assertExists()
        compose.onNodeWithText("第一项").assertDoesNotExist()
    }

    @Test fun checklistEditorRejectsTooLongInputWithVisibleLimit() {
        var checklist by mutableStateOf(DocumentBlock.Checklist(
            id = "checklist",
            groups = listOf(ChecklistGroup("group", "", listOf(ChecklistItem("item", ""))))
        ))
        compose.setContent {
            JianjiTheme {
                ChecklistEditor(
                    checklist = checklist,
                    enabled = true,
                    onAddGroup = {},
                    onDeleteGroup = {},
                    onRenameGroup = { id, title -> checklist = checklist.copy(groups = checklist.groups.map { if (it.id == id) it.copy(title = title) else it }) },
                    onAddItem = {},
                    onDeleteItem = {},
                    onUpdateItemText = { id, text -> checklist = checklist.copy(groups = checklist.groups.map { group -> group.copy(items = group.items.map { if (it.id == id) it.copy(text = text) else it }) }) },
                    onUpdateItemNote = { id, note -> checklist = checklist.copy(groups = checklist.groups.map { group -> group.copy(items = group.items.map { if (it.id == id) it.copy(note = note.ifBlank { null }) else it }) }) },
                    onToggleItem = { _, _ -> }
                )
            }
        }
        compose.onNodeWithTag("checklist-group-title-group").performTextReplacement("x".repeat(201))
        compose.onNodeWithText("分组标题最多 200 个字符，本次输入未保存。").assertExists()
        compose.runOnIdle { assertEquals("", checklist.groups.single().title) }
        compose.onNodeWithTag("checklist-edit-text-item").performTextReplacement("x".repeat(501))
        compose.onNodeWithText("事项文字最多 500 个字符，本次输入未保存。").assertExists()
        compose.runOnIdle { assertEquals("", checklist.groups.single().items.single().text) }
        compose.onNodeWithTag("checklist-edit-note-item").performTextReplacement("x".repeat(501))
        compose.onNodeWithText("备注最多 500 个字符，本次输入未保存。").assertExists()
        compose.runOnIdle { assertEquals(null, checklist.groups.single().items.single().note) }
    }

    @Test fun sensitiveGateHidesAllContentBeforeLockCompletes() {
        var hidden by mutableStateOf(true)
        compose.setContent {
            JianjiTheme { SensitiveContentGate(hidden) { androidx.compose.material3.Text("私密正文") } }
        }
        compose.onNodeWithText("内容已隐藏").assertExists()
        compose.onNodeWithText("私密正文").assertDoesNotExist()
        compose.runOnIdle { hidden = false }
        compose.onNodeWithText("私密正文").assertExists()
    }

    @Test fun aiPreviewDisablesSaveWhenNoTasks() {
        val preview = OrganizedChecklist("空", emptyList(), emptyList(), emptyList())
        compose.setContent {
            JianjiTheme {
                AiOrganizePreviewContent(preview, "原始文字", onCancel = {}, onSave = { _, _, _ -> })
            }
        }
        compose.onNodeWithTag("ai-organize-save").assertIsNotEnabled()
        compose.onNodeWithText("没有可执行任务。取消后可保留原随手记；不会保存空清单。").assertExists()
    }

    @Test fun aiPreviewSaveReturnsEditedChecklist() {
        var savedTitle: String? = null
        var savedChecklist: DocumentBlock.Checklist? = null
        val preview = OrganizedChecklist(
            title = "原标题",
            sections = listOf(OrganizedSection("工作", listOf(OrganizedItem("写报告")))),
            referenceNotes = emptyList(),
            uncertainItems = emptyList()
        )
        compose.setContent {
            JianjiTheme {
                AiOrganizePreviewContent(preview, "原始文字", onCancel = {}, onSave = { title, checklist, _ ->
                    savedTitle = title
                    savedChecklist = checklist
                })
            }
        }
        compose.onNodeWithTag("ai-organize-title").performTextReplacement("新标题")
        compose.onNodeWithTag("ai-organize-save").assertIsEnabled().performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("新标题", savedTitle)
            assertEquals("写报告", savedChecklist!!.groups.single().items.single().text)
            assertFalse(savedChecklist!!.groups.single().items.single().completed)
        }
    }

    @Test fun checklistEditorAddsEditsAndDeletesContent() {
        var checklist by mutableStateOf(DocumentBlock.Checklist(
            id = "checklist",
            groups = listOf(ChecklistGroup("group", "", listOf(ChecklistItem("item", ""))))
        ))
        var sequence = 0
        compose.setContent {
            JianjiTheme {
                ChecklistEditor(
                    checklist = checklist,
                    enabled = true,
                    onAddGroup = { checklist = checklist.copy(groups = checklist.groups + ChecklistGroup("group-extra")) },
                    onDeleteGroup = { id -> checklist = checklist.copy(groups = checklist.groups.filterNot { it.id == id }) },
                    onRenameGroup = { id, title -> checklist = checklist.copy(groups = checklist.groups.map { if (it.id == id) it.copy(title = title) else it }) },
                    onAddItem = { groupId ->
                        checklist = checklist.copy(groups = checklist.groups.map {
                            if (it.id == groupId) it.copy(items = it.items + ChecklistItem("item-${++sequence}")) else it
                        })
                    },
                    onDeleteItem = { id ->
                        checklist = checklist.copy(groups = checklist.groups.map { it.copy(items = it.items.filterNot { item -> item.id == id }) })
                    },
                    onUpdateItemText = { id, text ->
                        checklist = checklist.copy(groups = checklist.groups.map { group -> group.copy(items = group.items.map { if (it.id == id) it.copy(text = text) else it }) })
                    },
                    onUpdateItemNote = { id, note ->
                        checklist = checklist.copy(groups = checklist.groups.map { group -> group.copy(items = group.items.map { if (it.id == id) it.copy(note = note.ifBlank { null }) else it }) })
                    },
                    onToggleItem = { id, completed ->
                        checklist = checklist.copy(groups = checklist.groups.map { group -> group.copy(items = group.items.map { if (it.id == id) it.copy(completed = completed) else it }) })
                    }
                )
            }
        }
        compose.onNodeWithTag("checklist-group-title-group").performTextReplacement("工作")
        compose.onNodeWithTag("checklist-edit-text-item").performTextReplacement("牛奶")
        compose.onNodeWithTag("checklist-edit-note-item").performTextReplacement("低脂")
        compose.runOnIdle {
            assertEquals("工作", checklist.groups.single().title)
            assertEquals("牛奶", checklist.groups.single().items.single().text)
            assertEquals("低脂", checklist.groups.single().items.single().note)
        }
        compose.onNodeWithTag("checklist-add-item-group").performClick()
        compose.onNodeWithTag("checklist-add-group").performClick()
        compose.runOnIdle {
            assertEquals(2, checklist.groups.size)
            assertEquals(2, checklist.groups.first().items.size)
        }
        compose.onNodeWithTag("checklist-delete-item-item").performClick()
        compose.onNodeWithTag("checklist-delete-group-group-extra").performClick()
        compose.runOnIdle {
            assertEquals(1, checklist.groups.size)
            assertEquals(1, checklist.groups.single().items.size)
        }
    }
}
