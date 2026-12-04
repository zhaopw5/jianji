package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.search.LocalSearch
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TrashPinTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun image(): String {
        val name = UUID.randomUUID().toString() + ".png"
        val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        LocalImages(context).file(name).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return name
    }

    @Test fun pinTrashRestoreAndSearchExclusion() = runBlocking {
        val name = "trash-pin-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repo = RecordRepository(db) { LocalImages(context).file(it) }
        try {
            val saved = repo.save(PreviewEntry("note", null, title = "可见标题", blocks = listOf(DocumentBlock.Text("正文"))), 0)
            val pinned = repo.setPinned("note", true, saved.revision)
            assertTrue(pinned.isPinned)
            assertEquals(1, LocalSearch.search(repo.list(), "正文").size)

            val trashed = repo.trash("note", pinned.revision)
            assertNotNull(trashed.trashedAt)
            assertEquals(0, LocalSearch.search(repo.list(), "正文").size)
            val restored = repo.restoreFromTrash("note", trashed.revision)
            assertNull(restored.trashedAt)
            assertEquals(1, LocalSearch.search(repo.list(), "正文").size)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun permanentDeleteOnlyRemovesUnreferencedAttachment() = runBlocking {
        val name = "trash-file-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        try {
            val token = image()
            val first = repo.save(PreviewEntry("note", null, blocks = listOf(DocumentBlock.Picture(token))), 0)
            val second = repo.save(PreviewEntry("note2", null, blocks = listOf(DocumentBlock.Picture(token))), 0)
            val trashed = repo.trash("note", first.revision)
            repo.permanentlyDelete("note", trashed.revision)
            assertTrue("共用图片仍被其他记录引用时不能删除", images.file(token).isFile)
            val trashed2 = repo.trash("note2", second.revision)
            repo.permanentlyDelete("note2", trashed2.revision)
            assertFalse("无引用后才清理附件", images.file(token).isFile)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
