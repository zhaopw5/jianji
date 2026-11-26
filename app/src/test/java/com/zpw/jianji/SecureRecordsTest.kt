package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.*
import com.zpw.jianji.prototype.*
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SecureRecordsTest {
    @Test fun encryptedLifecycleKeepsPlaintextOutOfRowsAndRotatesPassword() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "se-${UUID.randomUUID().toString().take(8)}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repository = RecordRepository(db) { images.file(it) }
        val service = SecureRecords(context, repository)
        val password = "first-password-123".toCharArray()
        val replacement = "second-password-456".toCharArray()
        val token = "${UUID.randomUUID()}.png"
        val source = images.file(token)
        source.parentFile!!.mkdirs()
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        source.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        val bytes = source.readBytes()
        try {
            service.setup(password)
            val initial = repository.save(PreviewEntry(UUID.randomUUID().toString(), null, title = "secret title", blocks = listOf(DocumentBlock.Text("secret body"), DocumentBlock.Picture(token))), 0)
            val sealed = service.encrypt(initial, password)
            // Text/picture-only records stay on v1 so pre-existing encrypted records remain readable.
            assertEquals(1, EncryptedPayload.parse(sealed.encryptedPayload!!).version)
            assertFalse(source.exists())
            val row = db.records().records().single()
            assertEquals("", row.title)
            assertTrue(db.records().blocks(row.id).isEmpty())
            assertNotNull(row.encryptedPayload)
            assertFalse(row.encryptedPayload!!.contains("secret"))
            assertEquals("", repository.get(row.id)!!.body)
            assertTrue(repository.get(row.id)!!.blocks.isEmpty())
            val dbFile = context.getDatabasePath(name)
            listOf(dbFile, java.io.File(dbFile.path + "-wal")).filter { it.exists() }.forEach {
                val raw = it.readBytes().toString(Charsets.ISO_8859_1)
                assertFalse("ordinary database pages retain secret title", raw.contains("secret title"))
                assertFalse("ordinary database pages retain secret body", raw.contains("secret body"))
            }
            var rejected = false
            try { service.unlock(sealed, "wrong-password".toCharArray()).close() } catch (_: Exception) { rejected = true }
            assertTrue(rejected)
            assertEquals(sealed, repository.get(row.id))
            // A stale unseal must not leave any plaintext attachment behind.
            val beforeFiles = source.parentFile!!.listFiles()!!.map { it.name }.toSet()
            rejected = false
            try { service.removeEncryption(sealed.copy(revision = 0), password) } catch (_: Exception) { rejected = true }
            assertTrue(rejected)
            assertEquals(beforeFiles, source.parentFile!!.listFiles()!!.map { it.name }.toSet())
            assertEquals(sealed, repository.get(row.id))
            val edited = service.unlock(sealed, password).use { unlocked ->
                assertEquals("secret title", unlocked.record.title)
                assertEquals("secret body", unlocked.record.body)
                assertArrayEquals(bytes, unlocked.images.getValue(token))
                service.saveUnlocked(sealed, "edited title", listOf(DocumentBlock.Text("edited body"), DocumentBlock.Picture(token)), unlocked.images, password)
            }
            service.unlock(edited, password).use { assertEquals("edited body", it.record.body) }
            assertEquals(1, service.changePassword(password, replacement))
            val rotated = repository.get(row.id)!!
            rejected = false
            try { service.unlock(rotated, password).close() } catch (_: Exception) { rejected = true }
            assertTrue(rejected)
            val activeFiles = repository.referencedAttachments()
            assertTrue(source.parentFile!!.listFiles()!!.filter { it.name.endsWith(".bin") }.all { it.name in activeFiles })
            service.unlock(rotated, replacement).use { assertEquals("edited title", it.record.title) }
            val plain = service.removeEncryption(rotated, replacement)
            assertFalse(plain.locked)
            assertNull(plain.encryptedPayload)
            assertEquals("edited body", plain.body)
            val picture = plain.document().filterIsInstance<DocumentBlock.Picture>().single()
            assertArrayEquals(bytes, images.file(picture.fileName).readBytes())
        } finally { password.fill('\u0000'); replacement.fill('\u0000'); db.close(); context.deleteDatabase(name) }
    }
}
