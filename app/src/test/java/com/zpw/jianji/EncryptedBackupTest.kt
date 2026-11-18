package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.export.*
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.*
import com.zpw.jianji.prototype.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EncryptedBackupTest {
    @Test fun mixedBackupRestoresCiphertextAndUnlocksWithOriginalPassword() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val names = List(2) { "eb-${UUID.randomUUID().toString().take(8)}.db" }
        val databases = names.map { Room.databaseBuilder(context, JianjiDatabase::class.java, it).allowMainThreadQueries().build() }
        val images = LocalImages(context)
        val repositories = databases.map { RecordRepository(it) { name -> images.file(name) } }
        val password = "backup-password-123".toCharArray()
        val token = "${UUID.randomUUID()}.png"
        val picture = images.file(token).apply { parentFile!!.mkdirs() }
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
        val expectedImage = picture.readBytes()
        val staging = File(context.cacheDir, "backup-test-${UUID.randomUUID()}")
        try {
            val secure = SecureRecords(context, repositories[0])
            secure.setup(password)
            val source = repositories[0].save(PreviewEntry(UUID.randomUUID().toString(), null, title = "private-title-marker", blocks = listOf(DocumentBlock.Text("private-body-marker"), DocumentBlock.Picture(token))), 0)
            val sealed = secure.encrypt(source, password)
            repositories[0].save(PreviewEntry(UUID.randomUUID().toString(), null, title = "ordinary", blocks = listOf(DocumentBlock.Text("public text"))), 0)
            val output = ByteArrayOutputStream()
            BackupEngine(context, repositories[0]).export(output, "test")
            val bytes = output.toByteArray()
            val json = JSONObject(bytes.toString(Charsets.UTF_8))
            assertEquals(2, json.getInt("schemaVersion"))
            assertFalse(bytes.toString(Charsets.UTF_8).contains("private-title-marker"))
            assertFalse(bytes.toString(Charsets.UTF_8).contains("private-body-marker"))
            BackupCodec.read(bytes.inputStream(), staging).use { decoded ->
                assertEquals(2, decoded.records.size)
                val locked = decoded.records.single { it.locked }
                assertEquals(sealed.encryptedPayload, locked.encryptedPayload)
                assertTrue(locked.blocks.isEmpty())
                assertEquals(2, decoded.attachments.size)
            }
            val tampered = JSONObject(json.toString())
            tampered.getJSONArray("attachments").getJSONObject(0).put("sha256", "0".repeat(64))
            var rejected = false
            try { BackupCodec.read(tampered.toString().byteInputStream(), staging).close() } catch (_: IllegalArgumentException) { rejected = true }
            assertTrue(rejected)
            val target = BackupEngine(context, repositories[1])
            target.prepare(bytes.inputStream()).use { plan -> assertEquals(2, target.apply(plan, emptySet(), "test")) }
            val restored = repositories[1].get(sealed.id)!!
            assertTrue(restored.locked)
            assertNotEquals(EncryptedPayload.parse(sealed.encryptedPayload!!).document.fileName, EncryptedPayload.parse(restored.encryptedPayload!!).document.fileName)
            SecureRecords(context, repositories[1]).unlock(restored, password).use { unlocked ->
                assertEquals("private-title-marker", unlocked.record.title)
                assertEquals("private-body-marker", unlocked.record.body)
                assertArrayEquals(expectedImage, unlocked.images.getValue(token))
            }
        } finally {
            password.fill('\u0000'); databases.forEach { it.close() }; names.forEach { context.deleteDatabase(it) }; staging.deleteRecursively()
        }
    }

    @Test fun schemaOneOrdinaryRecordRemainsReadable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(context.cacheDir, "legacy-backup-${UUID.randomUUID()}")
        val raw = """{"schemaVersion":1,"appVersion":"old","exportedAt":0,"records":[{"id":"legacy","date":null,"title":"old title","createdAt":0,"updatedAt":0,"revision":0,"locked":false,"blocks":[{"id":"text","type":"text","text":"old body"}]}],"attachments":[]}"""
        try { BackupCodec.read(raw.byteInputStream(), directory).use { assertEquals("old body", it.records.single().body); assertNull(it.records.single().encryptedPayload) } }
        finally { directory.deleteRecursively() }
    }
}
