package com.zpw.jianji

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.zpw.jianji.feature.checklist.ChecklistCardSummary
import com.zpw.jianji.feature.checklist.ChecklistReadView
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.ui.JianjiTheme
import org.junit.Assert.assertEquals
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
}
