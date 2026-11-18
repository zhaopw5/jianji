package com.zpw.jianji.prototype

import java.util.UUID

sealed interface DocumentBlock {
    val id: String
    data class Text(val text: String = "", override val id: String = UUID.randomUUID().toString()) : DocumentBlock
    data class Picture(val fileName: String, override val id: String = UUID.randomUUID().toString()) : DocumentBlock
}

fun List<DocumentBlock>.plainText(): String = filterIsInstance<DocumentBlock.Text>().filter { it.text.isNotEmpty() }.joinToString("\n\n") { it.text }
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
    return blocks.take(index) + listOf(source.copy(text = source.text.take(at)), DocumentBlock.Picture(fileName), DocumentBlock.Text(source.text.drop(at))) + blocks.drop(index + 1)
}

fun removePicture(blocks: List<DocumentBlock>, id: String): List<DocumentBlock> {
    val index = blocks.indexOfFirst { it.id == id && it is DocumentBlock.Picture }
    if (index < 0) return blocks
    val before = blocks.getOrNull(index - 1) as? DocumentBlock.Text
    val after = blocks.getOrNull(index + 1) as? DocumentBlock.Text
    return if (before != null && after != null)
        blocks.take(index - 1) + before.copy(text = before.text + after.text) + blocks.drop(index + 2)
    else blocks.filterNot { it.id == id }
}
