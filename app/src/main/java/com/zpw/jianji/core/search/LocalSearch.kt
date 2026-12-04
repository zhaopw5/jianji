package com.zpw.jianji.core.search

import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import java.util.Locale

enum class SearchRecordType { DIARY, QUICK_NOTE, CHECKLIST }

enum class SearchField { TITLE, TEXT, CHECKLIST_GROUP, CHECKLIST_ITEM, CHECKLIST_NOTE, CHECKLIST_SOURCE }

data class LocalSearchHit(
    val entryId: String,
    val type: SearchRecordType,
    val updatedAt: Long,
    val field: SearchField,
    val snippet: String,
    val matchStart: Int,
    val matchLength: Int
)

/**
 * Pure in-memory search over already-loaded, visible records. Locked records are never inspected,
 * and no query text is sent to AI, network or a persisted FTS index.
 */
object LocalSearch {
    fun search(entries: List<PreviewEntry>, query: String, limit: Int = 50): List<LocalSearchHit> {
        val needle = query.trim()
        if (needle.isEmpty() || limit <= 0) return emptyList()
        val lowerNeedle = needle.lowercase(Locale.ROOT)
        return entries.asSequence()
            .filterNot { it.locked || it.trashedAt != null }
            .mapNotNull { entry -> firstMatch(entry, lowerNeedle)?.let { hit -> hit.copy(entryId = entry.id, type = typeOf(entry), updatedAt = entry.updatedAt) } }
            .take(limit)
            .toList()
    }

    private fun typeOf(entry: PreviewEntry): SearchRecordType = when {
        entry.date != null -> SearchRecordType.DIARY
        entry.document().any { it is DocumentBlock.Checklist } -> SearchRecordType.CHECKLIST
        else -> SearchRecordType.QUICK_NOTE
    }

    private fun firstMatch(entry: PreviewEntry, needle: String): LocalSearchHit? {
        matchField(entry.title, needle, SearchField.TITLE)?.let { return it }
        entry.document().forEach { block ->
            when (block) {
                is DocumentBlock.Text -> matchField(block.text, needle, SearchField.TEXT)?.let { return it }
                is DocumentBlock.Picture -> Unit
                is DocumentBlock.Checklist -> {
                    matchField(block.sourceText.orEmpty(), needle, SearchField.CHECKLIST_SOURCE)?.let { return it }
                    block.groups.forEach { group ->
                        matchField(group.title, needle, SearchField.CHECKLIST_GROUP)?.let { return it }
                        group.items.forEach { item ->
                            matchField(item.text, needle, SearchField.CHECKLIST_ITEM)?.let { return it }
                            matchField(item.note.orEmpty(), needle, SearchField.CHECKLIST_NOTE)?.let { return it }
                        }
                    }
                }
            }
        }
        return null
    }

    private fun matchField(value: String, needle: String, field: SearchField): LocalSearchHit? {
        if (value.isBlank()) return null
        val index = value.lowercase(Locale.ROOT).indexOf(needle)
        if (index < 0) return null
        val start = (index - 30).coerceAtLeast(0)
        val end = (index + needle.length + 50).coerceAtMost(value.length)
        val snippet = buildString {
            if (start > 0) append('…')
            append(value.substring(start, end))
            if (end < value.length) append('…')
        }
        val leadingEllipsis = if (start > 0) 1 else 0
        return LocalSearchHit(
            entryId = "",
            type = SearchRecordType.QUICK_NOTE,
            updatedAt = 0,
            field = field,
            snippet = snippet,
            matchStart = (index - start + leadingEllipsis).coerceIn(0, snippet.length),
            matchLength = needle.length.coerceAtMost(snippet.length)
        )
    }
}
