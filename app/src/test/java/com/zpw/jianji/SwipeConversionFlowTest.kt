package com.zpw.jianji

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.zpw.jianji.ui.*
import com.zpw.jianji.prototype.*
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class SwipeConversionFlowTest {
    @get:Rule val compose = createComposeRule()
    @Test fun swipesAndTabClicksStayInSync() {
        compose.setContent { JianjiTheme { JianjiApp() } }
        compose.onNodeWithText("随手记").assertIsSelected()
        compose.onNodeWithTag("home-pager").performTouchInput { swipeLeft() }
        compose.onNodeWithText("日记").assertIsSelected()
        compose.onNodeWithContentDescription("写今天的日记").assertExists()
        compose.onNodeWithTag("home-pager").performTouchInput { swipeRight() }
        compose.onNodeWithText("随手记").assertIsSelected()
        compose.onNodeWithContentDescription("新建随手记").assertExists()
        compose.onNodeWithText("日记").performClick()
        compose.onNodeWithText("日记").assertIsSelected()
        compose.onNodeWithTag("entry-list").performTouchInput { swipeUp() }
        compose.onNodeWithText("日记").assertIsSelected()
    }
    @Test fun menuConversionCanCancelThenAppendWithoutLosingEitherRecord() {
        val state = PrototypeState()
        val note = state.entries.first { it.date == null }
        val original = state.entries.first { it.date == state.today }
        compose.setContent { JianjiTheme { JianjiApp(state) } }
        compose.onNodeWithText(note.title).performClick()
        compose.onNodeWithText("更多").performClick()
        compose.onNodeWithText("转成日记").performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertTrue(state.entries.contains(note)); assertTrue(state.entries.contains(original)) }
        compose.onNodeWithText("更多").performClick()
        compose.onNodeWithText("转成日记").performClick()
        compose.onNodeWithText("追加到当天日记").performClick()
        compose.runOnIdle {
            assertFalse(state.entries.contains(note))
            assertEquals(original.title, state.active!!.title)
            assertTrue(state.active!!.body.contains(note.body))
        }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("日记").assertIsSelected()
        compose.onNodeWithTag("home-pager").performTouchInput { swipeRight() }
        compose.onNodeWithText(note.title).assertDoesNotExist()
    }
}
