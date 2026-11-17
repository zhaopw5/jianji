package com.zpw.jianji.core.repository

import android.graphics.BitmapFactory
import androidx.room.withTransaction
import com.zpw.jianji.core.database.*
import com.zpw.jianji.prototype.*
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RecordConflictException : Exception("记录已变化，请重新打开后重试")
class RecordStorageException(cause: Throwable? = null) : Exception("保存失败，请保留当前内容并重试", cause)

class RecordRepository(val db: JianjiDatabase, private val attachmentResolver: (String) -> File) {
    private val dao get() = db.records()
    private suspend fun load(): List<PreviewEntry> = dao.records().map { r ->
        val blocks = dao.blocks(r.id).map { b -> b.attachmentId?.let { DocumentBlock.Picture(it, b.blockId) } ?: DocumentBlock.Text(b.text.orEmpty(), b.blockId) }
        PreviewEntry(r.id, r.date?.let(LocalDate::parse), r.title, blocks.plainText(), r.locked, r.createdAt, blocks, r.updatedAt, r.revision)
    }
    suspend fun list(): List<PreviewEntry> = guarded { db.withTransaction { load() } }
    fun observe(): Flow<List<PreviewEntry>> = dao.observeRecords().map { list() }
    suspend fun referencedAttachments(): Set<String> = guarded { dao.referenced().toSet() }
    suspend fun get(id: String): PreviewEntry? = list().find { it.id == id }
    suspend fun save(entry: PreviewEntry, expectedRevision: Long): PreviewEntry = guarded { db.withTransaction { persist(entry, expectedRevision) } }
    private suspend fun persist(entry: PreviewEntry, expected: Long): PreviewEntry {
        val all = load()
        val old = all.find { it.id == entry.id }
        if ((old?.revision ?: 0) != expected || (old == null && expected != 0L)) throw RecordConflictException()
        if (old?.locked == true) throw RecordStorageException()
        val blocks = entry.document()
        if (old == null && entry.title.isBlank() && blocks.all { it is DocumentBlock.Text && it.text.isBlank() }) return entry.copy(revision = 0)
        if (entry.date != null && all.any { it.date == entry.date && it.id != entry.id }) throw RecordConflictException()
        require(blocks.count { it is DocumentBlock.Picture } <= 12)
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
        val saved = entry.copy(createdAt = old?.createdAt ?: entry.createdAt, updatedAt = System.currentTimeMillis(), revision = expected + 1, blocks = blocks, body = blocks.plainText())
        val record = RecordEntity(saved.id, saved.date?.toString(), saved.title, saved.locked, saved.createdAt, saved.updatedAt, saved.revision)
        if (old == null) dao.insert(record) else dao.update(record)
        dao.clearBlocks(saved.id)
        dao.insertBlocks(blocks.mapIndexed { i, b -> BlockEntity(saved.id, i, b.id, (b as? DocumentBlock.Text)?.text, (b as? DocumentBlock.Picture)?.fileName) })
        return saved
    }
    suspend fun delete(id: String, expectedRevision: Long) = guarded { db.withTransaction {
        val old = load().find { it.id == id } ?: throw RecordConflictException()
        if (old.revision != expectedRevision) throw RecordConflictException()
        dao.delete(id)
    } }
    suspend fun convert(noteId: String, date: LocalDate, append: Boolean, expectedTargetRevision: Long?, expectedSourceRevision: Long? = null): PreviewEntry = guarded { db.withTransaction {
        val all = load()
        val note = all.find { it.id == noteId } ?: throw RecordConflictException()
        if (expectedSourceRevision != null && note.revision != expectedSourceRevision) throw RecordConflictException()
        require(note.date == null && !note.locked)
        val target = all.find { it.date == date }
        if (target?.revision != expectedTargetRevision) throw RecordConflictException()
        if (target == null) persist(note.copy(date = date), note.revision) else {
            require(append && !target.locked)
            val added = (if (note.title.isBlank()) emptyList() else listOf(DocumentBlock.Text(note.title))) + note.document()
            val blocks = target.document() + added.map { when (it) { is DocumentBlock.Text -> it.copy(id = UUID.randomUUID().toString()); is DocumentBlock.Picture -> it.copy(id = UUID.randomUUID().toString()) } }
            val saved = persist(target.copy(blocks = blocks), target.revision)
            dao.delete(note.id)
            saved
        }
    } }
    private suspend fun <T> guarded(action: suspend () -> T): T = try { action() } catch (e: CancellationException) { throw e } catch (e: RecordConflictException) { throw e } catch (e: RecordStorageException) { throw e } catch (e: android.database.sqlite.SQLiteConstraintException) { throw RecordConflictException() } catch (e: Exception) { throw RecordStorageException(e) }
}
