package com.zpw.jianji

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.rules.RuleChain
import org.junit.Before
import com.zpw.jianji.feature.editor.RecordState
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenRenderTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(FreshRecordStorage()).around(compose)
    private fun screenshot(name: String) {
        compose.waitForIdle()
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            File("build/screenshots/$name.png").apply { parentFile?.mkdirs() }.outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }
    @Before fun awaitRecords() { compose.awaitRecordCondition { ViewModelProvider(compose.activity)[RecordState::class.java].ready } }
    @Test fun conversionDialogPreview() {
        compose.onNodeWithText("一个小小的想法").performClick()
        compose.onNodeWithText("更多").performClick()
        compose.onNodeWithText("转成日记").assertIsDisplayed()
        compose.runOnIdle {
            val view = android.view.inspector.WindowInspector.getGlobalWindowViews().last()
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            File("build/screenshots/13-more-menu.png").apply { parentFile?.mkdirs() }.outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
        compose.onNodeWithText("转成日记").performClick()
        compose.onNodeWithText("追加到当天日记").assertIsDisplayed()
        compose.runOnIdle {
            val view = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bitmap))
            File("build/screenshots/12-convert.png").apply { parentFile?.mkdirs() }.outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }
    @Test fun browseAllPagesAndRestoreDraftAcrossActivityRecreation() {
        compose.onNodeWithText("随手记").assertIsSelected()
        compose.onNodeWithText("日记").performClick()
        screenshot("01-diary")
        compose.onNodeWithContentDescription("上个月").performClick()
        compose.onNodeWithText("这个月还没有记录").assertExists()
        screenshot("02-empty")
        compose.onNodeWithContentDescription("下个月").performClick()
        compose.onNodeWithText("把日子过得慢一点").performClick()
        screenshot("03-reading")
        compose.onNodeWithText("编辑").performClick()
        compose.onNodeWithTag("editor-body").performTextReplacement("旋转后仍在的试用文字")
        compose.awaitRecordCondition { ViewModelProvider(compose.activity)[RecordState::class.java].saveStatus == "已保存" }
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("旋转后仍在的试用文字").assertExists()
        screenshot("04-editor")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.awaitRecordCondition { ViewModelProvider(compose.activity)[RecordState::class.java].page == com.zpw.jianji.prototype.Page.READ }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("这篇日记已加密").performClick()
        screenshot("05-locked")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("随手记").performClick()
        screenshot("06-quicknotes")
        compose.onNodeWithText("AI 助手").performClick()
        screenshot("07-ai")
        compose.onNodeWithText("AI 配置").performClick()
        screenshot("08-config")
        compose.onNodeWithText("API Key").performScrollTo().assertExists()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("想聊些什么").performTextInput("测试")
        compose.onNodeWithText("发送").performClick()
        compose.onNodeWithText("请先在连接配置中保存服务、模型和密钥。").assertExists()
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithContentDescription("设置").performClick()
        screenshot("09-settings")
        compose.onNodeWithText("数据管理").performClick()
        screenshot("10-data")
        compose.onNodeWithContentDescription("返回").performClick()
        compose.onNodeWithText("隐私与安全").performClick()
        screenshot("11-privacy")
    }
}
