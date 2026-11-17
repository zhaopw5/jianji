package com.zpw.jianji

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.zpw.jianji.ui.*
import org.junit.rules.RuleChain
import org.junit.Before
import com.zpw.jianji.feature.editor.RecordState
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrototypeFlowTest {
    val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(FreshRecordStorage()).around(compose)

    @Test fun draftIsSavedBeforeReturningToList() {
        val state = compose.freshRecordState()
        compose.setContent { JianjiTheme { JianjiApp(state) } }
        compose.onNodeWithText("随手记").performClick()
        compose.onNodeWithContentDescription("新建随手记").performClick()
        compose.onNodeWithTag("editor-body").performTextInput("只用来试试界面的文字")
        compose.awaitRecordCondition { state.saveStatus == "已保存" }
        compose.onNodeWithText("已保存").assertExists()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.awaitRecordCondition { state.page == com.zpw.jianji.prototype.Page.HOME }
        compose.onNodeWithText("只用来试试界面的文字").assertExists()
    }

    @Test fun encryptedSampleCannotExposeOrUnlockContent() {
        val state = compose.freshRecordState()
        compose.setContent { JianjiTheme { JianjiApp(state) } }
        compose.onNodeWithText("日记").performClick()
        compose.onNodeWithTag("entry-list").performScrollToNode(hasText("这篇日记已加密"))
        compose.onNodeWithText("这篇日记已加密").performClick()
        compose.onNodeWithText("锁定状态预览").assertExists()
        compose.onNodeWithTag("editor-body").assertDoesNotExist()
        compose.onNodeWithText("真实加密将在后续版本接入，此示例不含私密正文。").assertExists()
    }
}
