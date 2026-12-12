package com.zpw.jianji.prototype

import java.time.LocalDate

enum class Section { DIARY, QUICKNOTE }
enum class Page { HOME, READ, EDIT, AI, AI_CONFIG, AI_HISTORY, AI_MEMORY, SETTINGS, DATA, TRASH, PRIVACY }
enum class ConversionResult { SUCCESS, CONFLICT, LOCKED, FUTURE_DATE, NOT_A_NOTE }

// UI record projection. Persistent storage is owned by RecordRepository.
data class PreviewEntry(
    val id: String,
    val date: LocalDate?,
    val title: String = "",
    val body: String = "",
    val locked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val blocks: List<DocumentBlock> = emptyList(),
    val updatedAt: Long = createdAt,
    val revision: Long = 0,
    val encryptedPayload: String? = null,
    val isPinned: Boolean = false,
    val trashedAt: Long? = null
) {
    fun document(): List<DocumentBlock> = blocks.ifEmpty { listOf(DocumentBlock.Text(body, id + "-body")) }
}
