package com.zpw.jianji

import com.zpw.jianji.prototype.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.YearMonth

class PrototypeStateTest {
    @Test fun writingTodayFromPastMonthReturnsToTheWrittenMonth() {
        val state = PrototypeState()
        state.month = YearMonth.from(state.today).minusMonths(2)
        state.section = Section.DIARY
        state.newEntry(); state.draftBody = "今天"; state.finishEditing()
        assertEquals(YearMonth.from(state.today), state.month)
    }
    @Test fun midnightUpdatesNewDiaryButKeepsAlreadyOpenDraftDate() {
        var instant = Instant.parse("2026-11-16T15:59:00Z")
        val clock = object : Clock() {
            override fun getZone() = ZoneId.of("Asia/Shanghai")
            override fun withZone(zone: ZoneId): Clock = Clock.fixed(instant, zone)
            override fun instant() = instant
        }
        val state = PrototypeState(clock)
        state.section = Section.DIARY
        state.newEntry()
        instant = Instant.parse("2026-11-16T16:01:00Z")
        state.refreshToday()
        assertEquals(LocalDate.of(2026, 11, 16), state.active!!.date)
        state.draftBody = "仍归昨天"; state.finishEditing()
        state.newEntry()
        assertEquals(LocalDate.of(2026, 11, 17), state.active!!.date)
    }
    @Test fun emptyDraftDoesNotCreateRecord() {
        val state = PrototypeState()
        val before = state.entries.size
        state.newEntry(null)
        state.draftTitle = "  "; state.draftBody = "\n"
        state.finishEditing()
        assertEquals(before, state.entries.size)
    }
    @Test fun sameDiaryDateReusesEntryAndDoesNotDrift() {
        val state = PrototypeState()
        val date = LocalDate.of(2024, 2, 29)
        repeat(2) {
            state.newEntry(date); state.draftBody = "版本$it"; state.finishEditing()
        }
        assertEquals(1, state.entries.count { it.date == date })
        assertEquals("版本1", state.entries.single { it.date == date }.body)
    }
    @Test fun quicknoteEditKeepsIdentityAndCreationOrderAndAllowsClearing() {
        val state = PrototypeState()
        state.newEntry(null); state.draftBody = "想法"; state.finishEditing()
        val original = state.active!!
        state.edit(); state.draftBody = ""; state.finishEditing()
        val edited = state.entries.single { it.id == original.id }
        assertEquals(original.createdAt, edited.createdAt)
        assertEquals("", edited.body)
    }
    @Test fun lockedSampleContainsNoTitleOrBodyAndCannotEnterEditor() {
        val state = PrototypeState()
        val locked = state.entries.first { it.locked }
        assertEquals("", locked.title); assertEquals("", locked.body)
        state.newEntry(locked.date)
        assertEquals(Page.READ, state.page)
        state.edit()
        assertEquals(Page.READ, state.page)
    }
}
