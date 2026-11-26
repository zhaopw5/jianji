package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.database.RecordEntity
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.EncryptedPayload
import com.zpw.jianji.core.security.PasswordGroupMismatchException
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.Page
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.prototype.pictureCount
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EncryptedEditingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 90_000_000_000
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            if (System.nanoTime() > deadline) fail("等待加密保存超时")
            Thread.sleep(10)
        }
    }
    private fun newDb(name: String) = Room.databaseBuilder(context, JianjiDatabase::class.java, name).build()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { LocalImages(context).file(it) }
    private fun pngBytes(): ByteArray {
        val bitmap = Bitmap.createBitmap(24, 12, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray().also { bitmap.recycle() }
    }
    private fun pngUri(bytes: ByteArray): Uri {
        val uri = Uri.parse("content://test/" + UUID.randomUUID())
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))
        return uri
    }
    private fun plainImage(): String {
        val bitmap = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray(); bitmap.recycle()
        return LocalImages(context).importImage(pngUri(bytes))
    }
    private fun imageDir() = File(context.noBackupFilesDir, "record-images")
    private fun plaintextImageCount() = imageDir().listFiles().orEmpty().count { it.isFile && (it.name.endsWith(".jpg") || it.name.endsWith(".png")) }
    private fun ciphertextNames() = imageDir().listFiles().orEmpty().filter { it.name.endsWith(".bin") }.map { it.name }.toSet()

    @Test fun normalizeImageReturnsBytesWithoutWritingAPlaintextFile() {
        val before = plaintextImageCount()
        val normalized = LocalImages(context).normalizeImage(pngUri(pngBytes()))
        assertEquals(".png", normalized.extension)
        assertTrue(normalized.bytes.size > 8)
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(normalized.bytes, 0, normalized.bytes.size, bounds)
        assertEquals(24, bounds.outWidth); assertEquals(12, bounds.outHeight)
        assertEquals(before, plaintextImageCount())
    }

    @Test fun pickerReturnAfterLockReauthenticatesAndEncryptsNewPicture() {
        context.getSharedPreferences("record-ui", Context.MODE_PRIVATE).edit().clear().commit()
        val name = "ee-${UUID.randomUUID().toString().take(8)}"
        val db = newDb(name); val repository = repo(db)
        val owner = ViewModelStore(); val state = RecordState(context, repository); owner.put("vm", state)
        val password = "first-password-123".toCharArray()
        try {
            await { state.ready }
            state.securityAction("setup", password.copyOf(), password.copyOf()); await { !state.securityBusy && state.passwordConfigured }
            state.newEntry(null); state.draftTitle = "加密插图"
            val firstText = state.draftBlocks.first().id
            state.updateText(firstText, TextFieldValue("前文", TextRange(1)))
            state.addPicture(plainImage(), firstText, 1)
            await { state.saveStatus == "已保存" }
            state.draftTitle = "加密插图标题"
            await { state.saveStatus == "已保存" }
            state.finishEditing(); await { state.page == Page.HOME && !state.busy }
            val record = runBlocking { repository.list().single() }
            state.open(record); state.securityAction("encrypt", password.copyOf()); await { !state.securityBusy }
            val locked = runBlocking { repository.get(record.id)!! }
            assertTrue(locked.locked)

            state.open(locked); state.securityAction("unlock", password.copyOf()); await { !state.securityBusy && state.unlocked }
            state.edit()
            val textId = state.draftBlocks.filterIsInstance<DocumentBlock.Text>().first().id
            state.updateText(textId, TextFieldValue("前文", TextRange(2)))
            state.prepareEncryptedPicturePicker()
            // The system picker pauses the app; the unlocked session is destroyed before the URI returns.
            state.onBackground(); await { !state.unlocked }
            assertEquals(Page.READ, state.page)
            val beforePlaintext = plaintextImageCount()
            state.importPicture(context, pngUri(pngBytes()))
            assertNotNull("锁定后选择图片应等待重新授权", state.pendingLockedImport)
            state.resumeLockedImport(password.copyOf())
            await { state.unlocked && !state.imageBusy && state.page == Page.EDIT && state.saveStatus == "已保存" }
            assertEquals("图片应插入到恢复后的编辑位置", 2, state.draftBlocks.pictureCount())
            assertEquals("加密插图不应产生明文图片文件", beforePlaintext, plaintextImageCount())

            val saved = runBlocking { repository.get(record.id)!! }
            assertEquals("", saved.title); assertTrue(saved.blocks.isEmpty())
            val payload = EncryptedPayload.parse(saved.encryptedPayload!!)
            assertEquals(2, payload.images.size)
            assertTrue(runBlocking { postEncryptUnlock(repository, saved, password) })
        } finally {
            password.fill('\u0000'); owner.clear(); db.close(); context.deleteDatabase(name)
        }
    }

    private suspend fun postEncryptUnlock(repository: RecordRepository, record: PreviewEntry, password: CharArray): Boolean {
        val service = SecureRecords(context, repository)
        var pictures = 0
        service.unlock(record, password).use { unlocked ->
            pictures = unlocked.record.document().pictureCount()
            assertTrue(unlocked.images.values.all { it.isNotEmpty() })
            assertTrue(unlocked.record.body.replace("\n", "").contains("前文"))
        }
        return pictures == 2
    }

    @Test fun savingTextReusesPictureCiphertextAndHealsDeletedFile() {
        context.getSharedPreferences("record-ui", Context.MODE_PRIVATE).edit().clear().commit()
        val name = "er-${UUID.randomUUID().toString().take(8)}"
        val db = newDb(name); val repository = repo(db)
        val owner = ViewModelStore(); val state = RecordState(context, repository); owner.put("vm", state)
        val password = "first-password-123".toCharArray()
        try {
            await { state.ready }
            state.securityAction("setup", password.copyOf(), password.copyOf()); await { !state.securityBusy }
            state.newEntry(null)
            val text = state.draftBlocks.first().id
            state.updateText(text, TextFieldValue("原始文字", TextRange(0)))
            state.addPicture(plainImage(), text, 0)
            await { state.saveStatus == "已保存" }
            state.finishEditing(); await { state.page == Page.HOME && !state.busy }
            val record = runBlocking { repository.list().single() }
            state.open(record); state.securityAction("encrypt", password.copyOf()); await { !state.securityBusy }
            val locked = runBlocking { repository.get(record.id)!! }
            val payloadBefore = EncryptedPayload.parse(locked.encryptedPayload!!)
            val envelopeBefore = payloadBefore.images.single().envelope

            // Editing only text keeps the already-verified picture ciphertext instead of re-encrypting it.
            state.open(locked); state.securityAction("unlock", password.copyOf()); await { !state.securityBusy && state.unlocked }
            state.edit(); state.updateText(text, TextFieldValue("只改文字", TextRange(0)))
            await { state.saveStatus == "已保存" }
            val afterText = runBlocking { repository.get(record.id)!! }
            val payloadText = EncryptedPayload.parse(afterText.encryptedPayload!!)
            assertEquals("未变化图片应复用同一密文", envelopeBefore.fileName, payloadText.images.single().envelope.fileName)

            // If the ciphertext file disappears, the next save rebuilds it from the authenticated memory copy.
            val file = LocalImages(context).file(envelopeBefore.fileName)
            assertTrue(file.delete())
            state.updateText(text, TextFieldValue("再次修改", TextRange(0)))
            await { state.saveStatus == "已保存" }
            val healed = runBlocking { repository.get(record.id)!! }
            val payloadHealed = EncryptedPayload.parse(healed.encryptedPayload!!)
            assertNotEquals(envelopeBefore.fileName, payloadHealed.images.single().envelope.fileName)
            assertTrue(LocalImages(context).file(payloadHealed.images.single().envelope.fileName).isFile)
            runBlocking { SecureRecords(context, repository).unlock(healed, password).use { unlocked ->
                assertTrue(unlocked.record.body.contains("再次修改"))
                assertTrue(unlocked.images.values.single().isNotEmpty())
            } }
            val referenced = runBlocking { repository.referencedAttachments() }
            assertEquals("不应遗留未被引用的密文", referenced, ciphertextNames())
        } finally {
            password.fill('\u0000'); owner.clear(); db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun failedEncryptedSaveKeepsOldCiphertextAndLeavesNoOrphan() = runBlocking {
        val name = "ef-${UUID.randomUUID().toString().take(8)}"
        val db = newDb(name); val repository = repo(db)
        val service = SecureRecords(context, repository)
        val password = "first-password-123".toCharArray()
        val token = plainImage()
        try {
            service.setup(password)
            val plain = repository.save(PreviewEntry(UUID.randomUUID().toString(), null, title = "原子", blocks = listOf(DocumentBlock.Text("正文"), DocumentBlock.Picture(token))), 0)
            val sealed = service.encrypt(plain, password)
            val payload = EncryptedPayload.parse(sealed.encryptedPayload!!)
            val imageFile = LocalImages(context).file(payload.images.single().envelope.fileName)
            assertTrue(imageFile.delete())
            val binsBefore = ciphertextNames()
            // The picture bytes are no longer available, so sealing must abort without touching the record.
            var failed = false
            try {
                service.saveUnlocked(sealed, "新标题", listOf(DocumentBlock.Picture(token)), emptyMap(), password)
            } catch (_: Exception) { failed = true }
            assertTrue(failed)
            assertEquals(sealed, repository.get(sealed.id))
            assertEquals(binsBefore, ciphertextNames())
        } finally { password.fill('\u0000'); db.close(); context.deleteDatabase(name) }
    }

    @Test fun transactionFailureKeepsReusedChecklistImage() = runBlocking {
        val name = "eftx-${UUID.randomUUID().toString().take(8)}"
        val db = newDb(name); val repository = repo(db)
        val service = SecureRecords(context, repository)
        val password = "first-password-123".toCharArray()
        val token = plainImage()
        val checklist = DocumentBlock.Checklist(
            id = "checklist-block",
            sourceText = "原始语音",
            groups = listOf(ChecklistGroup("group", "工作", listOf(ChecklistItem("item", "改前事项"))))
        )
        try {
            service.setup(password)
            val originalBytes = LocalImages(context).file(token).readBytes()
            val plain = repository.save(PreviewEntry(UUID.randomUUID().toString(), null, title = "原子", blocks = listOf(checklist, DocumentBlock.Picture(token))), 0)
            val sealed = service.encrypt(plain, password)
            val oldPayload = EncryptedPayload.parse(sealed.encryptedPayload!!)
            val oldImage = LocalImages(context).file(oldPayload.images.single().envelope.fileName)
            assertTrue(oldImage.isFile)
            val binsBefore = ciphertextNames()

            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_record_update BEFORE UPDATE ON RecordEntity BEGIN SELECT RAISE(ABORT, 'injected failure'); END"
            )
            val edited = checklist.copy(groups = listOf(ChecklistGroup("group", "工作", listOf(ChecklistItem("item", "改后事项")))))
            var failed = false
            try {
                service.saveUnlocked(sealed, "新标题", listOf(edited, DocumentBlock.Picture(token)), emptyMap(), password)
            } catch (_: Exception) { failed = true }
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_record_update")
            assertTrue(failed)

            val current = repository.get(sealed.id)!!
            assertEquals(sealed.encryptedPayload, current.encryptedPayload)
            assertEquals(sealed.revision, current.revision)
            service.unlock(current, password).use { unlocked ->
                val restored = unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>().single()
                assertEquals("改前事项", restored.groups.single().items.single().text)
                assertArrayEquals(originalBytes, unlocked.images.getValue(token))
            }
            assertTrue("失败保存不能删除原图片密文", oldImage.isFile)
            assertEquals("失败保存不能遗留新密文", binsBefore, ciphertextNames())
        } finally { password.fill('\u0000'); db.close(); context.deleteDatabase(name) }
    }

    @Test fun leftoverRekeyJournalCleansOrphanCiphertextOnStartup() = runBlocking {
        val name = "ej-${UUID.randomUUID().toString().take(8)}"
        val db = newDb(name); val repository = repo(db)
        val service = SecureRecords(context, repository)
        val password = "first-password-123".toCharArray()
        try {
            service.setup(password)
            val plain = repository.save(PreviewEntry(UUID.randomUUID().toString(), null, title = "日志", blocks = listOf(DocumentBlock.Text("正文"))), 0)
            val sealed = service.encrypt(plain, password)
            // Simulate a crash after the new ciphertext was committed but before the cleanup journal was removed.
            val journal = File(context.noBackupFilesDir, "rekey-cleanup.pending")
            journal.writeText("1")
            val orphan = File(imageDir(), "${UUID.randomUUID()}.bin").apply { writeBytes(ByteArray(48)) }
            service.finishPendingCleanup()
            assertFalse("启动恢复应清理未引用密文", orphan.exists())
            assertFalse("启动恢复应删除改密清理标记", journal.exists())
            service.unlock(repository.get(sealed.id)!!, password).close()
        } finally { password.fill('\u0000'); db.close(); context.deleteDatabase(name) }
    }

    @Test fun mixedPasswordGroupsRejectBatchChangeAndAllowPerRecordRekey() = runBlocking {
        val name1 = "eg1-${UUID.randomUUID().toString().take(8)}"
        val name2 = "eg2-${UUID.randomUUID().toString().take(8)}"
        val db1 = newDb(name1); val db2 = newDb(name2)
        val repo1 = repo(db1); val repo2 = repo(db2)
        val first = "first-password-123".toCharArray()
        val other = "other-password-456".toCharArray()
        val replacement = "third-password-789".toCharArray()
        try {
            val service1 = SecureRecords(context, repo1)
            service1.setup(first)
            val plainA = repo1.save(PreviewEntry(UUID.randomUUID().toString(), null, title = "本机组", blocks = listOf(DocumentBlock.Text("本机组正文"))), 0)
            val sealedA = service1.encrypt(plainA, first)

            // Simulate an imported record that was encrypted on another device with a different password.
            val service2 = SecureRecords(context, repo2)
            service2.setup(other)
            val plainB = repo2.save(PreviewEntry(UUID.randomUUID().toString(), null, title = "导入组", blocks = listOf(DocumentBlock.Text("导入组正文"))), 0)
            val sealedB = service2.encrypt(plainB, other)
            db1.records().insert(RecordEntity(sealedB.id, null, "", true, sealedB.createdAt, sealedB.updatedAt, 1, sealedB.encryptedPayload))

            var mismatch: PasswordGroupMismatchException? = null
            try { service1.changePassword(first, replacement) } catch (e: PasswordGroupMismatchException) { mismatch = e }
            assertNotNull("批量改密必须拒绝混合密码组", mismatch)
            assertEquals(1, mismatch!!.recordCount)
            assertEquals(sealedA.encryptedPayload, repo1.get(sealedA.id)!!.encryptedPayload)
            assertEquals(sealedB.encryptedPayload, repo1.get(sealedB.id)!!.encryptedPayload)

            var wrong = false
            try { service1.rekeyRecord(repo1.get(sealedB.id)!!, first, first) } catch (_: Exception) { wrong = true }
            assertTrue("用错原密码不能改密", wrong)
            assertEquals(sealedB.encryptedPayload, repo1.get(sealedB.id)!!.encryptedPayload)

            val rekeyed = service1.rekeyRecord(repo1.get(sealedB.id)!!, other, first)
            service1.unlock(rekeyed, first).use { assertEquals("导入组正文", it.record.body) }
            var oldStillWorks = false
            try { service1.unlock(rekeyed, other).close() } catch (_: Exception) { oldStillWorks = true }
            assertTrue(oldStillWorks)

            assertEquals(2, service1.changePassword(first, replacement))
            service1.unlock(repo1.get(sealedA.id)!!, replacement).close()
            service1.unlock(repo1.get(sealedB.id)!!, replacement).close()
            var oldRejected = false
            try { service1.unlock(repo1.get(sealedB.id)!!, first).close() } catch (_: Exception) { oldRejected = true }
            assertTrue(oldRejected)
        } finally {
            first.fill('\u0000'); other.fill('\u0000'); replacement.fill('\u0000')
            db1.close(); db2.close(); context.deleteDatabase(name1); context.deleteDatabase(name2)
        }
    }
}
