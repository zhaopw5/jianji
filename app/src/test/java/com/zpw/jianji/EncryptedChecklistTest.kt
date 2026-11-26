package com.zpw.jianji

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.EncryptedPayload
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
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
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class EncryptedChecklistTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { LocalImages(context).file(it) }
    private fun sample() = DocumentBlock.Checklist(
        id = "block-1",
        sourceText = "秘密原始语音",
        groups = listOf(
            ChecklistGroup("group-1", "秘密购物组", listOf(
                ChecklistItem("item-1", "秘密牛奶", completed = false, note = "秘密备注"),
                ChecklistItem("item-2", "秘密面包", completed = true)
            )),
            ChecklistGroup("group-2", "秘密工作", listOf(ChecklistItem("item-3", "秘密日报")))
        )
    )
    private fun remember(entry: PreviewEntry, files: MutableSet<File>) {
        entry.encryptedPayload?.let { raw ->
            EncryptedPayload.parse(raw).envelopes().forEach { envelope ->
                files.add(File(context.noBackupFilesDir, "record-images/${envelope.fileName}"))
            }
        }
    }

    @Test fun checklistV2EncryptsWithoutPlaintextAndRoundTrips() = runBlocking {
        val name = "encrypted-checklist-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val secure = SecureRecords(context, repository)
        val password = "checklist-password-123".toCharArray()
        val cipherFiles = mutableSetOf<File>()
        try {
            secure.setup(password)
            val checklist = sample()
            val saved = repository.save(
                PreviewEntry("todo", null, title = "秘密标题", blocks = listOf(DocumentBlock.Text("秘密说明"), checklist)),
                0
            )
            val sealed = secure.encrypt(saved, password)
            remember(sealed, cipherFiles)
            assertEquals(2, EncryptedPayload.parse(sealed.encryptedPayload!!).version)

            val row = db.records().records().single { it.id == "todo" }
            assertEquals("", row.title)
            assertTrue(db.records().blocks(row.id).isEmpty())
            assertFalse(row.encryptedPayload!!.contains("秘密"))

            val locked = repository.get("todo")!!
            assertTrue(locked.locked)
            assertTrue(locked.blocks.isEmpty())
            assertEquals("", locked.body)

            val dbFile = context.getDatabasePath(name)
            listOf(dbFile, File(dbFile.path + "-wal"), File(dbFile.path + "-shm")).filter { it.exists() }.forEach { file ->
                val raw = file.readBytes().toString(Charsets.ISO_8859_1)
                listOf("秘密标题", "秘密说明", "秘密购物组", "秘密牛奶", "秘密备注", "秘密原始语音").forEach { marker ->
                    assertFalse("数据库明文残留：$marker", raw.contains(marker))
                }
            }

            var wrongRejected = false
            try { secure.unlock(sealed, "wrong-password-123".toCharArray()).close() }
            catch (_: Exception) { wrongRejected = true }
            assertTrue("错误密码必须失败", wrongRejected)

            secure.unlock(sealed, password).use { unlocked ->
                assertEquals("秘密标题", unlocked.record.title)
                val decoded = unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>().single()
                assertEquals(checklist, decoded)
                assertEquals("秘密原始语音", decoded.sourceText)
                assertEquals(listOf("group-1", "group-2"), decoded.groups.map { it.id })
                assertEquals(listOf(false, true), decoded.groups[0].items.map { it.completed })
                assertEquals("秘密备注", decoded.groups[0].items[0].note)
            }

            val downgraded = JSONObject(sealed.encryptedPayload!!).put("version", 1).toString()
            var downgradeRejected = false
            try { secure.unlock(sealed.copy(encryptedPayload = downgraded), password).close() }
            catch (_: Exception) { downgradeRejected = true }
            assertTrue("v1 文档不能含 Checklist", downgradeRejected)

            val documentFile = File(
                context.noBackupFilesDir,
                "record-images/${EncryptedPayload.parse(sealed.encryptedPayload!!).document.fileName}"
            )
            val original = documentFile.readBytes()
            try {
                val tampered = original.copyOf()
                val at = tampered.size / 2
                tampered[at] = (tampered[at].toInt() xor 1).toByte()
                documentFile.writeBytes(tampered)
                var tamperedRejected = false
                try { secure.unlock(sealed, password).close() } catch (_: Exception) { tamperedRejected = true }
                assertTrue("密文篡改必须失败", tamperedRejected)
            } finally {
                documentFile.writeBytes(original)
            }
        } finally {
            password.fill('\u0000')
            cipherFiles.forEach { it.delete() }
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun checklistV2SurvivesEditPasswordChangeAndRemoveEncryption() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repository = repo(db)
        val secure = SecureRecords(context, repository)
        val password = "checklist-password-123".toCharArray()
        val replacement = "replacement-password-456".toCharArray()
        val cipherFiles = mutableSetOf<File>()
        try {
            secure.setup(password)
            val checklist = sample()
            val saved = repository.save(PreviewEntry("todo", null, title = "秘密标题", blocks = listOf(checklist)), 0)
            val sealed = secure.encrypt(saved, password)
            remember(sealed, cipherFiles)

            val edited = checklist.copy(groups = checklist.groups.map { group ->
                group.copy(items = group.items.map { item ->
                    if (item.id == "item-1") item.copy(text = "改后牛奶", completed = true) else item
                })
            })
            val editedEntry = secure.saveUnlocked(sealed, "秘密标题", listOf(DocumentBlock.Text("改后说明"), edited), emptyMap(), password)
            remember(editedEntry, cipherFiles)
            assertEquals(2, EncryptedPayload.parse(editedEntry.encryptedPayload!!).version)
            secure.unlock(editedEntry, password).use { unlocked ->
                assertEquals(edited, unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>().single())
            }

            secure.changePassword(password, replacement)
            var oldRejected = false
            try { secure.unlock(repository.get("todo")!!, password).close() } catch (_: Exception) { oldRejected = true }
            assertTrue("改密后旧密码必须失败", oldRejected)

            val rotated = repository.get("todo")!!
            remember(rotated, cipherFiles)
            secure.unlock(rotated, replacement).use { unlocked ->
                assertEquals("改后牛奶", unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>()
                    .single().groups[0].items[0].text)
            }

            val plain = secure.removeEncryption(rotated, replacement)
            assertFalse(plain.locked)
            assertNull(plain.encryptedPayload)
            assertEquals(edited, plain.document().filterIsInstance<DocumentBlock.Checklist>().single())
            val reloaded = repository.get("todo")!!
            assertFalse(reloaded.locked)
            assertEquals(edited, reloaded.document().filterIsInstance<DocumentBlock.Checklist>().single())
        } finally {
            password.fill('\u0000')
            replacement.fill('\u0000')
            cipherFiles.forEach { it.delete() }
            db.close()
        }
    }
}
