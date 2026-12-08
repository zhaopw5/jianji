package com.zpw.jianji.prototype

import java.util.UUID

sealed interface DocumentBlock {
    val id: String
    data class Text(
        val text: String = "",
        override val id: String = UUID.randomUUID().toString(),
        val spans: List<TextSpan> = emptyList(),
        val style: TextBlockStyle = TextBlockStyle.NORMAL
    ) : DocumentBlock
    data class Picture(val fileName: String, override val id: String = UUID.randomUUID().toString()) : DocumentBlock
    data class Checklist(
        val groups: List<ChecklistGroup> = emptyList(),
        val sourceText: String? = null,
        override val id: String = UUID.randomUUID().toString()
    ) : DocumentBlock
}

/** Lightweight divider marker stored as text, so backups and encrypted documents stay compatible. */
const val DividerMark = "────────"

fun DocumentBlock.Text.isDivider(): Boolean = text == DividerMark && spans.isEmpty()

data class ChecklistGroup(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "",
    val items: List<ChecklistItem> = emptyList(),
    val color: String? = null
)

data class ChecklistItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String = "",
    val completed: Boolean = false,
    val note: String? = null
)

/** Matches progress(): an item is meaningful when it has item text. */
fun ChecklistItem.hasContent(): Boolean = text.isNotBlank()

/** Completed / total meaningful items. Blank placeholders (no text and no note) are excluded. */
fun DocumentBlock.Checklist.progress(): Pair<Int, Int> {
    val items = groups.flatMap { it.items }.filter { it.hasContent() }
    return items.count { it.completed } to items.size
}

/** Flattened, human-readable text used by body/search/capacity. Checklist source and notes are included. */
fun List<DocumentBlock>.plainText(): String = mapNotNull { block ->
    when (block) {
        is DocumentBlock.Text -> block.text.takeIf { it.isNotBlank() }
        is DocumentBlock.Picture -> null
        is DocumentBlock.Checklist -> block.displayText().takeIf { it.isNotBlank() }
    }
}.joinToString("\n\n")

/** AI source text: visible Text blocks only, blank placeholders filtered, pictures ignored. */
fun List<DocumentBlock>.organizeSourceText(): String =
    filterIsInstance<DocumentBlock.Text>()
        .mapNotNull { it.text.takeIf { text -> text.isNotBlank() } }
        .joinToString("\n\n")

/** Text shown for one checklist block; group titles, item lines and the original text. */
fun DocumentBlock.Checklist.displayText(): String = buildString {
    groups.forEach { group ->
        if (group.title.isNotBlank()) append(group.title.trimEnd()).append('\n')
        group.items.forEach { item ->
            if (item.hasContent()) {
                append(if (item.completed) "[x] " else "[ ] ").append(item.text)
                append('\n')
            }
        }
    }
    sourceText?.takeIf { it.isNotBlank() }?.let { append("原始内容：").append(it) }
}.trim()

/** True when a new record with this document would carry no user content and should not be persisted. */
fun List<DocumentBlock>.isBlankContent(): Boolean = all { block ->
    when (block) {
        is DocumentBlock.Text -> block.text.isBlank()
        is DocumentBlock.Picture -> false
        is DocumentBlock.Checklist -> block.isBlankContent()
    }
}

fun DocumentBlock.Checklist.isBlankContent(): Boolean =
    sourceText.isNullOrBlank() && groups.all { group ->
        group.title.isBlank() && group.items.all { item -> !item.hasContent() }
    }

fun List<DocumentBlock>.pictureCount(): Int = count { it is DocumentBlock.Picture }

/** Imported image-only documents need editable text slots without discarding any picture. */
fun List<DocumentBlock>.withTextSlots(): List<DocumentBlock> {
    val result = mutableListOf<DocumentBlock>()
    forEach { block ->
        if (block is DocumentBlock.Picture && (result.isEmpty() || result.last() is DocumentBlock.Picture)) result.add(DocumentBlock.Text())
        result.add(block)
    }
    if (result.isEmpty() || result.last() is DocumentBlock.Picture) result.add(DocumentBlock.Text())
    return result
}

fun insertPicture(blocks: List<DocumentBlock>, textId: String, offset: Int, fileName: String): List<DocumentBlock> {
    val index = blocks.indexOfFirst { it.id == textId && it is DocumentBlock.Text }
    require(index >= 0) { "找不到插入位置，请重新点击正文。" }
    val source = blocks[index] as DocumentBlock.Text
    val at = offset.coerceIn(0, source.text.length)
    val leftSpans = source.spans.mapNotNull { span ->
        if (span.start >= at) null else span.copy(end = minOf(span.end, at)).takeIf { it.start < it.end }
    }
    val rightSpans = source.spans.mapNotNull { span ->
        if (span.end <= at) null else span.copy(start = (span.start - at).coerceAtLeast(0), end = span.end - at).takeIf { it.start < it.end }
    }
    return blocks.take(index) + listOf(
        source.copy(text = source.text.take(at), spans = leftSpans),
        DocumentBlock.Picture(fileName),
        DocumentBlock.Text(source.text.drop(at), spans = rightSpans)
    ) + blocks.drop(index + 1)
}

fun removePicture(blocks: List<DocumentBlock>, id: String): List<DocumentBlock> {
    val index = blocks.indexOfFirst { it.id == id && it is DocumentBlock.Picture }
    if (index < 0) return blocks
    val before = blocks.getOrNull(index - 1) as? DocumentBlock.Text
    val after = blocks.getOrNull(index + 1) as? DocumentBlock.Text
    return if (before != null && after != null) {
        val shift = before.text.length
        val spans = before.spans + after.spans.map { it.copy(start = it.start + shift, end = it.end + shift) }
        blocks.take(index - 1) + before.copy(text = before.text + after.text, spans = spans.sortedBy { it.start }) + blocks.drop(index + 2)
    } else blocks.filterNot { it.id == id }
}
