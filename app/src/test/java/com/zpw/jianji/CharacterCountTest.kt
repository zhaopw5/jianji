package com.zpw.jianji

import com.zpw.jianji.core.text.CharacterCount
import com.zpw.jianji.prototype.DocumentBlock
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CharacterCountTest {
    @Test fun countsChineseEnglishDigitsAndPunctuation() {
        assertEquals(4, CharacterCount.ofText("你好世界"))
        assertEquals(5, CharacterCount.ofText("Hello"))
        assertEquals(6, CharacterCount.ofText("123，。!"))
    }

    @Test fun ignoresSpacesTabsAndNewlines() {
        assertEquals(3, CharacterCount.ofText(" a\tb\n c "))
        assertEquals(0, CharacterCount.ofText(" \t\n "))
    }

    @Test fun ignoresUnicodeWhitespaceIncludingNbsp() {
        assertEquals(2, CharacterCount.ofText("A\u00A0B"))
        assertEquals(0, CharacterCount.ofText("\u00A0"))
        assertEquals(0, CharacterCount.ofText("\u2007"))
        assertEquals(0, CharacterCount.ofText("\u202F"))
        assertEquals(0, CharacterCount.ofText("\u0085"))
        assertEquals(2, CharacterCount.ofText("A\u0085B"))
    }

    @Test fun countsEmojiAsVisibleGraphemes() {
        assertEquals(1, CharacterCount.ofText("😀"))
        assertEquals(1, CharacterCount.ofText("👍🏽"))
        assertEquals(1, CharacterCount.ofText("🇨🇳"))
        assertEquals(1, CharacterCount.ofText("👨‍👩‍👧‍👦"))
        assertEquals(2, CharacterCount.ofText("😀😀"))
    }

    @Test fun combinesMultipleTextBlocksAndExcludesPictures() {
        val blocks = listOf(
            DocumentBlock.Text("你好"),
            DocumentBlock.Picture("a.jpg"),
            DocumentBlock.Text("abc")
        )
        assertEquals(5, CharacterCount.ofBlocks(blocks))
    }

    @Test fun emptyTextIsZero() {
        assertEquals(0, CharacterCount.ofText(""))
        assertEquals(0, CharacterCount.ofBlocks(emptyList()))
    }
}
