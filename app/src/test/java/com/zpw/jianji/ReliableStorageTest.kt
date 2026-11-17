package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.runBlocking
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
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.YearMonth
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReliableStorageTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            if (System.nanoTime() > deadline) fail("等待本地保存超时")
            Thread.sleep(10)
        }
    }
    private fun newDb(name: String) = Room.databaseBuilder(context, JianjiDatabase::class.java, name).build()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { LocalImages(context).file(it) }
    private fun photo(): String {
        val bitmap = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(); bitmap.recycle()
        val uri = Uri.parse("content://test/" + UUID.randomUUID())
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))
        return LocalImages(context).importImage(uri)
    }
    @Test fun autosaveReopensTextPicturesAndEditorWithoutExplicitExit() {
        context.getSharedPreferences("record-ui", Context.MODE_PRIVATE).edit().clear().commit()
        val name = "reopen-${UUID.randomUUID()}.db"
        var db = newDb(name)
        val vmStore = ViewModelStore()
        val state = RecordState(context, repo(db)); vmStore.put("record", state)
        await { state.ready }; assertTrue(state.entries.isEmpty())
        state.newEntry(null); state.draftTitle = "永久测试"
        val textId = state.draftBlocks.first().id
        state.updateText(textId, TextFieldValue("图前图后", TextRange(2)))
        val image = photo(); state.addPicture(image, textId, 2)
        await { state.saveStatus == "已保存" }
        val id = state.active!!.id
        // No finishEditing: simulate a lost process by dropping the controller and reopening its file DB.
        vmStore.clear(); db.close()
        db = newDb(name)
        val reopenedStore = ViewModelStore()
        val restored = RecordState(context, repo(db)); reopenedStore.put("record", restored)
        await { restored.ready }
        assertEquals(id, restored.active!!.id)
        assertEquals(Page.EDIT, restored.page)
        assertEquals("永久测试", restored.draftTitle)
        assertEquals(1, restored.draftBlocks.pictureCount())
        assertEquals("图前", (restored.draftBlocks[0] as DocumentBlock.Text).text)
        assertEquals("图后", (restored.draftBlocks[2] as DocumentBlock.Text).text)
        assertNotNull(LocalImages(context).decode(image))
        assertEquals("已保存", restored.saveStatus)
        reopenedStore.clear(); db.close(); context.deleteDatabase(name)
    }
    @Test fun fastTypingBackAndMissingImageFailureDoNotLosePreviousVersion() {
        context.getSharedPreferences("record-ui", Context.MODE_PRIVATE).edit().clear().commit()
        val name = "typing-${UUID.randomUUID()}.db"; val db = newDb(name); val repository = repo(db)
        val owner = ViewModelStore(); val state = RecordState(context, repository); owner.put("vm", state)
        await { state.ready }; state.newEntry(null)
        repeat(25) { state.draftBody = "版本 $it" }
        state.finishEditing()
        await { state.page == Page.HOME && !state.busy }
        val record = runBlocking { repository.list().single() }
        assertEquals("版本 24", record.body)
        state.open(record); state.edit()
        state.addPicture(UUID.randomUUID().toString() + ".jpg", state.draftBlocks.first().id, 2)
        state.finishEditing()
        await { state.saveError != null && !state.busy }
        assertEquals(Page.EDIT, state.page)
        assertEquals("保存失败", state.saveStatus)
        assertEquals(record, runBlocking { repository.get(record.id) })
        state.removeDraftPicture(state.draftBlocks.filterIsInstance<DocumentBlock.Picture>().single().id)
        state.retrySave(); await { state.saveStatus == "已保存" }
        assertEquals("版本 24", runBlocking { repository.get(record.id)!!.body })
        owner.clear(); db.close(); context.deleteDatabase(name)
    }
    @Test fun durableFilesSurviveStoreRecreationAndRecoveryKeepsReferencedAndLegacy() {
        val images = LocalImages(context); val name = photo(); val unused = photo()
        val old = System.currentTimeMillis() - 8L * 86400000
        images.file(name).setLastModified(old); images.file(unused).setLastModified(old)
        val legacyDir = File(context.noBackupFilesDir, "preview-images/${UUID.randomUUID()}").apply { mkdirs() }
        val legacyName = UUID.randomUUID().toString() + ".png"
        images.file(name).copyTo(File(legacyDir, legacyName))
        LocalImages(context).recover(setOf(name))
        assertTrue(images.file(name).exists()); assertFalse(images.file(unused).exists())
        assertTrue(File(legacyDir, legacyName).exists())
        assertTrue(LocalImages(context).legacyNames().contains(legacyName))
        assertEquals(legacyName, images.copyLegacy(legacyName))
        assertTrue(images.file(legacyName).exists()); assertTrue(File(legacyDir, legacyName).exists())
    }
    @Test fun exitBlocksLatePictureDeletionAndTyping() {
        context.getSharedPreferences("record-ui", Context.MODE_PRIVATE).edit().clear().commit()
        val name = "exit-${UUID.randomUUID()}.db"; val db = newDb(name); val repository = repo(db)
        val owner = ViewModelStore(); val state = RecordState(context, repository); owner.put("vm", state)
        await { state.ready }; state.newEntry(null); state.draftTitle = "原始标题"
        val image = photo(); state.addPicture(image, state.draftBlocks.first().id, 0)
        val imageId = state.draftBlocks.filterIsInstance<DocumentBlock.Picture>().single().id
        state.finishEditing()
        assertTrue(state.busy)
        state.removeDraftPicture(imageId); state.draftTitle = "不能写入的迟到修改"
        await { !state.busy && state.page == Page.HOME }
        val saved = runBlocking { repository.list().single() }
        assertEquals("原始标题", saved.title); assertEquals(1, saved.document().pictureCount())
        owner.clear(); db.close(); context.deleteDatabase(name)
    }
    @Test fun conflictCanSaveDraftSeparatelyWithoutOverwritingOtherVersion() {
        context.getSharedPreferences("record-ui", Context.MODE_PRIVATE).edit().clear().commit()
        val name = "conflict-${UUID.randomUUID()}.db"; val db = newDb(name); val repository = repo(db)
        val owner = ViewModelStore(); val state = RecordState(context, repository); owner.put("vm", state)
        await { state.ready }; state.newEntry(null); state.draftBody = "原记录"
        await { state.saveStatus == "已保存" }
        val old = state.active!!
        val external = runBlocking { repository.save(old.copy(title = "另一个编辑的修改"), old.revision) }
        state.draftBody = "本次尚未保存的文字"
        state.retrySave(); await { state.saveConflict && !state.saveBusy }
        state.saveConflictAsNote(); await { state.saveStatus == "已保存" }
        assertNotEquals(old.id, state.active!!.id)
        assertEquals("本次尚未保存的文字", state.active!!.body)
        assertEquals(external, runBlocking { repository.get(old.id) })
        owner.clear(); db.close(); context.deleteDatabase(name)
    }
    @Test fun dateAndSectionSurviveControllerRestartWithoutMovingOpenDiaryAtMidnight() {
        context.getSharedPreferences("record-ui", Context.MODE_PRIVATE).edit().clear().commit()
        var instant = Instant.parse("2026-11-17T15:59:00Z")
        val clock = object : Clock() {
            override fun getZone() = ZoneId.of("Asia/Shanghai")
            override fun withZone(zone: ZoneId): Clock = Clock.fixed(instant, zone)
            override fun instant() = instant
        }
        val name = "midnight-${UUID.randomUUID()}.db"; var db = newDb(name)
        val owner = ViewModelStore(); val state = RecordState(context, repo(db), clock); owner.put("vm", state)
        await { state.ready }; state.section = Section.DIARY; state.month = YearMonth.of(2025, 2); state.newEntry()
        val date = state.active!!.date
        instant = Instant.parse("2026-11-17T16:01:00Z"); state.refreshToday()
        state.draftBody = "日期固定"; state.finishEditing(); await { !state.busy && state.page == Page.HOME }
        assertEquals(date, state.entries.single().date)
        assertEquals(YearMonth.from(date), state.month)
        owner.clear(); db.close(); db = newDb(name)
        val nextOwner = ViewModelStore(); val next = RecordState(context, repo(db), clock); nextOwner.put("vm", next)
        await { next.ready }; assertEquals(Section.DIARY, next.section); next.newEntry()
        assertEquals(date!!.plusDays(1), next.active!!.date)
        nextOwner.clear(); db.close(); context.deleteDatabase(name)
    }
}
