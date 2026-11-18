package com.zpw.jianji

import android.net.Uri
import android.os.Looper
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.feature.settings.BackupViewModel
import com.zpw.jianji.prototype.PreviewEntry
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackupUiTest {
    val compose = createAndroidComposeRule<MainActivity>()
    @get:Rule val rules: RuleChain = RuleChain.outerRule(FreshRecordStorage(false)).around(compose)
    @Test fun documentExportCancelPreviewAndConfirmedRestore() {
        val state = ViewModelProvider(compose.activity)[RecordState::class.java]
        val backup = ViewModelProvider(compose.activity)[BackupViewModel::class.java]
        compose.awaitRecordCondition { state.ready }
        val original = runBlocking { state.repository.save(PreviewEntry("ui-backup", null, title = "备份测试", body = "中文 😀"), 0) }
        compose.onNodeWithContentDescription("设置").performClick()
        compose.onNodeWithText("数据管理").performClick()
        compose.onNodeWithText("导出完整 JSON 备份").assertIsDisplayed()
        compose.onNodeWithText("选择备份并预览恢复").assertIsDisplayed()
        val bytes = ByteArrayOutputStream(); val uri = Uri.parse("content://test/backup.json")
        shadowOf(compose.activity.contentResolver).registerOutputStream(uri, bytes)
        compose.runOnIdle { backup.export(null, "json") }; assertEquals(0, bytes.size())
        compose.runOnIdle { backup.export(uri, "json") }
        compose.awaitRecordCondition { !backup.busy }
        compose.runOnIdle { assertTrue(backup.status!!.startsWith("导出成功")) }
        assertTrue(bytes.size() > 0)
        runBlocking { state.repository.delete(original.id, original.revision) }
        shadowOf(compose.activity.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes.toByteArray()))
        compose.runOnIdle { backup.prepare(uri) }
        compose.awaitRecordCondition { !backup.busy && backup.plan != null }
        assertTrue(runBlocking { state.repository.list().isEmpty() })
        compose.onNodeWithText("恢复预览").assertExists()
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val shot = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); view.draw(Canvas(shot))
            File("build/screenshots/15-restore-preview.png").apply { parentFile?.mkdirs() }.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }; shot.recycle()
        }
        compose.onNodeWithText("确认恢复").performClick()
        compose.onNodeWithText("取消").performClick()
        assertTrue(runBlocking { state.repository.list().isEmpty() })
        compose.onNodeWithText("确认恢复").performClick()
        compose.onNodeWithText("开始恢复").performClick()
        compose.awaitRecordCondition { !backup.busy && backup.plan == null }
        assertEquals("中文 😀", runBlocking { state.repository.get(original.id)!!.body })
        compose.onNodeWithText("恢复完成：写入 1 条记录。", substring = true).assertExists()
    }
    @Test fun textExportPreservesUtf8() {
        val state = ViewModelProvider(compose.activity)[RecordState::class.java]
        val backup = ViewModelProvider(compose.activity)[BackupViewModel::class.java]
        compose.awaitRecordCondition { state.ready }
        val record = PreviewEntry("share-test", null, title = "标题", body = "中文 😀\n第二行")
        val uri = Uri.parse("content://test/record.txt"); val output = ByteArrayOutputStream()
        shadowOf(compose.activity.contentResolver).registerOutputStream(uri, output)
        compose.runOnIdle { backup.pendingTextRecord = record; backup.export(uri, "txt") }
        compose.awaitRecordCondition { !backup.busy }
        assertTrue(output.toString("UTF-8").contains("中文 😀\n第二行"))
        compose.runOnIdle { assertTrue(backup.status!!.startsWith("导出成功")) }
        // Android FileProvider root matching uses Android path separators; its real URI roundtrip
        // belongs in BackupShareProviderTest on a device, not a Windows host shadow.

    }
}
