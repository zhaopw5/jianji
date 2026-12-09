package com.zpw.jianji

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import com.zpw.jianji.ui.*
import com.zpw.jianji.prototype.*
import org.junit.rules.RuleChain
import org.junit.Before
import com.zpw.jianji.feature.editor.RecordState
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w320dp-h640dp-mdpi")
class SmallScreenTest {
    val compose = createComposeRule()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(FreshRecordStorage()).around(compose)
    @Test fun mainActionsFitAtLargeFontAndDeleteRequiresConfirmation() {
        val state = compose.freshRecordState()
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 1.5f)) {
                JianjiTheme { JianjiApp(state) }
            }
        }
        listOf("简记", "AI 助手", "日记", "随手记").forEach {
            val node = compose.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode()
            assertTrue("$it stays within the screen", node.boundsInRoot.left >= 0 && node.boundsInRoot.right <= 320)
        }
        compose.onNodeWithText("随手记").performClick()
        compose.onNodeWithText("一个小小的想法").performClick()
        compose.onNodeWithText("更多").performClick()
        compose.onNodeWithText("放入回收站").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("一个小小的想法").assertExists()
        compose.onNodeWithText("更多").performClick()
        compose.onNodeWithText("放入回收站").performClick()
        compose.onNodeWithText("确认放入回收站").performClick()
        compose.awaitRecordCondition { !state.busy && state.entries.none { it.title == "一个小小的想法" } }
        compose.onNodeWithText("一个小小的想法").assertDoesNotExist()
    }
}
