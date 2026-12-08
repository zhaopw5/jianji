package com.zpw.jianji

import com.zpw.jianji.core.checklist.ChecklistCodec
import com.zpw.jianji.core.checklist.ChecklistFormatException
import com.zpw.jianji.core.checklist.ChecklistLimits
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.progress
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChecklistModelTest {
    private fun sample() = DocumentBlock.Checklist(
        id = "block-1",
        sourceText = "原始语音：买牛奶和面包",
        groups = listOf(
            ChecklistGroup("group-1", "购物", listOf(
                ChecklistItem("item-1", "牛奶", completed = false, note = "低脂"),
                ChecklistItem("item-2", "面包", completed = true)
            )),
            ChecklistGroup("group-2", "工作", listOf(
                ChecklistItem("item-3", "写日报", completed = false)
            ))
        )
    )

    @Test fun roundTripKeepsStableIdsOrderAndCompletion() {
        val original = sample()
        val raw = ChecklistCodec.encode(original)
        val decoded = ChecklistCodec.decode(raw, original.id)
        assertEquals(original, decoded)
        assertEquals(listOf("group-1", "group-2"), decoded.groups.map { it.id })
        assertEquals(listOf("item-1", "item-2"), decoded.groups[0].items.map { it.id })
        assertEquals(listOf(false, true), decoded.groups[0].items.map { it.completed })
        assertEquals("低脂", decoded.groups[0].items[0].note)
        assertEquals("原始语音：买牛奶和面包", decoded.sourceText)
        assertEquals(1 to 3, decoded.progress())
    }

    @Test fun groupColorRoundTripsAndRejectsInvalidValues() {
        val colored = sample().copy(groups = listOf(sample().groups.first().copy(color = "#FFF3B0")))
        val decoded = ChecklistCodec.decode(ChecklistCodec.encode(colored), colored.id)
        assertEquals("#FFF3B0", decoded.groups.single().color)
        val invalid = colored.copy(groups = listOf(colored.groups.single().copy(color = "red")))
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.encode(invalid) }
    }

    @Test fun emptyChecklistIsValidAndEmptyProgress() {
        val empty = DocumentBlock.Checklist(id = "block-empty")
        val decoded = ChecklistCodec.decode(ChecklistCodec.encode(empty), empty.id)
        assertEquals(empty, decoded)
        assertEquals(0 to 0, decoded.progress())
    }

    @Test fun unknownFieldsAndBadVersionAreRejected() {
        val raw = JSONObject(ChecklistCodec.encode(sample())).put("surprise", 1).toString()
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.decode(raw, "block-1") }
        val wrongVersion = JSONObject(ChecklistCodec.encode(sample())).put("version", 3).toString()
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.decode(wrongVersion, "block-1") }
    }

    @Test fun duplicateOrUnsafeIdsAreRejected() {
        val duplicate = sample().copy(groups = listOf(
            ChecklistGroup("same", "A", listOf(ChecklistItem("item", "一"))),
            ChecklistGroup("same", "B", emptyList())
        ))
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.encode(duplicate) }

        val unsafe = sample().copy(groups = listOf(
            ChecklistGroup("bad id/with slash", "A", listOf(ChecklistItem("item-1", "一")))
        ))
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.encode(unsafe) }
    }

    @Test fun itemAndSourceLimitsAreEnforced() {
        val tooMany = sample().copy(groups = listOf(
            ChecklistGroup("group", "A", List(ChecklistLimits.MAX_ITEMS + 1) { ChecklistItem("item-$it", "x") })
        ))
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.encode(tooMany) }

        val longSource = sample().copy(sourceText = "x".repeat(ChecklistLimits.MAX_SOURCE_CHARS + 1))
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.encode(longSource) }

        val longItem = sample().copy(groups = listOf(
            ChecklistGroup("group", "A", listOf(ChecklistItem("item", "x".repeat(ChecklistLimits.MAX_ITEM_TEXT_CHARS + 1))))
        ))
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.encode(longItem) }
    }

    @Test fun nonStringAndNonBooleanFieldsAreNotCoerced() {
        val base = ChecklistCodec.encode(sample())
        fun rejects(mutate: (JSONObject) -> Unit) {
            val json = JSONObject(base)
            mutate(json)
            assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.decode(json.toString(), "block-1") }
        }
        rejects { it.put("sourceText", 123) }
        rejects { it.put("version", 1.5) }
        rejects { it.getJSONArray("groups").getJSONObject(0).put("id", 123) }
        rejects { it.getJSONArray("groups").getJSONObject(0).put("title", 123) }
        rejects {
            it.getJSONArray("groups").getJSONObject(0).getJSONArray("items").getJSONObject(0).put("text", 123)
        }
        rejects {
            it.getJSONArray("groups").getJSONObject(0).getJSONArray("items").getJSONObject(0).put("completed", "true")
        }
        rejects {
            it.getJSONArray("groups").getJSONObject(0).getJSONArray("items").getJSONObject(0).put("note", 123)
        }
    }

    @Test fun duplicateJsonKeysAreRejected() {
        val duplicateTopLevel = """{"version":1,"sourceText":null,"sourceText":"重复","groups":[]}"""
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.decode(duplicateTopLevel, "block-1") }

        val duplicateNested = """{"version":1,"sourceText":null,"groups":[{"id":"group","title":"标题","items":[{"id":"item","text":"一","text":"二","completed":false,"note":null}]}]}"""
        assertThrows(ChecklistFormatException::class.java) { ChecklistCodec.decode(duplicateNested, "block-1") }
    }

    @Test fun blankItemsAreExcludedFromProgressButNoteOnlyItemsCount() {
        val checklist = sample().copy(groups = listOf(
            ChecklistGroup("group", "统计", listOf(
                ChecklistItem("done", "完成项", completed = true),
                ChecklistItem("todo", "未完成项"),
                ChecklistItem("blank", "", completed = false),
                ChecklistItem("blank-done", "", completed = true),
                ChecklistItem("note-only", "", note = "只有备注")
            ))
        ))
        assertEquals(1 to 2, checklist.progress())
    }
}
