package com.zpw.jianji.core.text

import android.icu.text.BreakIterator
import com.zpw.jianji.prototype.DocumentBlock
import java.util.Locale

/**
 * Counts user-visible grapheme clusters in body text. Whitespace is excluded; punctuation and
 * digits count. Android ICU handles surrogate pairs, ZWJ emoji, flags and skin-tone modifiers.
 */
object CharacterCount {
    fun ofText(text: String): Int {
        if (text.isEmpty()) return 0
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        var count = 0
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val cluster = text.substring(start, end)
            if (cluster.any { !isUnicodeWhitespace(it) }) count++
            start = end
            end = iterator.next()
        }
        return count
    }

    /** Unicode spaces such as NBSP are not all covered by Character.isWhitespace. */
    private fun isUnicodeWhitespace(c: Char): Boolean =
        Character.isWhitespace(c) || Character.isSpaceChar(c) ||
            c == '\u0085' || c == '\u200B' || c == '\uFEFF'

    fun ofBlocks(blocks: List<DocumentBlock>): Int =
        blocks.filterIsInstance<DocumentBlock.Text>().sumOf { ofText(it.text) }
}
