package com.zpw.jianji

import com.zpw.jianji.core.text.CharacterCount
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26])
class CharacterCountSdk26Test {
    @Test fun graphemeClustersOnSdk26() {
        assertEquals(1, CharacterCount.ofText("👨‍👩‍👧‍👦"))
        assertEquals(1, CharacterCount.ofText("👍🏽"))
        assertEquals(1, CharacterCount.ofText("🇨🇳"))
        assertEquals(1, CharacterCount.ofText("e\u0301"))
        assertEquals(0, CharacterCount.ofText("\u00A0"))
        assertEquals(0, CharacterCount.ofText("\u0085"))
    }
}
