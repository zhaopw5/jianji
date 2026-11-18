package com.zpw.jianji

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModelProvider
import com.zpw.jianji.prototype.*
import org.junit.rules.RuleChain
import org.junit.Before
import com.zpw.jianji.feature.editor.RecordState
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageEditorFlowTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(FreshRecordStorage()).around(compose)
    @Before fun awaitRecords() { compose.awaitRecordCondition { ViewModelProvider(compose.activity)[RecordState::class.java].ready } }
    @Test fun importedImageStaysBetweenTextAndSurvivesRecreationAndConversion() {
        val state = ViewModelProvider(compose.activity)[RecordState::class.java]
        compose.onNodeWithContentDescription("新建随手记").performClick()
        compose.onNodeWithTag("editor-body").performTextInput("散步时看到的树影。回家后继续写。")
        compose.runOnIdle {
            state.draftTitle = "午后的光"
            val first = state.draftBlocks.first() as DocumentBlock.Text
            state.updateText(first.id, TextFieldValue(first.text, TextRange(9)))
            state.focusedTextId = first.id
        }
        val picture = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        canvas.drawColor(Color.rgb(231, 237, 220))
        val paint = Paint().apply { color = Color.rgb(85, 122, 96) }
        canvas.drawCircle(320f, 170f, 110f, paint)
        canvas.drawRect(305f, 200f, 335f, 360f, paint)
        val bytes = ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        picture.recycle()
        val uri = Uri.parse("content://test/inline-image.png")
        shadowOf(compose.activity.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))
        compose.runOnIdle { state.importPicture(compose.activity, uri) }
        compose.waitUntil(10000) { shadowOf(Looper.getMainLooper()).idle(); !state.imageBusy }
        compose.runOnIdle { assertEquals(1, state.draftBlocks.pictureCount()) }
        compose.waitUntil(10000) { shadowOf(Looper.getMainLooper()).idle(); compose.onAllNodesWithContentDescription("记录图片，点击查看大图").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("记录图片，点击查看大图").performScrollTo().assertIsDisplayed()
        compose.awaitRecordCondition { state.saveStatus == "已保存" }
        compose.activityRule.scenario.recreate()
        compose.runOnIdle { assertEquals(1, state.draftBlocks.pictureCount()) }
        compose.onNodeWithContentDescription("返回").performClick()
        compose.awaitRecordCondition { state.page == Page.HOME && !state.busy }
        compose.onNodeWithText("午后的光").performClick()
        compose.awaitRecordCondition { state.page == Page.READ }
        compose.waitUntil(10000) { shadowOf(Looper.getMainLooper()).idle(); compose.onAllNodesWithContentDescription("记录图片，点击查看大图").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("散步时看到的树影。").assertExists()
        compose.onNodeWithText("回家后继续写。").assertExists()
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(shot))
            File("build/screenshots/14-inline-image.png").apply { parentFile?.mkdirs() }.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            shot.recycle()
        }
        compose.onNodeWithContentDescription("记录图片，点击查看大图").performClick()
        compose.onNodeWithText("图片预览").assertExists()
        compose.onNode(hasContentDescription("返回") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("更多").performClick()
        compose.onNodeWithText("转成日记").performClick()
        compose.onNodeWithText("追加到当天日记").performClick()
        compose.awaitRecordCondition { !state.busy && state.active?.date != null }
        compose.runOnIdle { assertEquals(1, state.active!!.document().pictureCount()) }
        compose.onNodeWithText("编辑").performClick()
        compose.onNodeWithText("移除图片").performScrollTo().performClick()
        compose.onNodeWithText("取消").performClick()
        compose.runOnIdle { assertEquals(1, state.draftBlocks.pictureCount()) }
        compose.onNodeWithText("移除图片").performClick()
        compose.onNodeWithText("确认移除").performClick()
        compose.runOnIdle { assertEquals(0, state.draftBlocks.pictureCount()); assertTrue(state.draftBody.contains("散步时看到的树影。回家后继续写。")) }
    }
}
