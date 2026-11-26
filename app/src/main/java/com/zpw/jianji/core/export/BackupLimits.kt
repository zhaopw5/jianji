package com.zpw.jianji.core.export

import com.zpw.jianji.prototype.*
import com.zpw.jianji.core.checklist.ChecklistDocumentRules

class BackupCapacityException : IllegalArgumentException("数据超过当前完整备份格式容量。原记录仍保留，可先导出可读 ZIP，再拆分或缩减超限记录后完整备份。")

object BackupLimits {
    const val MAX_RECORDS = 10000
    const val MAX_TEXT_CHARS = 1048576
    const val MAX_BLOCK_TEXT_BYTES = 1048576
    const val MAX_TOTAL_TEXT_CHARS = 16L * 1048576
    const val MAX_TITLE_CHARS = 10000
    const val MAX_BLOCKS = 1000
    const val MAX_TOTAL_BLOCKS = 50000
    const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
    const val MAX_TOTAL_IMAGE_BYTES = 1024L * 1024 * 1024
    const val MAX_FILE_BYTES = 2L * 1024 * 1024 * 1024

    fun safeId(value: String): Boolean = value != "." && value != ".." && value.matches(Regex("[A-Za-z0-9._-]{1,128}"))
    fun safeImage(value: String): Boolean = value.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)"))

    /** Text length shared by repository, encryption and backup; Checklist contributes its full display text. */
    fun blockTextLength(blocks: List<DocumentBlock>): Long = blocks.sumOf { block ->
        when (block) {
            is DocumentBlock.Text -> block.text.length.toLong()
            is DocumentBlock.Checklist -> block.displayText().length.toLong()
            is DocumentBlock.Picture -> 0L
        }
    }

    fun recordTextLength(entry: PreviewEntry): Long = entry.title.length.toLong() + blockTextLength(entry.document())

    fun validateRecord(entry: PreviewEntry) {
        validateStructure(entry)
        ChecklistDocumentRules.validate(entry)
        val blocks = entry.document()
        if (entry.title.length > MAX_TITLE_CHARS || blocks.size > MAX_BLOCKS ||
            blockTextLength(blocks) > MAX_TEXT_CHARS ||
            blocks.filterIsInstance<DocumentBlock.Text>().any { it.text.toByteArray(Charsets.UTF_8).size > MAX_BLOCK_TEXT_BYTES } || blocks.pictureCount() > 12) throw BackupCapacityException()
    }
    fun validateStructure(entry: PreviewEntry) {
        require(safeId(entry.id))
        if (entry.locked) { require(entry.title.isEmpty() && entry.body.isEmpty() && entry.blocks.isEmpty()); com.zpw.jianji.core.security.EncryptedPayload.parse(requireNotNull(entry.encryptedPayload)) } else require(entry.encryptedPayload == null)
        require(entry.createdAt >= 0 && entry.updatedAt >= 0 && entry.revision in 0..1_000_000_000_000L)
        require(entry.date == null || entry.date.year in 1..9999)
        val blocks = entry.document()
        require(blocks.map { it.id }.distinct().size == blocks.size)
        require(blocks.all { safeId(it.id) })
        require(blocks.filterIsInstance<DocumentBlock.Picture>().all { safeImage(it.fileName) })
    }
}
