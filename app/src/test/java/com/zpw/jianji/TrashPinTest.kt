package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.search.LocalSearch
import com.zpw.jianji.core.security.CipherEnvelope
import com.zpw.jianji.core.security.EncryptedPayload
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
            assertTrue(repo.permanentlyDelete("note", trashed.revision))
            assertTrue("共用图片仍被其他记录引用时不能删除", images.file(token).isFile)
            val trashed2 = repo.trash("note2", second.revision)
            assertTrue(repo.permanentlyDelete("note2", trashed2.revision))
            assertFalse("无引用后才清理附件", images.file(token).isFile)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun failedDatabaseDeleteKeepsRecordAndFile() = runBlocking {
        val name = "trash-failure-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        try {
            val token = image()
            val saved = repo.save(PreviewEntry("note", null, blocks = listOf(DocumentBlock.Picture(token))), 0)
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_delete BEFORE DELETE ON RecordEntity BEGIN SELECT RAISE(ABORT, 'injected'); END"
            )
            try { repo.permanentlyDelete("note", saved.revision); fail("数据库删除失败时不能返回成功") } catch (_: Exception) { }
            assertNotNull("事务失败后记录必须保留", repo.get("note"))
            assertTrue("事务失败后图片必须保留", images.file(token).isFile)
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_delete")
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun encryptedDeleteDoesNotRemoveOtherCiphertextOrVerifier() = runBlocking {
        val name = "trash-cipher-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        val secure = SecureRecords(context, repo)
        val password = "test-password-123".toCharArray()
        try {
            secure.setup(password.copyOf())
            val one = repo.save(PreviewEntry("one", null, blocks = listOf(DocumentBlock.Picture(image()))), 0)
            val two = repo.save(PreviewEntry("two", null, blocks = listOf(DocumentBlock.Picture(image()))), 0)
            val sealedOne = secure.encrypt(one, password.copyOf())
            val sealedTwo = secure.encrypt(two, password.copyOf())
            val twoEnvelopes = EncryptedPayload.parse(sealedTwo.encryptedPayload!!).envelopes()
            val verifierFile = CipherEnvelope.fromJson(JSONObject(db.records().password()!!.verifier)).fileName

            val trashed = repo.trash(sealedOne.id, sealedOne.revision)
            assertTrue(repo.permanentlyDelete(trashed.id, trashed.revision))
            secure.cleanupUnreferencedCiphertext()

            secure.unlock(repo.get(sealedTwo.id)!!, password.copyOf()).use { unlocked ->
                assertEquals(1, unlocked.record.document().filterIsInstance<DocumentBlock.Picture>().size)
            }
            assertTrue("密码验证文件必须保留", File(context.noBackupFilesDir, "record-images/$verifierFile").isFile)
            assertTrue("其他加密记录密文文件必须保留", twoEnvelopes.all { File(context.noBackupFilesDir, "record-images/${it.fileName}").isFile })
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
