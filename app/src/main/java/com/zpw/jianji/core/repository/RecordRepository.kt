package com.zpw.jianji.core.repository

import android.graphics.BitmapFactory
import androidx.room.withTransaction
import com.zpw.jianji.core.database.*
import com.zpw.jianji.prototype.*
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.zpw.jianji.core.export.BackupLimits
import com.zpw.jianji.core.security.EncryptedPayload
import com.zpw.jianji.core.export.BackupCodec
import com.zpw.jianji.core.checklist.ChecklistCodec
import com.zpw.jianji.core.checklist.ChecklistDocumentRules

class RecordConflictException : Exception("记录已变化，请重新打开后重试")
class RecordStorageException(cause: Throwable? = null) : Exception("保存失败，请保留当前内容并重试", cause)
class CleanupJournalException(message: String, cause: Throwable? = null) : Exception(message, cause)

internal fun requireRestoreTextCapacity(
    records: List<PreviewEntry>,
    limit: Long = BackupLimits.MAX_TOTAL_TEXT_CHARS
) {
    require(records.sumOf { BackupLimits.recordTextLength(it) } <= limit) { "恢复后的文字总量超过当前备份格式容量" }
}

class RecordRepository(
    val db: JianjiDatabase,
    private val attachmentResolver: (String) -> File
) {    private val dao get() = db.records()
    private companion object { val cleanupLogMutex = Mutex() }
    internal var cleanupJournalOverride: File? = null
    private val cleanupJournal: File
        get() = cleanupJournalOverride ?: File(attachmentResolver("00000000-0000-0000-0000-000000000000.png").parentFile, ".pending-attachment-cleanup.json")
    /** Decode one persisted block. Unknown or conflicting field combinations fail closed instead of becoming empty Text. */
    private fun BlockEntity.toBlock(): DocumentBlock = when {
        payload != null -> {
            require(attachmentId == null) { "内容块字段冲突" }
            if (com.zpw.jianji.prototype.TextBlockCodec.isTextPayload(payload!!)) {
                com.zpw.jianji.prototype.TextBlockCodec.decode(payload!!, blockId, text.orEmpty())
            } else {
                require(text == null) { "内容块字段冲突" }
                ChecklistCodec.decode(payload!!, blockId)
            }
        }
        attachmentId != null -> {
            require(text == null) { "内容块字段冲突" }
            DocumentBlock.Picture(attachmentId, blockId)
        }
        else -> DocumentBlock.Text(text.orEmpty(), blockId)
    }
    /** Encode one model block; the only place that writes the payload column. */
    private fun DocumentBlock.toEntity(recordId: String, position: Int): BlockEntity = when (this) {
        is DocumentBlock.Text -> if (hasFormatting()) {
            BlockEntity(recordId, position, id, text, null, com.zpw.jianji.prototype.TextBlockCodec.encode(this))
        } else BlockEntity(recordId, position, id, text, null)
        is DocumentBlock.Picture -> BlockEntity(recordId, position, id, null, fileName)
        is DocumentBlock.Checklist -> BlockEntity(recordId, position, id, null, null, ChecklistCodec.encode(this))
    }
    private suspend fun load(): List<PreviewEntry> = dao.records().map { r ->
        val blocks = (if (r.locked) emptyList() else dao.blocks(r.id)).map { it.toBlock() }
        PreviewEntry(r.id, r.date?.let(LocalDate::parse), if(r.locked) "" else r.title, blocks.plainText(), r.locked, r.createdAt, blocks, r.updatedAt, r.revision, r.encryptedPayload, r.isPinned, r.trashedAt)
    }
    suspend fun list(): List<PreviewEntry> = guarded { db.withTransaction { load() } }
    fun observe(): Flow<List<PreviewEntry>> = dao.observeRecords().map { list() }
    suspend fun referencedAttachments(): Set<String> = guarded { db.withTransaction {
        val records = load().flatMap { if (it.locked && it.encryptedPayload != null) EncryptedPayload.parse(it.encryptedPayload).envelopes().map { e -> e.fileName } else it.document().filterIsInstance<DocumentBlock.Picture>().map { p -> p.fileName } }.toMutableSet()
        dao.password()?.let { records.add(com.zpw.jianji.core.security.CipherEnvelope.fromJson(org.json.JSONObject(it.verifier)).fileName) }
        records
    } }
    suspend fun get(id: String): PreviewEntry? = list().find { it.id == id }
    suspend fun save(entry: PreviewEntry, expectedRevision: Long): PreviewEntry = guarded { db.withTransaction { persist(entry, expectedRevision) } }
    private suspend fun persist(entry: PreviewEntry, expected: Long): PreviewEntry {
        require(!entry.locked && entry.encryptedPayload == null)
        val all = load()
        val old = all.find { it.id == entry.id }
        if ((old?.revision ?: 0) != expected || (old == null && expected != 0L)) throw RecordConflictException()
        if (old?.locked == true) throw RecordStorageException()
        BackupLimits.validateStructure(entry)
        ChecklistDocumentRules.validate(entry)
        require(entry.title.length <= maxOf(BackupLimits.MAX_TITLE_CHARS, old?.title?.length ?: 0))
        require(entry.document().size <= maxOf(BackupLimits.MAX_BLOCKS, old?.document()?.size ?: 0))
        require(BackupLimits.blockTextLength(entry.document()) <= maxOf(BackupLimits.MAX_TEXT_CHARS.toLong(), old?.let { BackupLimits.blockTextLength(it.document()) } ?: 0L))
        entry.document().filterIsInstance<DocumentBlock.Text>().forEach { text ->
            val previousBytes = old?.document()?.filterIsInstance<DocumentBlock.Text>()?.firstOrNull { it.id == text.id }?.text?.toByteArray(Charsets.UTF_8)?.size ?: 0
            require(text.text.toByteArray(Charsets.UTF_8).size <= maxOf(BackupLimits.MAX_BLOCK_TEXT_BYTES, previousBytes))
        }
        require(all.size < BackupLimits.MAX_RECORDS || old != null)
        val oldTotalText = all.sumOf { BackupLimits.recordTextLength(it) }
        val newTotalText = all.filterNot { it.id == entry.id }.sumOf { BackupLimits.recordTextLength(it) } + BackupLimits.recordTextLength(entry)
        require(newTotalText <= maxOf(BackupLimits.MAX_TOTAL_TEXT_CHARS, oldTotalText))
        val oldTotalBlocks = all.sumOf { it.document().size.toLong() }
        require(oldTotalBlocks - (old?.document()?.size ?: 0) + entry.document().size <= maxOf(BackupLimits.MAX_TOTAL_BLOCKS.toLong(), oldTotalBlocks))
        val blocks = entry.document()
        val attachmentNames = (all.filterNot { it.id == entry.id }.flatMap { it.document() } + blocks)
            .filterIsInstance<DocumentBlock.Picture>().map { it.fileName }.toSet()
        val oldImageBytes = all.flatMap { it.document().filterIsInstance<DocumentBlock.Picture>().map { p -> p.fileName } }.toSet().sumOf { attachmentResolver(it).length() }
        require(attachmentNames.sumOf { attachmentResolver(it).length() } <= maxOf(BackupLimits.MAX_TOTAL_IMAGE_BYTES, oldImageBytes))
        if (old == null && entry.title.isBlank() && blocks.isBlankContent()) return entry.copy(revision = 0)
        if (entry.date != null && all.any { it.date == entry.date && it.id != entry.id }) throw RecordConflictException()
        require(blocks.map { it.id }.distinct().size == blocks.size)
        blocks.filterIsInstance<DocumentBlock.Picture>().forEach { p ->
            val file = attachmentResolver(p.fileName)
            require(file.isFile)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            file.inputStream().use { BitmapFactory.decodeStream(it, null, options) }
            require(options.outWidth > 0 && options.outHeight > 0)
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input -> val buffer = ByteArray(8192); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
            dao.attachment(AttachmentEntity(p.fileName, options.outWidth, options.outHeight, file.length(), digest.digest().joinToString("") { "%02x".format(it) }, options.outMimeType ?: "application/octet-stream"))
        }
        val saved = entry.copy(createdAt = old?.createdAt ?: entry.createdAt, updatedAt = System.currentTimeMillis(), revision = expected + 1, blocks = blocks, body = blocks.plainText(), isPinned = old?.isPinned ?: entry.isPinned, trashedAt = old?.trashedAt ?: entry.trashedAt)
        val record = RecordEntity(saved.id, saved.date?.toString(), saved.title, saved.locked, saved.createdAt, saved.updatedAt, saved.revision, saved.encryptedPayload, saved.isPinned, saved.trashedAt)
        if (old == null) dao.insert(record) else dao.update(record)
        dao.clearBlocks(saved.id)
        dao.insertBlocks(blocks.mapIndexed { i, b -> b.toEntity(saved.id, i) })
        return saved
    }
    suspend fun restoreBatch(records: List<PreviewEntry>, removeIds: Set<String>, expected: Map<String, Long>): List<PreviewEntry> = guarded { db.withTransaction {
        val before = load()
        if (before.associate { it.id to it.revision } != expected) throw RecordConflictException()
        require(removeIds.all { id -> before.any { it.id == id } })
        require(records.map { it.id }.distinct().size == records.size)
        require(records.none { incoming -> before.any { it.id == incoming.id && it.id !in removeIds } })
        records.forEach(BackupLimits::validateRecord)
        records.forEach { record ->
            ChecklistDocumentRules.validate(record)
        }
        val finalRecords = before.filterNot { it.id in removeIds } + records
        require(finalRecords.size <= BackupLimits.MAX_RECORDS)
        requireRestoreTextCapacity(finalRecords)
        require(finalRecords.sumOf { it.document().size.toLong() } <= BackupLimits.MAX_TOTAL_BLOCKS)
        val dates = finalRecords.mapNotNull { it.date }; require(dates.distinct().size == dates.size)
        val files = finalRecords.flatMap { it.document().filterIsInstance<DocumentBlock.Picture>().map { p -> p.fileName } }.toSet()
        require(files.sumOf { attachmentResolver(it).length() } <= BackupLimits.MAX_TOTAL_IMAGE_BYTES)
        val incomingFiles = records.flatMap { it.document().filterIsInstance<DocumentBlock.Picture>().map { p -> p.fileName } }.toSet()
        incomingFiles.forEach { name ->
            val file = attachmentResolver(name); require(file.isFile && file.length() in 1..BackupLimits.MAX_IMAGE_BYTES)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            file.inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
            require(bounds.outWidth > 0 && bounds.outHeight > 0)
            val hash = com.zpw.jianji.core.export.BackupCodec.hash(file)
            dao.attachment(AttachmentEntity(name, bounds.outWidth, bounds.outHeight, file.length(), hash, bounds.outMimeType ?: "application/octet-stream"))
        }
        // A single transaction: preflight every row, then replace rows and ordered blocks without quadratic reloading.
        removeIds.forEach { dao.delete(it) }
        records.filter { it.locked }.forEach { verifyCipher(it) }
        records.forEach { incoming ->
            val revision = maxOf(incoming.revision, (expected[incoming.id] ?: 0) + 1, 1)
            dao.insert(RecordEntity(incoming.id, incoming.date?.toString(), incoming.title, incoming.locked, incoming.createdAt, incoming.updatedAt, revision, incoming.encryptedPayload, incoming.isPinned, incoming.trashedAt))
            dao.insertBlocks((if(incoming.locked) emptyList() else incoming.document()).mapIndexed { index, block -> block.toEntity(incoming.id, index) })
        }
        load()
    } }
    private fun verifyCipher(record: PreviewEntry) {
        require(record.locked && record.title.isEmpty() && record.body.isEmpty() && record.blocks.isEmpty())
        EncryptedPayload.parse(requireNotNull(record.encryptedPayload)).envelopes().forEach { envelope ->
            val file = attachmentResolver(envelope.fileName)
            require(file.isFile && file.length() == envelope.bytes && BackupCodec.hash(file) == envelope.sha256)
        }
    }
    suspend fun sealBatch(updates: List<PreviewEntry>, expected: Map<String, Long>, verifier: String? = null): List<PreviewEntry> = guarded {
        db.openHelper.writableDatabase.query("PRAGMA secure_delete=ON").use { check(it.moveToFirst() && it.getInt(0) == 1) }
        db.withTransaction {
            val before = load()
            updates.forEach { update ->
                val old = before.firstOrNull { it.id == update.id } ?: throw RecordConflictException()
                if (old.revision != expected[old.id]) throw RecordConflictException()
                if (!old.locked) {
                    val own = old.document().filterIsInstance<DocumentBlock.Picture>().map { it.fileName }.toSet()
                    val others = before.filter { it.id != old.id && !it.locked }.flatMap { it.document().filterIsInstance<DocumentBlock.Picture>().map { p -> p.fileName } }.toSet()
                    require(own.intersect(others).isEmpty()) { "图片存在其他明文引用" }
                }
                verifyCipher(update)
            }
            updates.forEach { update ->
                val old = before.first { it.id == update.id }
                dao.clearBlocks(update.id)
                dao.update(RecordEntity(old.id, old.date?.toString(), "", true, old.createdAt, System.currentTimeMillis(), old.revision + 1, update.encryptedPayload, old.isPinned, old.trashedAt))
            }
            if (verifier != null) dao.setPassword(PasswordEntity(verifier = verifier))
            load()
        }
    }
    suspend fun unseal(entry: PreviewEntry, expectedRevision: Long): PreviewEntry = guarded {
        db.withTransaction {
            val old = load().firstOrNull { it.id == entry.id } ?: throw RecordConflictException()
            if (!old.locked || old.revision != expectedRevision) throw RecordConflictException()
            dao.update(RecordEntity(old.id, old.date?.toString(), "", false, old.createdAt, old.updatedAt, old.revision, null, old.isPinned, old.trashedAt))
            persist(entry.copy(locked = false, encryptedPayload = null), expectedRevision)
        }
    }
    suspend fun compactSensitiveStorage() = guarded {
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { cursor ->
            if (cursor.moveToFirst()) check(cursor.getInt(0) == 0) { "数据库正在使用，敏感清理未完成" }
        }
    }
    suspend fun delete(id: String, expectedRevision: Long) = guarded { db.withTransaction {
        val old = load().find { it.id == id } ?: throw RecordConflictException()
        if (old.revision != expectedRevision) throw RecordConflictException()
        dao.delete(id)
    } }
    suspend fun setPinned(id: String, pinned: Boolean, expectedRevision: Long): PreviewEntry = guarded { db.withTransaction {
        val old = load().find { it.id == id } ?: throw RecordConflictException()
        if (old.revision != expectedRevision) throw RecordConflictException()
        val updated = old.copy(isPinned = pinned, revision = old.revision + 1)
        dao.update(RecordEntity(updated.id, updated.date?.toString(), if (updated.locked) "" else updated.title, updated.locked, updated.createdAt, System.currentTimeMillis(), updated.revision, updated.encryptedPayload, pinned, updated.trashedAt))
        load().first { it.id == id }
    } }
    suspend fun trash(id: String, expectedRevision: Long): PreviewEntry = guarded { db.withTransaction {
        val old = load().find { it.id == id } ?: throw RecordConflictException()
        if (old.revision != expectedRevision) throw RecordConflictException()
        val now = System.currentTimeMillis()
        dao.update(RecordEntity(old.id, old.date?.toString(), if (old.locked) "" else old.title, old.locked, old.createdAt, now, old.revision + 1, old.encryptedPayload, old.isPinned, now))
        load().first { it.id == id }
    } }
    suspend fun restoreFromTrash(id: String, expectedRevision: Long): PreviewEntry = guarded { db.withTransaction {
        val old = load().find { it.id == id } ?: throw RecordConflictException()
        if (old.revision != expectedRevision || old.trashedAt == null) throw RecordConflictException()
        dao.update(RecordEntity(old.id, old.date?.toString(), if (old.locked) "" else old.title, old.locked, old.createdAt, System.currentTimeMillis(), old.revision + 1, old.encryptedPayload, old.isPinned, null))
        load().first { it.id == id }
    } }
    private fun loadPendingCleanup(): LinkedHashSet<String> {
        if (!cleanupJournal.isFile) return linkedSetOf()
        try {
            val array = org.json.JSONArray(cleanupJournal.readText())
            return linkedSetOf<String>().apply {
                for (i in 0 until array.length()) {
                    val name = array.get(i) as? String
                        ?: throw CleanupJournalException("附件清理日志格式异常，已停止自动清理。")
                    if (!BackupLimits.safeImage(name)) {
                        throw CleanupJournalException("附件清理日志包含非法文件名，已停止自动清理。")
                    }
                    add(name)
                }
            }
        } catch (e: CleanupJournalException) {
            throw e
        } catch (e: Exception) {
            throw CleanupJournalException("附件清理日志损坏，已停止自动清理，请重试或联系维护者。", e)
        }
    }

    private fun savePendingCleanup(names: Set<String>) {
        cleanupJournal.parentFile?.mkdirs()
        names.forEach { name ->
            if (!BackupLimits.safeImage(name)) throw CleanupJournalException("拒绝写入非法附件清理候选")
        }
        val temp = File(cleanupJournal.parentFile, cleanupJournal.name + ".tmp-${System.nanoTime()}")
        try {
            FileOutputStream(temp).use { output ->
                output.write(org.json.JSONArray(names.toList()).toString().toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            try {
                Files.move(temp.toPath(), cleanupJournal.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) {
                throw CleanupJournalException("设备不支持附件清理日志的原子写入，已保留原日志。", e)
            }
        } catch (e: CleanupJournalException) {
            temp.delete()
            throw e
        } catch (e: Exception) {
            temp.delete()
            throw CleanupJournalException("附件清理日志写入失败，已保留原日志。", e)
        }
    }

    private fun refsOf(record: PreviewEntry): Set<String> = if (record.locked) {
        record.encryptedPayload?.let { EncryptedPayload.parse(it).envelopes().map { envelope -> envelope.fileName }.toSet() }.orEmpty()
    } else {
        record.document().filterIsInstance<DocumentBlock.Picture>().map { it.fileName }.toSet()
    }

    private fun deleteUnreferencedFiles(candidates: Set<String>): Boolean {
        val pending = loadPendingCleanup()
        candidates.forEach { name ->
            if (!name.endsWith(".bin")) {
                val file = attachmentResolver(name)
                if (!file.exists() || file.delete()) pending.remove(name) else pending.add(name)
            }
        }
        savePendingCleanup(pending)
        return pending.isEmpty()
    }

    /** Retry files left after a committed delete; references are re-read before every deletion. */
    suspend fun retryPendingCleanup(): Boolean = cleanupLogMutex.withLock {
        val pending = loadPendingCleanup()
        if (pending.isEmpty()) return@withLock true
        val referenced = referencedAttachments()
        pending.removeAll(referenced)
        savePendingCleanup(pending)
        deleteUnreferencedFiles(pending)
    }

    fun pendingCleanupFiles(): Set<String> = loadPendingCleanup()

    /**
     * Persist both ordinary and ciphertext candidates before deleting the database row. A journal
     * write failure leaves the record untouched. Cleanup is retried after commit and never relies
     * on an in-memory list.
     */
    suspend fun permanentlyDelete(
        id: String,
        expectedRevision: Long,
        prepareCiphertext: (suspend (Set<String>) -> Unit)? = null
    ): Boolean = cleanupLogMutex.withLock {
        guarded {
        val old = load().find { it.id == id } ?: throw RecordConflictException()
        if (old.revision != expectedRevision) throw RecordConflictException()
        val refs = refsOf(old)
        val ordinary = refs.filterNot { it.endsWith(".bin") }
        val ciphertext = refs.filter { it.endsWith(".bin") }.toSet()
        if (ciphertext.isNotEmpty() && prepareCiphertext == null) {
            throw CleanupJournalException("删除加密记录前缺少密文清理日志调度")
        }
        val pending = loadPendingCleanup().apply { addAll(ordinary) }
        savePendingCleanup(pending)
        prepareCiphertext?.invoke(ciphertext)
        db.withTransaction {
            val current = load().find { it.id == id } ?: throw RecordConflictException()
            if (current.revision != expectedRevision) throw RecordConflictException()
            dao.delete(id)
            dao.clearUnusedAttachmentMetadata()
        }
        val after = runCatching { referencedAttachments() }.getOrElse { return@guarded false }
        pending.removeAll(after)
        savePendingCleanup(pending)
        deleteUnreferencedFiles(pending)
        }
    }
    suspend fun convert(noteId: String, date: LocalDate, append: Boolean, expectedTargetRevision: Long?, expectedSourceRevision: Long? = null): PreviewEntry = guarded { db.withTransaction {
        val all = load()
        val note = all.find { it.id == noteId } ?: throw RecordConflictException()
        if (expectedSourceRevision != null && note.revision != expectedSourceRevision) throw RecordConflictException()
        require(note.date == null && !note.locked)
        require(note.document().none { it is DocumentBlock.Checklist }) { "待办清单不能转成日记" }
        val target = all.find { it.date == date }
        if (target?.revision != expectedTargetRevision) throw RecordConflictException()
        if (target == null) persist(note.copy(date = date), note.revision) else {
            require(append && !target.locked)
            val added = (if (note.title.isBlank()) emptyList() else listOf(DocumentBlock.Text(note.title))) + note.document()
            val blocks = target.document() + added.map { when (it) {
                is DocumentBlock.Text -> it.copy(id = UUID.randomUUID().toString())
                is DocumentBlock.Picture -> it.copy(id = UUID.randomUUID().toString())
                // Confirmed product decision: checklist notes are not converted to diaries.
                is DocumentBlock.Checklist -> throw RecordStorageException(UnsupportedOperationException("待办清单不能转成日记"))
            } }
            dao.delete(note.id)
            val saved = persist(target.copy(blocks = blocks), target.revision)
            saved
        }
    } }
    private suspend fun <T> guarded(action: suspend () -> T): T = try { action() } catch (e: CancellationException) { throw e } catch (e: RecordConflictException) { throw e } catch (e: RecordStorageException) { throw e } catch (e: android.database.sqlite.SQLiteConstraintException) { throw RecordConflictException() } catch (e: Exception) { throw RecordStorageException(e) }
}
