package com.zpw.jianji.core.security

import android.content.Context
import com.zpw.jianji.core.database.PasswordEntity
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.export.BackupLimits
import com.zpw.jianji.prototype.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Coordinates all sensitive transitions with backup operations. No decrypted temporary files. */
object SensitiveOperations { val mutex = Mutex() }
class UnlockedRecord(val record: PreviewEntry, val images: Map<String, ByteArray>) : AutoCloseable {
    override fun close() { images.values.forEach { it.fill(0) } }
}
class SecureRecords(private val context: Context, private val repository: RecordRepository) {
    private val images = LocalImages(context)
    private val crypto = RecordCrypto(File(context.noBackupFilesDir, "record-images"))
    private val markerText = "jianji-password-verifier-v1"
    private val cleanup = File(context.noBackupFilesDir, "encryption-cleanup.json")
    private val unsealJournal = File(context.noBackupFilesDir, "unseal-cleanup.json")
    private val rekeyJournal = File(context.noBackupFilesDir, "rekey-cleanup.pending")
    suspend fun hasPassword(): Boolean = repository.db.records().password() != null
    suspend fun setup(password: CharArray) = SensitiveOperations.mutex.withLock {
        require(password.size in 10..256) { "密码至少10个字符，最长256个字符" }
        check(!hasPassword()) { "已设置密码，请使用修改密码" }
        val envelope = crypto.encryptBytes(markerText.toByteArray(), password, "password-verifier")
        repository.db.records().setPassword(PasswordEntity(verifier = envelope.toJson().toString()))
    }
    private suspend fun verifyDefault(password: CharArray) {
        val verifier = repository.db.records().password() ?: error("请先设置加密密码")
        val bytes = crypto.decryptBytes(CipherEnvelope.fromJson(JSONObject(verifier.verifier)), password, "password-verifier", 128)
        try { check(String(bytes, Charsets.UTF_8) == markerText) } finally { bytes.fill(0) }
    }
    private fun document(record: PreviewEntry): ByteArray = JSONObject().put("title", record.title).put("blocks", JSONArray().apply {
        record.document().forEach { b -> put(JSONObject().put("id", b.id).apply {
            when (b) { is DocumentBlock.Text -> put("type", "text").put("text", b.text); is DocumentBlock.Picture -> put("type", "image").put("fileName", b.fileName) }
        }) }
    }).toString().toByteArray(Charsets.UTF_8)
    private fun seal(record: PreviewEntry, password: CharArray, sourceBytes: Map<String, ByteArray>?): PreviewEntry {
        val plain = record.copy(locked = false, encryptedPayload = null)
        BackupLimits.validateRecord(plain)
        val generated = mutableListOf<CipherEnvelope>()
        try {
            val pictures = plain.document().filterIsInstance<DocumentBlock.Picture>().map { it.fileName }.distinct().map { token ->
                val envelope = if (sourceBytes == null) crypto.encrypt(images.file(token), password, record.id + ":image:" + token)
                    else crypto.encryptBytes(sourceBytes.getValue(token), password, record.id + ":image:" + token)
                generated.add(envelope)
                // Verify each newly written ciphertext before changing any database reference.
                crypto.decryptBytes(envelope, password, record.id + ":image:" + token).fill(0)
                EncryptedImage(token, envelope)
            }
            val bytes = document(plain)
            val doc = try { crypto.encryptBytes(bytes, password, record.id + ":document") } finally { bytes.fill(0) }
            generated.add(doc)
            crypto.decryptBytes(doc, password, record.id + ":document", 16 * 1024 * 1024).fill(0)
            val payload = EncryptedPayload(UUID.randomUUID().toString(), doc, pictures)
            return record.copy(title = "", body = "", blocks = emptyList(), locked = true, encryptedPayload = payload.toJson())
        } catch (e: Throwable) { generated.forEach { crypto.file(it).delete() }; throw e }
    }
    suspend fun unlock(record: PreviewEntry, password: CharArray): UnlockedRecord {
        check(record.locked)
        val payload = EncryptedPayload.parse(requireNotNull(record.encryptedPayload))
        val bytes = crypto.decryptBytes(payload.document, password, record.id + ":document", 16 * 1024 * 1024)
        val decodedImages = linkedMapOf<String, ByteArray>()
        try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            require(json.keys().asSequence().toSet() == setOf("title", "blocks"))
            val array = json.getJSONArray("blocks"); require(array.length() <= BackupLimits.MAX_BLOCKS)
            val blocks = (0 until array.length()).map { i ->
                val b = array.getJSONObject(i)
                when (b.getString("type")) {
                    "text" -> { require(b.keys().asSequence().toSet() == setOf("id", "type", "text")); DocumentBlock.Text(b.getString("text"), b.getString("id")) }
                    "image" -> { require(b.keys().asSequence().toSet() == setOf("id", "type", "fileName")); DocumentBlock.Picture(b.getString("fileName"), b.getString("id")) }
                    else -> error("未知加密内容格式")
                }
            }
            val plain = record.copy(title = json.getString("title"), body = blocks.plainText(), blocks = blocks, locked = false, encryptedPayload = null)
            BackupLimits.validateRecord(plain)
            require(blocks.filterIsInstance<DocumentBlock.Picture>().map { it.fileName }.toSet() == payload.images.map { it.token }.toSet())
            require(payload.images.sumOf { it.envelope.bytes - 16 } <= 64L * 1024 * 1024) { "加密图片总量超过当前解锁内存限制" }
            payload.images.forEach { image -> decodedImages[image.token] = crypto.decryptBytes(image.envelope, password, record.id + ":image:" + image.token) }
            return UnlockedRecord(plain.copy(locked = true, encryptedPayload = record.encryptedPayload), decodedImages)
        } catch (e: OutOfMemoryError) { decodedImages.values.forEach { it.fill(0) }; throw java.io.IOException("解锁内存不足，请减少图片大小后重试", e) }
        catch (e: Throwable) { decodedImages.values.forEach { it.fill(0) }; throw e }
        finally { bytes.fill(0) }
    }
    private fun clearControlledCopies() {
        // User explicitly agrees to clearing app-managed recovery points/share cache in the encrypt dialog.
        listOf(File(context.noBackupFilesDir, "backup-work"), File(context.cacheDir, "shared-records"), File(context.noBackupFilesDir, "preview-images")).forEach { root ->
            if (root.exists()) check(root.deleteRecursively()) { "无法清理应用内明文副本，请重试" }
        }
    }
    suspend fun encrypt(record: PreviewEntry, password: CharArray): PreviewEntry = SensitiveOperations.mutex.withLock {
        verifyDefault(password)
        val current = repository.get(record.id) ?: error("记录不存在")
        finishPendingCleanup()
        check(!current.locked && current.revision == record.revision)
        val sourceNames = current.document().filterIsInstance<DocumentBlock.Picture>().map { it.fileName }.toSet()
        val shared = repository.list().filter { it.id != record.id && !it.locked }.flatMap { it.document().filterIsInstance<DocumentBlock.Picture>().map { p -> p.fileName } }.toSet()
        check(sourceNames.intersect(shared).isEmpty()) { "图片被其他普通记录共用，请先移除共用副本再加密" }
        check(sourceNames.sumOf { images.file(it).length() } <= 64L * 1024 * 1024) { "此记录图片超过64MiB，请减少图片后加密" }
        clearControlledCopies()
        val sealed = seal(current, password, null)
        val journal = JSONObject().put("id", current.id).put("document", EncryptedPayload.parse(sealed.encryptedPayload!!).document.fileName).put("sources", JSONArray(sourceNames.toList()))
        val pendingJournal = File(cleanup.parentFile, "encryption-cleanup.pending")
        FileOutputStream(pendingJournal).use { it.write(journal.toString().toByteArray()); it.fd.sync() }
        Files.move(pendingJournal.toPath(), cleanup.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        val after = repository.sealBatch(listOf(sealed), mapOf(current.id to current.revision)).first { it.id == current.id }
        finishPendingCleanup()
        after
    }
    suspend fun finishPendingCleanup() {
        if (rekeyJournal.exists()) {
            removeUnreferencedCiphertext()
            repository.compactSensitiveStorage()
            check(rekeyJournal.delete())
        }
        if (unsealJournal.exists()) {
            val pending = JSONObject(unsealJournal.readText()); val row = repository.get(pending.getString("id"))
            if(row == null || row.locked) {
                val names = pending.getJSONArray("files")
                for(i in 0 until names.length()) {
                    val file = images.file(names.getString(i)); check(!file.exists() || file.delete())
                    val pendingFile = File(file.parentFile, file.name + ".pending"); check(!pendingFile.exists() || pendingFile.delete())
                }
            }
            check(unsealJournal.delete())
        }
        if (!cleanup.exists()) return
        val journal = JSONObject(cleanup.readText())
        val record = repository.get(journal.getString("id"))
        if (record?.locked == true && record.encryptedPayload != null && EncryptedPayload.parse(record.encryptedPayload).document.fileName == journal.getString("document")) {
            val referenced = repository.referencedAttachments()
            val files = journal.getJSONArray("sources")
            for (i in 0 until files.length()) {
                val name = files.getString(i)
                check(name !in referenced) { "旧图片仍被其他记录引用，不能清理" }
                val file = images.file(name); check(!file.exists() || file.delete()) { "原图片清理失败，请重试" }
            }
            repository.db.records().clearUnusedAttachmentMetadata()
            repository.compactSensitiveStorage()
        }
        check(cleanup.delete()) { "清理标记删除失败" }
    }
    private suspend fun removeUnreferencedCiphertext() {
        val used = repository.referencedAttachments().toMutableSet()
        repository.db.records().password()?.let { used.add(CipherEnvelope.fromJson(JSONObject(it.verifier)).fileName) }
        File(context.noBackupFilesDir, "record-images").listFiles()?.filter { it.name.endsWith(".bin") && it.name !in used }?.forEach { check(it.delete()) { "旧密文清理失败" } }
    }
    suspend fun saveUnlocked(original: PreviewEntry, title: String, blocks: List<DocumentBlock>, imageBytes: Map<String, ByteArray>, password: CharArray): PreviewEntry = SensitiveOperations.mutex.withLock {
        finishPendingCleanup()
        val current = repository.get(original.id) ?: error("记录不存在")
        check(current.locked && current.revision == original.revision)
        val currentPayload = EncryptedPayload.parse(requireNotNull(current.encryptedPayload))
        crypto.decryptBytes(currentPayload.document, password, current.id + ":document", 16 * 1024 * 1024).fill(0)
        val sealed = seal(current.copy(title = title, body = blocks.plainText(), blocks = blocks), password, imageBytes)
        repository.sealBatch(listOf(sealed), mapOf(current.id to current.revision)).first { it.id == current.id }
    }
    suspend fun removeEncryption(record: PreviewEntry, password: CharArray): PreviewEntry = SensitiveOperations.mutex.withLock {
        finishPendingCleanup()
        unlock(record, password).use { unlocked ->
            val mapping = unlocked.images.keys.associateWith { token -> UUID.randomUUID().toString() + if (token.endsWith(".png")) ".png" else ".jpg" }
            val journal = JSONObject().put("id", record.id).put("files", JSONArray(mapping.values.toList()))
            val pendingJournal = File(unsealJournal.parentFile, "unseal-cleanup.pending")
            FileOutputStream(pendingJournal).use { it.write(journal.toString().toByteArray()); it.fd.sync() }
            Files.move(pendingJournal.toPath(), unsealJournal.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            try {
            unlocked.images.forEach { (token, bytes) ->
                val name = mapping.getValue(token)
                val file = images.file(name); val pending = File(file.parentFile, name + ".pending")
                try { FileOutputStream(pending).use { it.write(bytes); it.fd.sync() }; Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE) } finally { pending.delete() }
            }
            val plain = unlocked.record.copy(locked = false, encryptedPayload = null, blocks = unlocked.record.document().map { if (it is DocumentBlock.Picture) it.copy(fileName = mapping.getValue(it.fileName)) else it })
            repository.unseal(plain, record.revision)
            } finally { finishPendingCleanup() }
        }
    }
    suspend fun changePassword(old: CharArray, new: CharArray): Int = SensitiveOperations.mutex.withLock {
        finishPendingCleanup()
        require(new.size in 10..256)
        verifyDefault(old)
        val originals = repository.list().filter { it.locked }
        val replacements = mutableListOf<PreviewEntry>()
        originals.forEach { record -> unlock(record, old).use { unlocked -> replacements.add(seal(unlocked.record, new, unlocked.images)) } }
        val verifier = crypto.encryptBytes(markerText.toByteArray(), new, "password-verifier")
        clearControlledCopies()
        FileOutputStream(rekeyJournal).use { it.write(1); it.fd.sync() }
        repository.sealBatch(replacements, originals.associate { it.id to it.revision }, verifier.toJson().toString())
        removeUnreferencedCiphertext()
        repository.compactSensitiveStorage()
        check(rekeyJournal.delete())
        originals.size
    }
}
