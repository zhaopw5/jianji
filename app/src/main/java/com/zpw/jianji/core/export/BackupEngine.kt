package com.zpw.jianji.core.export

import android.content.Context
import androidx.room.withTransaction
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.prototype.*
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import com.zpw.jianji.core.security.EncryptedPayload
import com.zpw.jianji.core.security.SensitiveOperations
import kotlinx.coroutines.sync.withLock

enum class ImportKind { NEW, DUPLICATE, CONFLICT, AMBIGUOUS }
data class ImportRow(val incoming: PreviewEntry, val locals: List<PreviewEntry>, val kind: ImportKind)
class ImportPlan(val backup: DecodedBackup, val rows: List<ImportRow>, val expected: Map<String, Long>) : Closeable {
    override fun close() = backup.close()
}

class BackupEngine(context: Context, private val repository: RecordRepository) {
    private val images by lazy { LocalImages(context.applicationContext) }
    private val root = File(context.noBackupFilesDir, "backup-work").apply { mkdirs() }
    private val staging = File(root, "staging").apply { mkdirs() }
    private val recovery = File(root, "before-last-import.json")
    private val marker = File(root, "after-last-import.signature")
    private val olderRecovery = File(root, "previous-import.json")
    private val olderMarker = File(root, "previous-import.signature")
    companion object { private val operationLock = kotlinx.coroutines.sync.Mutex() }
    private fun signature(records: List<PreviewEntry>) = records.sortedBy { it.id }.joinToString("\n") { "${it.id}:${it.revision}" }
    suspend fun export(output: OutputStream, version: String, readable: Boolean = false, checkCancelled: () -> Unit = {}) = SensitiveOperations.mutex.withLock { exportInternal(output, version, readable, checkCancelled) }
    /** Export an explicit selection; still serialized with encryption/backup operations. */
    suspend fun exportRecords(records: List<PreviewEntry>, output: OutputStream, version: String) = SensitiveOperations.mutex.withLock {
        LocalImages.protectDraft(records.flatMap(BackupCodec::references))
        BackupCodec.write(records, images::file, output, version)
    }
    /** Render selected records as one readable TXT. Encrypted records are never decrypted here. */
    fun writeReadableText(records: List<PreviewEntry>, output: OutputStream) {
        records.forEachIndexed { index, entry ->
            if (index > 0) output.write("\n\n────────\n\n".toByteArray(Charsets.UTF_8))
            if (entry.locked) {
                output.write("加密记录（不解密，请用完整 JSON 备份恢复）\n".toByteArray(Charsets.UTF_8))
            } else {
                output.write(ReadableExport.text(entry).toByteArray(Charsets.UTF_8))
            }
        }
    }
    suspend fun prepare(input: InputStream, checkCancelled: () -> Unit = {}): ImportPlan = SensitiveOperations.mutex.withLock { prepareInternal(input, checkCancelled) }
    suspend fun apply(plan: ImportPlan, replaceIds: Set<String>, version: String, checkCancelled: () -> Unit = {}): Int = SensitiveOperations.mutex.withLock { applyInternal(plan, replaceIds, version, checkCancelled) }
    suspend fun undo(checkCancelled: () -> Unit = {}) = SensitiveOperations.mutex.withLock { undoInternal(checkCancelled) }
    suspend fun exportRecovery(output: OutputStream) = SensitiveOperations.mutex.withLock { exportRecoveryInternal(output) }
    private suspend fun snapshot(): List<PreviewEntry> = repository.db.withTransaction {
        repository.list().also { records -> LocalImages.protectDraft(records.flatMap(BackupCodec::references)) }
    }
    private suspend fun exportInternal(output: OutputStream, version: String, readable: Boolean = false, checkCancelled: () -> Unit = {}) {
        val records = snapshot()
        if (readable) ReadableExport.zip(records, images::file, output, checkCancelled)
        else BackupCodec.write(records, images::file, output, version, checkCancelled)
    }
    private suspend fun prepareInternal(input: InputStream, checkCancelled: () -> Unit = {}): ImportPlan {
        staging.listFiles()?.filter { it.isDirectory && it.name.matches(Regex("[0-9a-f-]{36}")) && it.canonicalFile.parentFile == staging.canonicalFile && System.currentTimeMillis() - it.lastModified() > 7L * 86400000 }?.forEach { it.deleteRecursively() }
        staging.mkdirs()
        val decoded = BackupCodec.read(input, staging, checkCancelled)
        try {
            val current = snapshot()
            val rows = decoded.records.map { incoming ->
                checkCancelled()
                val matches = current.filter { it.id == incoming.id || (incoming.date != null && it.date == incoming.date) }
                val kind = when {
                    matches.isEmpty() -> ImportKind.NEW
                    matches.size > 1 || (matches.any { it.locked } && !incoming.locked) -> ImportKind.AMBIGUOUS
                    equivalent(incoming, matches.single(), decoded.attachments) -> ImportKind.DUPLICATE
                    else -> ImportKind.CONFLICT
                }
                ImportRow(incoming, matches, kind)
            }
            return ImportPlan(decoded, rows, current.associate { it.id to it.revision })
        } catch (e: Throwable) { decoded.close(); throw e }
    }
    private fun equivalent(a: PreviewEntry, b: PreviewEntry, source: Map<String, File>): Boolean {
        if (a.locked || b.locked) {
            if (!a.locked || !b.locked || a.id != b.id || a.date != b.date) return false
            val x = EncryptedPayload.parse(requireNotNull(a.encryptedPayload)); val y = EncryptedPayload.parse(requireNotNull(b.encryptedPayload))
            return x.version == y.version && x.contextId == y.contextId && x.envelopes().map { it.sha256 } == y.envelopes().map { it.sha256 }
        }
        if (a.title != b.title || a.date != b.date || a.createdAt != b.createdAt || a.updatedAt != b.updatedAt) return false
        val x = a.document(); val y = b.document()
        if (x.size != y.size) return false
        return x.zip(y).all { (left, right) -> when {
            left is DocumentBlock.Text && right is DocumentBlock.Text -> left.text == right.text
            left is DocumentBlock.Picture && right is DocumentBlock.Picture -> runCatching { BackupCodec.hash(source.getValue(left.fileName)) == BackupCodec.hash(images.file(right.fileName)) }.getOrDefault(false)
            left is DocumentBlock.Checklist && right is DocumentBlock.Checklist -> left == right
            else -> false
        } }
    }
    private suspend fun applyInternal(plan: ImportPlan, replaceIds: Set<String>, version: String, checkCancelled: () -> Unit = {}): Int {
        root.mkdirs(); staging.mkdirs()
        operationLock.lock()
        try {
            val before = snapshot()
            if (olderRecovery.isFile && olderMarker.isFile && olderMarker.readText() == signature(before) && (!marker.exists() || marker.readText() != signature(before))) {
                Files.copy(olderRecovery.toPath(), recovery.toPath(), StandardCopyOption.REPLACE_EXISTING)
                Files.copy(olderMarker.toPath(), marker.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            check(before.associate { it.id to it.revision } == plan.expected) { "本机记录已变化，请重新选择备份并预览" }
            val selected = plan.rows.filter { it.kind == ImportKind.NEW || (it.kind == ImportKind.CONFLICT && it.incoming.id in replaceIds) }
            if (selected.isEmpty()) return 0
            check(replaceIds.all { id -> plan.rows.any { it.incoming.id == id && it.kind == ImportKind.CONFLICT } })
            checkCancelled()
            // Verify a complete recovery point before any local content can be replaced.
            val pending = File(root, "recovery-pending.json")
            var swappedRecovery = false
            var databaseCommitted = false
            try {
                FileOutputStream(pending).use { out -> BackupCodec.write(before, images::file, out, version, checkCancelled); out.fd.sync() }
                pending.inputStream().use { BackupCodec.read(it, staging, checkCancelled).close() }
                // Keep the preceding undo point intact until this new restore actually commits.
                if (recovery.exists()) Files.copy(recovery.toPath(), olderRecovery.toPath(), StandardCopyOption.REPLACE_EXISTING)
                else olderRecovery.delete()
                if (marker.exists()) Files.copy(marker.toPath(), olderMarker.toPath(), StandardCopyOption.REPLACE_EXISTING)
                else olderMarker.delete()
                swappedRecovery = true
                check(!marker.exists() || marker.delete()) { "旧撤销标记无法更新" }
                Files.move(pending.toPath(), recovery.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                val mapped = install(selected.map { it.incoming }, plan.backup.attachments, checkCancelled)
                checkCancelled()
                val removals = selected.flatMap { it.locals.map { local -> local.id } }.toSet()
                val after = repository.restoreBatch(mapped, removals, plan.expected)
                databaseCommitted = true
                runCatching { marker.writeText(signature(after)) }
                return selected.size
            } finally {
                pending.delete()
                if (swappedRecovery && !databaseCommitted) {
                    if (olderRecovery.exists()) Files.move(olderRecovery.toPath(), recovery.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) else recovery.delete()
                    if (olderMarker.exists()) Files.move(olderMarker.toPath(), marker.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) else marker.delete()
                }
            }
        } finally { operationLock.unlock() }
    }
    private fun install(records: List<PreviewEntry>, files: Map<String, File>, checkCancelled: () -> Unit): List<PreviewEntry> {
        val mapping = linkedMapOf<String, String>()
        records.flatMap(BackupCodec::references).distinct().forEach { name ->
            checkCancelled()
            val imported = images.installVerified(files.getValue(name))
            check(BackupCodec.hash(images.file(imported)) == BackupCodec.hash(files.getValue(name))) { "图片写入校验失败" }
            LocalImages.protectDraft(listOf(imported)); mapping[name] = imported
        }
        return records.map { record -> if (record.locked) record.copy(encryptedPayload = EncryptedPayload.parse(requireNotNull(record.encryptedPayload)).remapFiles(mapping).toJson())
            else record.copy(blocks = record.document().map { b -> if (b is DocumentBlock.Picture) b.copy(fileName = mapping.getValue(b.fileName)) else b }) }
    }
    fun hasRecovery(): Boolean = recovery.isFile
    private fun exportRecoveryInternal(output: OutputStream) { check(recovery.isFile); recovery.inputStream().use { it.copyTo(output) }; output.flush() }
    private suspend fun undoInternal(checkCancelled: () -> Unit = {}) {
        root.mkdirs(); staging.mkdirs()
        operationLock.lock()
        try {
            val current = snapshot()
            val point = when {
                recovery.isFile && marker.isFile && marker.readText() == signature(current) -> recovery
                olderRecovery.isFile && olderMarker.isFile && olderMarker.readText() == signature(current) -> olderRecovery
                else -> error("恢复后已有其他修改或没有完整撤销标记，不能直接撤销；请导出恢复点后按冲突预览恢复")
            }
            point.inputStream().use { input -> BackupCodec.read(input, staging, checkCancelled).use { decoded ->
                val records = install(decoded.records, decoded.attachments, checkCancelled)
                checkCancelled()
                repository.restoreBatch(records, current.map { it.id }.toSet(), current.associate { it.id to it.revision })
            } }
            marker.delete()
            olderMarker.delete()
        } finally { operationLock.unlock() }
    }
}
