package com.zpw.jianji.core.security

import android.content.Context
import com.zpw.jianji.core.database.PasswordEntity
import com.zpw.jianji.core.repository.CleanupJournalException
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.export.BackupLimits
import com.zpw.jianji.core.checklist.ChecklistCodec
import com.zpw.jianji.core.checklist.ChecklistDocumentRules
import com.zpw.jianji.core.checklist.StrictJson
import com.zpw.jianji.core.checklist.requireArray
import com.zpw.jianji.core.checklist.requireObject
import com.zpw.jianji.core.checklist.requireString
import com.zpw.jianji.core.checklist.toJson
import com.zpw.jianji.prototype.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Coordinates all sensitive transitions with backup operations. No decrypted temporary files. */
object SensitiveOperations { val mutex = Mutex() }

/** Some locked records were restored from another password group and cannot be opened with the app passwords. */
class PasswordGroupMismatchException(val recordCount: Int) :
    Exception("有 $recordCount 条加密记录无法用当前密码解锁，可能来自其他密码的导入记录。本次没有修改任何记录；请先打开这些记录，解锁后选择“改用当前密码”，再批量改密。")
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
    private val cipherCleanupJournal = File(context.noBackupFilesDir, "record-images/.pending-ciphertext-cleanup.json")
    internal var cipherCleanupJournalOverride: File? = null
    private val activeCipherCleanupJournal: File
        get() = cipherCleanupJournalOverride ?: cipherCleanupJournal
    suspend fun hasPassword(): Boolean = repository.db.records().password() != null

    suspend fun passwordHint(): String? = repository.db.records().password()?.hint

    /** Update only the local plaintext hint; verifier/encryption parameters are untouched. */
    suspend fun updateHint(password: CharArray, hint: String?) = SensitiveOperations.mutex.withLock {
        verifyDefault(password)
        val current = repository.db.records().password() ?: error("请先设置加密密码")
        repository.db.records().setPassword(current.copy(hint = hint?.trim()?.takeIf { it.isNotEmpty() }))
    }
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
    private fun documentVersion(record: PreviewEntry): Int =
        if (record.document().filterIsInstance<DocumentBlock.Text>().any { block -> block.spans.any { it.strikethrough } }) 5
        else if (record.document().filterIsInstance<DocumentBlock.Text>().any { block -> block.spans.any { it.color != null } }) 4
        else if (record.document().filterIsInstance<DocumentBlock.Text>().any { it.hasFormatting() }) 3
        else if (record.document().any { it is DocumentBlock.Checklist }) 2 else 1
    private fun document(record: PreviewEntry, version: Int = documentVersion(record)): ByteArray = JSONObject().put("title", record.title).put("blocks", JSONArray().apply {
        record.document().forEach { b -> put(JSONObject().put("id", b.id).apply {
            when (b) {
                is DocumentBlock.Text -> {
                    put("type", "text").put("text", b.text)
                    if (b.hasFormatting()) {
                        put("style", b.style.name)
                        put("spans", JSONArray().apply {
                            b.spans.forEach { span ->
                                val item = JSONObject().put("start", span.start).put("end", span.end)
                                    .put("bold", span.bold).put("highlight", span.highlight)
                                if (version >= 4) item.put("color", span.color ?: JSONObject.NULL)
                                if (version >= 5) item.put("strikethrough", span.strikethrough)
                                put(item)
                            }
                        })
                    }
                }
                is DocumentBlock.Picture -> put("type", "image").put("fileName", b.fileName)
                is DocumentBlock.Checklist -> put("type", "checklist").put("payload", JSONObject(ChecklistCodec.encode(b)))
            }
        }) }
    }).toString().toByteArray(Charsets.UTF_8)
    /** Only delete ciphertext that the committed database does not reference. */
    internal suspend fun cleanupFailedSeal(
        envelopes: List<CipherEnvelope>,
        referencedProvider: suspend () -> Set<String> = { repository.referencedAttachments() }
    ) {
        if (envelopes.isEmpty()) return
        // If the database state cannot be read reliably, retain the files for later safe collection.
        val referenced = runCatching { referencedProvider() }.getOrNull() ?: return
        envelopes.forEach { envelope ->
            if (envelope.fileName !in referenced) runCatching { crypto.file(envelope).delete() }
        }
    }
    private fun ciphertextPresent(envelope: CipherEnvelope): Boolean = runCatching {
        val file = crypto.file(envelope); file.isFile && file.length() == envelope.bytes
    }.getOrDefault(false)

    /** Validate model, capacity and serialization before any irreversible cleanup. */
    private fun preflightDocument(record: PreviewEntry) {
        BackupLimits.validateRecord(record)
        ChecklistDocumentRules.validate(record)
        document(record).fill(0)
    }

    private fun seal(record: PreviewEntry, password: CharArray, sourceBytes: Map<String, ByteArray>?,
                     reuse: Map<String, EncryptedImage> = emptyMap()): PreviewEntry {
        val plain = record.copy(locked = false, encryptedPayload = null)
        BackupLimits.validateRecord(plain)
        ChecklistDocumentRules.validate(plain)
        document(plain).fill(0)
        val documentVersion = documentVersion(plain)
        val generated = mutableListOf<CipherEnvelope>()
        try {
            val pictures = plain.document().filterIsInstance<DocumentBlock.Picture>().map { it.fileName }.distinct().map { token ->
                // Unchanged pictures keep their verified ciphertext; only new pictures are encrypted again.
                val existing = reuse[token]?.takeIf { it.token == token && ciphertextPresent(it.envelope) }
                val envelope = when {
                    existing != null -> existing.envelope
                    sourceBytes?.containsKey(token) == true -> crypto.encryptBytes(sourceBytes.getValue(token), password, record.id + ":image:" + token).also {
                        generated.add(it)
                        // Verify each newly written ciphertext before changing any database reference.
                        crypto.decryptBytes(it, password, record.id + ":image:" + token).fill(0)
                    }
                    else -> crypto.encrypt(images.file(token), password, record.id + ":image:" + token).also {
                        generated.add(it)
                        crypto.decryptBytes(it, password, record.id + ":image:" + token).fill(0)
                    }
                }
                EncryptedImage(token, envelope)
            }
            val bytes = document(plain)
            val doc = try { crypto.encryptBytes(bytes, password, record.id + ":document") } finally { bytes.fill(0) }
            generated.add(doc)
            crypto.decryptBytes(doc, password, record.id + ":document", 16 * 1024 * 1024).fill(0)
            val payload = EncryptedPayload(UUID.randomUUID().toString(), doc, pictures, version = documentVersion)
            return record.copy(title = "", body = "", blocks = emptyList(), locked = true, encryptedPayload = payload.toJson())
        } catch (e: Throwable) { generated.forEach { crypto.file(it).delete() }; throw e }
    }
    suspend fun unlock(record: PreviewEntry, password: CharArray): UnlockedRecord {
        check(record.locked)
        val payload = EncryptedPayload.parse(requireNotNull(record.encryptedPayload))
        val bytes = crypto.decryptBytes(payload.document, password, record.id + ":document", 16 * 1024 * 1024)
        val decodedImages = linkedMapOf<String, ByteArray>()
        try {
            val root = StrictJson.parse(String(bytes, Charsets.UTF_8)).requireObject("加密文档")
            require(root.values.keys == setOf("title", "blocks"))
            val blocksJson = root.values.getValue("blocks").requireArray("内容块")
            require(blocksJson.values.size <= BackupLimits.MAX_BLOCKS)
            val blocks = blocksJson.values.map { blockValue ->
                val b = blockValue.requireObject("内容块")
                val type = b.values.getValue("type").requireString("内容块类型")
                val id = b.values.getValue("id").requireString("内容块 ID")
                when (type) {
                    "text" -> {
                        val text = b.values.getValue("text").requireString("文字")
                        val keys = b.values.keys
                        if (keys == setOf("id", "type", "text")) {
                            DocumentBlock.Text(text, id)
                        } else {
                            require(payload.version >= 3) { "旧加密格式不支持富文本" }
                            require(keys == setOf("id", "type", "text", "style", "spans"))
                            val rich = JSONObject(b.toJson())
                            val style = TextBlockStyle.entries.firstOrNull { it.name == rich.getString("style") }
                                ?: error("未知文字样式")
                            val spans = rich.getJSONArray("spans")
                            val ranges = (0 until spans.length()).map { index ->
                                val span = spans.getJSONObject(index)
                                val expected = when {
                                    payload.version >= 5 -> setOf("start", "end", "bold", "highlight", "color", "strikethrough")
                                    payload.version >= 4 -> setOf("start", "end", "bold", "highlight", "color")
                                    else -> setOf("start", "end", "bold", "highlight")
                                }
                                require(span.keys().asSequence().toSet() == expected)
                                val range = TextSpan(
                                    span.getInt("start"), span.getInt("end"), span.getBoolean("bold"), span.getBoolean("highlight"),
                                    color = if (payload.version >= 4) span.optString("color").takeIf { it.isNotBlank() && it != "null" } else null,
                                    strikethrough = payload.version >= 5 && span.optBoolean("strikethrough", false)
                                )
                                require(range.end <= text.length) { "文本格式越界" }
                                range
                            }
                            DocumentBlock.Text(text, id, ranges.sortedBy { it.start }, style)
                        }
                    }
                    "image" -> {
                        require(b.values.keys == setOf("id", "type", "fileName"))
                        DocumentBlock.Picture(b.values.getValue("fileName").requireString("图片文件名"), id)
                    }
                    "checklist" -> {
                        require(payload.version >= 2) { "旧加密格式不支持待办清单" }
                        require(b.values.keys == setOf("id", "type", "payload"))
                        ChecklistCodec.decode(b.values.getValue("payload").requireObject("待办载荷"), id)
                    }
                    else -> error("未知加密内容格式")
                }
            }
            val plain = record.copy(
                title = root.values.getValue("title").requireString("标题"),
                body = blocks.plainText(), blocks = blocks, locked = false, encryptedPayload = null
            )
            ChecklistDocumentRules.validate(plain)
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
        check(!current.locked && current.revision == record.revision)
        preflightDocument(current)
        finishPendingCleanup()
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
    /** Must be called before the database delete transaction for encrypted records. */
    suspend fun addPendingCiphertextCleanup(candidates: Set<String>) = SensitiveOperations.mutex.withLock {
        if (candidates.isEmpty()) return@withLock
        val pending = loadCipherCleanup().apply { addAll(candidates) }
        saveCipherCleanup(pending)
    }

    /** Remove only ciphertext files not referenced by any record or password verifier. */
    suspend fun cleanupUnreferencedCiphertext(): Boolean = SensitiveOperations.mutex.withLock {
        val pending = loadCipherCleanup()
        if (pending.isEmpty()) return@withLock true
        val referenced = repository.referencedAttachments()
        pending.removeAll(referenced)
        saveCipherCleanup(pending)
        pending.toList().forEach { name ->
            val file = File(context.noBackupFilesDir, "record-images/$name")
            if (!file.exists() || file.delete()) pending.remove(name)
        }
        saveCipherCleanup(pending)
        pending.isEmpty()
    }

    suspend fun retryPendingCiphertextCleanup(): Boolean = cleanupUnreferencedCiphertext()

    fun pendingCiphertextCleanup(): Set<String> = loadCipherCleanup()

    private fun cipherNameOk(name: String): Boolean =
        name.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.bin"))

    private fun loadCipherCleanup(): LinkedHashSet<String> {
        if (!activeCipherCleanupJournal.isFile) return linkedSetOf()
        try {
            val array = JSONArray(activeCipherCleanupJournal.readText())
            return linkedSetOf<String>().apply {
                for (i in 0 until array.length()) {
                    val name = array.get(i) as? String
                        ?: throw CleanupJournalException("密文清理日志格式异常，已停止自动清理。")
                    if (!cipherNameOk(name)) throw CleanupJournalException("密文清理日志包含非法文件名，已停止自动清理。")
                    add(name)
                }
            }
        } catch (e: CleanupJournalException) {
            throw e
        } catch (e: Exception) {
            throw CleanupJournalException("密文清理日志损坏，已停止自动清理。", e)
        }
    }

    private fun saveCipherCleanup(names: Set<String>) {
        names.forEach { if (!cipherNameOk(it)) throw CleanupJournalException("拒绝写入非法密文清理候选") }
        activeCipherCleanupJournal.parentFile?.mkdirs()
        val temp = File(activeCipherCleanupJournal.parentFile, activeCipherCleanupJournal.name + ".tmp-${System.nanoTime()}")
        try {
            FileOutputStream(temp).use { output ->
                output.write(JSONArray(names.toList()).toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            try {
                Files.move(temp.toPath(), activeCipherCleanupJournal.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) {
                throw CleanupJournalException("设备不支持密文清理日志的原子写入，已保留原日志。", e)
            }
        } catch (e: CleanupJournalException) {
            temp.delete()
            throw e
        } catch (e: Exception) {
            temp.delete()
            throw CleanupJournalException("密文清理日志写入失败，已保留原日志。", e)
        }
    }

    suspend fun saveUnlocked(original: PreviewEntry, title: String, blocks: List<DocumentBlock>, imageBytes: Map<String, ByteArray>, password: CharArray): PreviewEntry = SensitiveOperations.mutex.withLock {
        finishPendingCleanup()
        val current = repository.get(original.id) ?: error("记录不存在")
        check(current.locked && current.revision == original.revision)
        val currentPayload = EncryptedPayload.parse(requireNotNull(current.encryptedPayload))
        crypto.decryptBytes(currentPayload.document, password, current.id + ":document", 16 * 1024 * 1024).fill(0)
        val sealed = seal(current.copy(title = title, body = blocks.plainText(), blocks = blocks), password, imageBytes,
            currentPayload.images.associateBy { it.token })
        val newPayload = EncryptedPayload.parse(requireNotNull(sealed.encryptedPayload))
        val oldFiles = currentPayload.envelopes().map { it.fileName }.toSet()
        val newlyGenerated = newPayload.envelopes().filter { it.fileName !in oldFiles }
        val saved = try { repository.sealBatch(listOf(sealed), mapOf(current.id to current.revision)).first { it.id == current.id } }
        catch (e: Throwable) { cleanupFailedSeal(newlyGenerated); throw e }
        deleteSupersededCiphertext(currentPayload, saved)
        saved
    }
    /** Best-effort removal of ciphertext that the committed record no longer references. */
    private suspend fun deleteSupersededCiphertext(old: EncryptedPayload, result: PreviewEntry) {
        runCatching {
            val kept = EncryptedPayload.parse(requireNotNull(result.encryptedPayload)).envelopes().map { it.fileName }.toSet()
            val referenced = repository.referencedAttachments()
            var deleted = false
            old.envelopes().filter { it.fileName !in kept && it.fileName !in referenced }
                .forEach { envelope -> if (crypto.file(envelope).delete()) deleted = true }
            // Only pay for a WAL checkpoint when old plaintext-adjacent ciphertext was actually removed.
            if (deleted) repository.compactSensitiveStorage()
        }
    }
    /** Moves one imported record from its original password group into the app's current password group. */
    suspend fun rekeyRecord(record: PreviewEntry, oldPassword: CharArray, newPassword: CharArray): PreviewEntry = SensitiveOperations.mutex.withLock {
        finishPendingCleanup()
        require(newPassword.size in 10..256) { "新密码至少10个字符，最长256个字符" }
        verifyDefault(newPassword)
        val current = repository.get(record.id) ?: error("记录不存在")
        check(current.locked && current.revision == record.revision) { "记录已变化，请重新打开后重试" }
        val oldPayload = EncryptedPayload.parse(requireNotNull(current.encryptedPayload))
        val sealed = unlock(current, oldPassword).use { unlocked -> seal(unlocked.record, newPassword, unlocked.images) }
        val newPayload = EncryptedPayload.parse(requireNotNull(sealed.encryptedPayload))
        val after = try { repository.sealBatch(listOf(sealed), mapOf(current.id to current.revision)).first { it.id == current.id } }
        catch (e: Throwable) { cleanupFailedSeal(newPayload.envelopes()); throw e }
        deleteSupersededCiphertext(oldPayload, after)
        after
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
        var verifierEnvelope: CipherEnvelope? = null
        var committed = false
        var mismatched = 0
        try {
            originals.forEach { record ->
                val unlocked = try { unlock(record, old) }
                catch (e: CancellationException) { throw e }
                catch (e: OutOfMemoryError) { throw e }
                catch (_: Exception) { mismatched++; null }
                if (unlocked != null) unlocked.use { replacements.add(seal(it.record, new, it.images)) }
            }
            // Never half-convert: a single mismatched group aborts before anything is committed.
            if (mismatched > 0) throw PasswordGroupMismatchException(mismatched)
            val verifier = crypto.encryptBytes(markerText.toByteArray(), new, "password-verifier").also { verifierEnvelope = it }
            clearControlledCopies()
            FileOutputStream(rekeyJournal).use { it.write(1); it.fd.sync() }
            repository.sealBatch(replacements, originals.associate { it.id to it.revision }, verifier.toJson().toString())
            committed = true
            // The password is already switched; leftover cleanup must not be reported as a failed change.
            runCatching { removeUnreferencedCiphertext(); repository.compactSensitiveStorage(); rekeyJournal.delete() }
            originals.size
        } catch (e: Throwable) {
            if (!committed) {
                val generated = replacements.flatMap { sealed ->
                    runCatching { EncryptedPayload.parse(requireNotNull(sealed.encryptedPayload)).envelopes() }.getOrDefault(emptyList())
                } + listOfNotNull(verifierEnvelope)
                cleanupFailedSeal(generated)
            }
            throw e
        }
    }
}
