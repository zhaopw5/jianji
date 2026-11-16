package com.zpw.jianji

import com.zpw.jianji.prototype.*
import org.junit.Assert.*
import org.junit.Test

class ConversionTest {
    @Test fun conversionMovesNoteAndKeepsTextAndDate() {
        val state = PrototypeState()
        val note = state.entries.first { it.date == null }
        val date = state.today.minusMonths(2)
        state.open(note)
        assertEquals(ConversionResult.SUCCESS, state.convertNoteToDiary(date))
        assertFalse(state.entries.any { it.id == note.id })
        val diary = state.entries.single { it.date == date }
        assertEquals(note.title, diary.title)
        assertEquals(note.body, diary.body)
        assertEquals(note.createdAt, diary.createdAt)
        assertEquals(Section.DIARY, state.section)
        assertEquals(java.time.YearMonth.from(date), state.month)
        assertEquals(diary, state.active)
    }
    @Test fun existingDiaryRequiresExplicitAppendAndDoesNotDuplicate() {
        val state = PrototypeState()
        val note = state.entries.first { it.date == null }
        val original = state.entries.first { it.date == state.today }
        state.open(note)
        assertEquals(ConversionResult.CONFLICT, state.convertNoteToDiary(state.today))
        assertTrue(state.entries.contains(note))
        assertEquals(original, state.entries.first { it.date == state.today })
        assertEquals(ConversionResult.SUCCESS, state.convertNoteToDiary(state.today, append = true))
        val updated = state.active!!
        assertEquals(original.title, updated.title)
        assertTrue(updated.body.startsWith(original.body))
        assertTrue(updated.body.contains(note.title + "\n\n" + note.body))
        assertEquals(ConversionResult.NOT_A_NOTE, state.convertNoteToDiary(state.today, append = true))
        assertEquals(updated, state.active)
    }
    @Test fun lockedAndFutureDatesNeverConsumeNote() {
        val state = PrototypeState()
        val note = state.entries.first { it.date == null }
        val before = state.entries.toList()
        state.open(note)
        assertEquals(ConversionResult.LOCKED, state.convertNoteToDiary(state.entries.first { it.locked }.date!!, append = true))
        assertEquals(ConversionResult.FUTURE_DATE, state.convertNoteToDiary(state.today.plusDays(1)))
        assertEquals(before, state.entries.toList())
    }
}
