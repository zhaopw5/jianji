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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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

    @Test fun pendingImageCleanupPersistsAndRetriesAfterRepositoryRebuild() = runBlocking {
        val name = "trash-persist-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        try {
            val token = image()
            val saved = repo.save(PreviewEntry("note", null, blocks = listOf(DocumentBlock.Picture(token))), 0)
            val path = images.file(token)
            assertTrue(path.delete())
            assertTrue(path.mkdir())
            File(path, "block").writeText("x")
            val trashed = repo.trash("note", saved.revision)
            assertFalse(repo.permanentlyDelete("note", trashed.revision))
            assertTrue(repo.pendingCleanupFiles().contains(token))

            val rebuilt = RecordRepository(db) { images.file(it) }
            assertTrue("重启/重建 Repository 后仍能看到待清理任务", rebuilt.pendingCleanupFiles().contains(token))
            path.deleteRecursively()
            assertTrue(rebuilt.retryPendingCleanup())
            assertTrue(rebuilt.pendingCleanupFiles().isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun retryDoesNotDeleteFileReferencedAgain() = runBlocking {
        val name = "trash-reref-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        try {
            val token = image()
            repo.save(PreviewEntry("note", null, blocks = listOf(DocumentBlock.Picture(token))), 0)
            val journal = File(images.file(token).parentFile, ".pending-attachment-cleanup.json")
            journal.writeText("[\"$token\"]")
            assertTrue(repo.retryPendingCleanup())
            assertTrue("仍被记录引用的图片不能删除", images.file(token).isFile)
            assertTrue(repo.pendingCleanupFiles().isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun ciphertextCleanupFailurePersistsForRetryWithoutTouchingVerifier() = runBlocking {
        val name = "trash-cipher-retry-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        val secure = SecureRecords(context, repo)
        val password = "test-password-123".toCharArray()
        try {
            secure.setup(password.copyOf())
            val record = repo.save(PreviewEntry("note", null, blocks = listOf(DocumentBlock.Text("秘密"))), 0)
            val sealed = secure.encrypt(record, password.copyOf())
            val candidates = EncryptedPayload.parse(sealed.encryptedPayload!!).envelopes().map { it.fileName }.toSet()
            val trashed = repo.trash(sealed.id, sealed.revision)
            assertTrue(repo.permanentlyDelete(trashed.id, trashed.revision) { bins -> secure.addPendingCiphertextCleanup(bins) })
            val target = File(context.noBackupFilesDir, "record-images/${candidates.first()}")
            target.delete()
            assertTrue(target.mkdir())
            File(target, "block").writeText("x")
            assertFalse(secure.cleanupUnreferencedCiphertext())
            assertTrue("清理失败必须保留待清理状态", secure.pendingCiphertextCleanup().isNotEmpty())
            val rebuilt = SecureRecords(context, repo)
            target.deleteRecursively()
            assertTrue(rebuilt.retryPendingCiphertextCleanup())
            val verifier = CipherEnvelope.fromJson(JSONObject(db.records().password()!!.verifier)).fileName
            assertTrue("密码验证文件必须保留", File(context.noBackupFilesDir, "record-images/$verifier").isFile)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun journalWriteFailurePreventsDatabaseDelete() = runBlocking {
        val name = "trash-journal-fail-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        try {
            val token = image()
            val saved = repo.save(PreviewEntry("note", null, blocks = listOf(DocumentBlock.Picture(token))), 0)
            val parentFile = File(context.cacheDir, "journal-parent-${UUID.randomUUID()}")
            parentFile.writeText("not a directory")
            repo.cleanupJournalOverride = File(parentFile, "cleanup.json")
            try { repo.permanentlyDelete("note", saved.revision); fail("日志写入失败时不能删库") } catch (_: Exception) { }
            assertNotNull("日志写入失败后记录必须保留", repo.get("note"))
            assertTrue("日志写入失败后图片必须保留", images.file(token).isFile)
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun corruptCleanupJournalIsNotTreatedAsEmpty() {
        val name = "trash-journal-corrupt-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        val journal = File(images.file("00000000-0000-0000-0000-000000000000.png").parentFile, ".pending-attachment-cleanup.json")
        try {
            journal.writeText("{broken")
            try { repo.pendingCleanupFiles(); fail("损坏日志不能返回空集合") } catch (_: Exception) { }
        } finally { journal.delete(); db.close(); context.deleteDatabase(name) }
    }

    @Test fun corruptCipherCleanupJournalIsNotTreatedAsEmpty() {
        val name = "trash-cipher-corrupt-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        val secure = SecureRecords(context, repo)
        val journal = File(context.noBackupFilesDir, "record-images/.pending-ciphertext-cleanup.json")
        try {
            journal.parentFile?.mkdirs()
            journal.writeText("{broken")
            try { secure.pendingCiphertextCleanup(); fail("损坏密文日志不能返回空集合") } catch (_: Exception) { }
        } finally { journal.delete(); db.close(); context.deleteDatabase(name) }
    }

    @Test fun encryptedDeleteWritesCipherJournalBeforeDatabaseDelete() = runBlocking {
        val name = "trash-cipher-pre-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        val secure = SecureRecords(context, repo)
        val password = "test-password-123".toCharArray()
        try {
            secure.setup(password.copyOf())
            val record = repo.save(PreviewEntry("note", null, blocks = listOf(DocumentBlock.Text("秘密"))), 0)
            val sealed = secure.encrypt(record, password.copyOf())
            val trashed = repo.trash(sealed.id, sealed.revision)
            assertTrue(repo.permanentlyDelete(trashed.id, trashed.revision) { bins -> secure.addPendingCiphertextCleanup(bins) })
            assertTrue("DB 删除时密文日志必须已经存在", secure.pendingCiphertextCleanup().isNotEmpty())
            assertTrue(secure.cleanupUnreferencedCiphertext())
            assertTrue(secure.pendingCiphertextCleanup().isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun concurrentDeletesRetainBothImageCandidates() = runBlocking {
        val name = "trash-concurrent-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        val journal = File(images.file("00000000-0000-0000-0000-000000000000.png").parentFile, ".pending-attachment-cleanup.json")
        var firstToken = ""
        var secondToken = ""
        try {
            firstToken = image(); secondToken = image()
            val first = repo.save(PreviewEntry("one", null, blocks = listOf(DocumentBlock.Picture(firstToken))), 0)
            val second = repo.save(PreviewEntry("two", null, blocks = listOf(DocumentBlock.Picture(secondToken))), 0)
            listOf(firstToken, secondToken).forEach { token ->
                val path = images.file(token); path.delete(); path.mkdir(); File(path, "block").writeText("x")
            }
            val firstTrashed = repo.trash("one", first.revision)
            val secondTrashed = repo.trash("two", second.revision)
            coroutineScope {
                listOf(
                    async { repo.permanentlyDelete("one", firstTrashed.revision) },
                    async { repo.permanentlyDelete("two", secondTrashed.revision) }
                ).awaitAll()
            }
            val pending = repo.pendingCleanupFiles()
            assertTrue("两个失败候选都不能丢失", pending.containsAll(setOf(firstToken, secondToken)))
            val rebuilt = RecordRepository(db) { images.file(it) }
            assertTrue(rebuilt.pendingCleanupFiles().containsAll(setOf(firstToken, secondToken)))
        } finally {
            journal.delete()
            if (firstToken.isNotEmpty()) images.file(firstToken).deleteRecursively()
            if (secondToken.isNotEmpty()) images.file(secondToken).deleteRecursively()
            db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun concurrentEncryptedDeletesRetainBothCipherCandidates() = runBlocking {
        val name = "trash-concurrent-cipher-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        val secure = SecureRecords(context, repo)
        val password = "test-password-123".toCharArray()
        val cipherJournal = File(context.noBackupFilesDir, "record-images/.pending-ciphertext-cleanup.json")
        try {
            secure.setup(password.copyOf())
            val first = repo.save(PreviewEntry("one", null, blocks = listOf(DocumentBlock.Text("一"))), 0)
            val second = repo.save(PreviewEntry("two", null, blocks = listOf(DocumentBlock.Text("二"))), 0)
            val third = repo.save(PreviewEntry("third", null, blocks = listOf(DocumentBlock.Text("三"))), 0)
            val sealedFirst = secure.encrypt(first, password.copyOf())
            val sealedSecond = secure.encrypt(second, password.copyOf())
            val sealedThird = secure.encrypt(third, password.copyOf())
            val firstNames = EncryptedPayload.parse(sealedFirst.encryptedPayload!!).envelopes().map { it.fileName }.toSet()
            val secondNames = EncryptedPayload.parse(sealedSecond.encryptedPayload!!).envelopes().map { it.fileName }.toSet()
            val firstTrashed = repo.trash(sealedFirst.id, sealedFirst.revision)
            val secondTrashed = repo.trash(sealedSecond.id, sealedSecond.revision)
            coroutineScope {
                listOf(
                    async { repo.permanentlyDelete(firstTrashed.id, firstTrashed.revision) { bins -> secure.addPendingCiphertextCleanup(bins) } },
                    async { repo.permanentlyDelete(secondTrashed.id, secondTrashed.revision) { bins -> secure.addPendingCiphertextCleanup(bins) } }
                ).awaitAll()
            }
            assertTrue("两个密文候选都不能丢失", secure.pendingCiphertextCleanup().containsAll(firstNames + secondNames))
            secure.cleanupUnreferencedCiphertext()
            secure.unlock(repo.get(sealedThird.id)!!, password.copyOf()).use { assertEquals("三", it.record.document().filterIsInstance<DocumentBlock.Text>().single().text) }
        } finally {
            cipherJournal.delete()
            db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun concurrentDeleteAndRetryDoNotLoseCandidate() = runBlocking {
        val name = "trash-concurrent-retry-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val images = LocalImages(context)
        val repo = RecordRepository(db) { images.file(it) }
        val journal = File(images.file("00000000-0000-0000-0000-000000000000.png").parentFile, ".pending-attachment-cleanup.json")
        var token = ""
        try {
            token = image()
            val saved = repo.save(PreviewEntry("note", null, blocks = listOf(DocumentBlock.Picture(token))), 0)
            val path = images.file(token); path.delete(); path.mkdir(); File(path, "block").writeText("x")
            val trashed = repo.trash("note", saved.revision)
            coroutineScope {
                listOf(
                    async { repo.permanentlyDelete("note", trashed.revision) },
                    async { repo.retryPendingCleanup() }
                ).awaitAll()
            }
            assertTrue(repo.pendingCleanupFiles().contains(token))
        } finally {
            journal.delete(); if (token.isNotEmpty()) images.file(token).deleteRecursively()
            db.close(); context.deleteDatabase(name)
        }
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
            assertTrue(repo.permanentlyDelete(trashed.id, trashed.revision) { bins -> secure.addPendingCiphertextCleanup(bins) })
            secure.cleanupUnreferencedCiphertext()

            secure.unlock(repo.get(sealedTwo.id)!!, password.copyOf()).use { unlocked ->
                assertEquals(1, unlocked.record.document().filterIsInstance<DocumentBlock.Picture>().size)
            }
            assertTrue("密码验证文件必须保留", File(context.noBackupFilesDir, "record-images/$verifierFile").isFile)
            assertTrue("其他加密记录密文文件必须保留", twoEnvelopes.all { File(context.noBackupFilesDir, "record-images/${it.fileName}").isFile })
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
