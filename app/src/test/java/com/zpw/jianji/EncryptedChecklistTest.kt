package com.zpw.jianji

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.database.BlockEntity
import com.zpw.jianji.core.checklist.ChecklistCodec
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.EncryptedPayload
import com.zpw.jianji.core.security.RecordCrypto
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
    private fun databaseFiles(name: String): List<File> {
        val dbFile = context.getDatabasePath(name)
        return listOf(dbFile, File(dbFile.path + "-wal"), File(dbFile.path + "-shm")).filter { it.exists() }
    }
    private fun containsUtf8(file: File, marker: String): Boolean {
        val needle = marker.toByteArray(Charsets.UTF_8)
        val bytes = file.readBytes()
        if (needle.isEmpty()) return true
        for (start in 0..(bytes.size - needle.size)) {
            var matches = true
            for (offset in needle.indices) {
                if (bytes[start + offset] != needle[offset]) { matches = false; break }
            }
            if (matches) return true
        }
        return false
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
            val markers = listOf("秘密标题", "秘密说明", "秘密购物组", "秘密牛奶", "秘密备注", "秘密原始语音")
            val dbFilesBefore = databaseFiles(name)
            assertTrue(
                "阳性对照失败：加密前数据库应能检出明文字节",
                markers.all { marker -> dbFilesBefore.any { containsUtf8(it, marker) } }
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

            databaseFiles(name).forEach { file ->
                markers.forEach { marker ->
                    assertFalse("数据库 UTF-8 明文残留：$marker", containsUtf8(file, marker))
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

    @Test fun encryptRejectsInvalidDocumentBeforeCleanup() = runBlocking {
        val name = "encrypted-checklist-preflight-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val secure = SecureRecords(context, repository)
        val password = "checklist-password-123".toCharArray()
        val sentinels = listOf(
            File(context.noBackupFilesDir, "backup-work/sentinel.txt"),
            File(context.cacheDir, "shared-records/sentinel.txt"),
            File(context.noBackupFilesDir, "preview-images/sentinel.txt")
        )
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(sample())), 0)
            db.records().insertBlocks(listOf(BlockEntity(saved.id, 1, "second-block", null, null, ChecklistCodec.encode(sample().copy(id = "second-block")))))
            sentinels.forEach { it.parentFile?.mkdirs(); it.writeText("must survive preflight failure") }

            var rejected = false
            try { secure.encrypt(repository.get(saved.id)!!, password) } catch (_: Exception) { rejected = true }
            assertTrue("多个 Checklist 必须在清理前被拒绝", rejected)
            sentinels.forEach { assertTrue("预检查失败不能清理 ${it.path}", it.exists()) }
        } finally {
            sentinels.forEach { it.delete() }
            password.fill('\u0000')
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun v2DocumentRejectsDuplicateAndWrongTypeFields() = runBlocking {
        val name = "encrypted-checklist-json-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val secure = SecureRecords(context, repository)
        val password = "checklist-password-123".toCharArray()
        val cipherFiles = mutableSetOf<File>()
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("todo", null, title = "秘密标题", blocks = listOf(sample())), 0)
            val sealed = secure.encrypt(saved, password)
            remember(sealed, cipherFiles)
            val payload = EncryptedPayload.parse(sealed.encryptedPayload!!)
            val crypto = RecordCrypto(File(context.noBackupFilesDir, "record-images"))
            val plain = crypto.decryptBytes(payload.document, password, "todo:document")
            val raw = String(plain, Charsets.UTF_8).also { plain.fill(0) }

            fun installDocument(document: String) {
                val envelope = crypto.encryptBytes(document.toByteArray(Charsets.UTF_8), password, "todo:document")
                cipherFiles.add(File(context.noBackupFilesDir, "record-images/${envelope.fileName}"))
                val badPayload = EncryptedPayload(payload.contextId, envelope, payload.images, version = 2).toJson()
                db.openHelper.writableDatabase.execSQL(
                    "UPDATE RecordEntity SET encryptedPayload=? WHERE id=?",
                    arrayOf(badPayload, "todo")
                )
            }

            val duplicate = raw.replaceFirst("{", """{"title":"重复",""")
            assertNotEquals("测试构造的重复字段必须改变文档", raw, duplicate)
            installDocument(duplicate)
            var duplicateRejected = false
            try { secure.unlock(repository.get("todo")!!, password).close() } catch (_: Exception) { duplicateRejected = true }
            assertTrue("v2 文档重复字段必须拒绝", duplicateRejected)

            val wrongType = raw.replaceFirst("\"title\":\"秘密标题\"", "\"title\":123")
            assertNotEquals("测试构造的错误类型必须改变文档", raw, wrongType)
            installDocument(wrongType)
            var typeRejected = false
            try { secure.unlock(repository.get("todo")!!, password).close() } catch (_: Exception) { typeRejected = true }
            assertTrue("v2 文档错误类型必须拒绝", typeRejected)
        } finally {
            password.fill('\u0000')
            cipherFiles.forEach { it.delete() }
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun cleanupFailedSealKeepsReferencedAndUncertainFiles() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repository = repo(db)
        val secure = SecureRecords(context, repository)
        val password = "checklist-password-123".toCharArray()
        var referencedFile: File? = null
        var orphanFile: File? = null
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(sample())), 0)
            val sealed = secure.encrypt(saved, password)
            val payload = EncryptedPayload.parse(sealed.encryptedPayload!!)
            val docFile = File(context.noBackupFilesDir, "record-images/${payload.document.fileName}")
            referencedFile = docFile
            assertTrue(docFile.isFile)

            // The committed record references this ciphertext: it must survive a failed-save cleanup attempt.
            secure.cleanupFailedSeal(listOf(payload.document))
            assertTrue("数据库仍引用的密文不能删除", docFile.isFile)

            val crypto = RecordCrypto(File(context.noBackupFilesDir, "record-images"))
            val orphan = crypto.encryptBytes("orphan".toByteArray(), password, "orphan:test")
            val orphanPath = File(context.noBackupFilesDir, "record-images/${orphan.fileName}")
            orphanFile = orphanPath
            assertTrue(orphanPath.isFile)
            secure.cleanupFailedSeal(listOf(orphan))
            assertFalse("无引用的新密文可以回收", orphanPath.exists())

            // If the database cannot be queried, the safer choice is to retain the file.
            secure.cleanupFailedSeal(listOf(payload.document)) { error("database unavailable") }
            assertTrue("数据库状态不确定时必须保留密文", docFile.isFile)
        } finally {
            password.fill('\u0000')
            referencedFile?.delete()
            orphanFile?.delete()
            runCatching { db.close() }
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

            var multiChecklistRejected = false
            try {
                secure.saveUnlocked(
                    sealed, "秘密标题",
                    listOf(checklist.copy(id = "second-block"), checklist.copy(id = "third-block")),
                    emptyMap(), password
                )
            } catch (_: Exception) { multiChecklistRejected = true }
            assertTrue("加密保存必须遵守单清单约束", multiChecklistRejected)
            assertEquals(sealed, repository.get("todo"))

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
