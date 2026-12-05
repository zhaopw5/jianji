package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.export.BackupCodec
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.prototype.pictureCount
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ImageProductionTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val images get() = LocalImages(context)

    private fun imageName(): String {
        val name = UUID.randomUUID().toString() + ".png"
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        images.file(name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return name
    }

    private fun fourteenPictures() = (1..14).map { DocumentBlock.Picture(imageName()) }

    private fun repo(db: JianjiDatabase) = RecordRepository(db) { images.file(it) }

    @Test fun productionRepositorySavesFourteenPictures() = runBlocking {
        val dbName = "images-14-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, dbName).allowMainThreadQueries().build()
        val repository = repo(db)
        try {
            val blocks = fourteenPictures() + DocumentBlock.Text("十四张图片")
            val entry = PreviewEntry("fourteen", null, blocks = blocks)
            val saved = repository.save(entry, 0)
            assertEquals(14, repository.get(saved.id)!!.document().pictureCount())
            assertEquals(1, repository.get(saved.id)!!.document().filterIsInstance<DocumentBlock.Text>().size)
        } finally { db.close(); context.deleteDatabase(dbName) }
    }

    @Test fun encryptedRecordWithFourteenPicturesLocksAndUnlocks() = runBlocking {
        val dbName = "images-enc-14-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, dbName).allowMainThreadQueries().build()
        val repository = repo(db)
        val secure = SecureRecords(context, repository)
        val password = "test-password-123".toCharArray()
        try {
            secure.setup(password.copyOf())
            val entry = PreviewEntry("encrypted-fourteen", null, blocks = fourteenPictures())
            val saved = repository.save(entry, 0)
            val sealed = secure.encrypt(saved, password.copyOf())
            assertTrue(repository.get(sealed.id)!!.locked)
            assertEquals(0, repository.get(sealed.id)!!.document().pictureCount())
            secure.unlock(sealed, password.copyOf()).use { unlocked ->
                assertEquals(14, unlocked.record.document().pictureCount())
                assertEquals(14, unlocked.images.size)
            }
        } finally { db.close(); context.deleteDatabase(dbName) }
    }

    @Test fun schemaFourBackupRoundTripsFourteenPictures() {
        val blocks = fourteenPictures() + DocumentBlock.Text("备份图片")
        val entry = PreviewEntry("backup-fourteen", null, blocks = blocks, isPinned = true)
        val output = ByteArrayOutputStream().also {
            BackupCodec.write(listOf(entry), images::file, it, "test")
        }.toByteArray()
        val staging = File(context.cacheDir, "image-backup-test")
        BackupCodec.read(output.inputStream(), staging).use { decoded ->
            val restored = decoded.records.single()
            assertEquals(14, restored.document().pictureCount())
            assertEquals(14, decoded.attachments.size)
            assertTrue(restored.isPinned)
        }
    }

    @Test fun backupEngineRestoresFourteenPicturesIntoEmptyRoom() = runBlocking {
        val sourceName = "images-engine-source-${UUID.randomUUID()}.db"
        val targetName = "images-engine-target-${UUID.randomUUID()}.db"
        val sourceDb = Room.databaseBuilder(context, JianjiDatabase::class.java, sourceName).allowMainThreadQueries().build()
        val targetDb = Room.databaseBuilder(context, JianjiDatabase::class.java, targetName).allowMainThreadQueries().build()
        val sourceRepo = repo(sourceDb)
        val targetRepo = repo(targetDb)
        val sourceEngine = com.zpw.jianji.core.export.BackupEngine(context, sourceRepo)
        val targetEngine = com.zpw.jianji.core.export.BackupEngine(context, targetRepo)
        try {
            val pictures = fourteenPictures()
            val originalNames = pictures.map { it.fileName }
            val originalHashes = originalNames.map { BackupCodec.hash(images.file(it)) }
            val saved = sourceRepo.save(PreviewEntry("engine-fourteen", null, blocks = pictures + DocumentBlock.Text("完整恢复"), isPinned = true), 0)
            assertTrue(saved.isPinned)
            val output = ByteArrayOutputStream()
            sourceEngine.export(output, "test")
            val plan = targetEngine.prepare(output.toByteArray().inputStream())
            try {
                assertEquals(1, targetEngine.apply(plan, emptySet(), "test"))
            } finally { plan.close() }
            val restored = targetRepo.get("engine-fourteen")!!
            assertEquals(14, restored.document().pictureCount())
            val restoredPictures = restored.document().filterIsInstance<DocumentBlock.Picture>()
            assertEquals(originalHashes, restoredPictures.map { BackupCodec.hash(images.file(it.fileName)) })
            assertEquals("完整恢复", restored.document().filterIsInstance<DocumentBlock.Text>().last().text)
        } finally {
            sourceDb.close(); targetDb.close()
            context.deleteDatabase(sourceName); context.deleteDatabase(targetName)
        }
    }
}
