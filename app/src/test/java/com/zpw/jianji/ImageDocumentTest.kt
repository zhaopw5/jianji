package com.zpw.jianji

import com.zpw.jianji.prototype.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class ImageDocumentTest {
    @Test fun importedAdjacentImagesGainTextSlotsWithoutLosingOrder() {
        val pictures = listOf(DocumentBlock.Picture("one.png"), DocumentBlock.Picture("two.png"))
        val editable = pictures.withTextSlots()
        assertEquals(5, editable.size)
        assertTrue(editable.first() is DocumentBlock.Text && editable.last() is DocumentBlock.Text)
        assertEquals(pictures, editable.filterIsInstance<DocumentBlock.Picture>())
    }
    @Test fun pictureSplitsAtCursorAndRemovalRestoresText() {
        val text = DocumentBlock.Text("图片前\n图片后")
        val result = insertPicture(listOf(text), text.id, 4, "photo.jpg")
        assertEquals("图片前\n", (result[0] as DocumentBlock.Text).text)
        assertTrue(result[1] is DocumentBlock.Picture)
        assertEquals("图片后", (result[2] as DocumentBlock.Text).text)
        assertEquals(listOf(text), removePicture(result, result[1].id))
    }
    @Test fun imageOnlyNoteIsKeptAndConversionPreservesOrder() {
        val state = PrototypeState()
        state.newEntry(null)
        val id = state.draftBlocks.first().id
        state.addPicture("photo.jpg", id, 0)
        state.finishEditing()
        val note = state.active!!
        assertEquals(1, note.document().pictureCount())
        val date = state.today.minusMonths(2)
        assertEquals(ConversionResult.SUCCESS, state.convertNoteToDiary(date))
        assertEquals(note.blocks, state.active!!.blocks)
        assertFalse(state.entries.any { it.id == note.id })
    }
    @Test fun appendKeepsTextImagesAndOriginalDate() {
        val state = PrototypeState()
        state.newEntry(null)
        state.draftBody = "before after"
        val id = state.draftBlocks.first().id
        state.addPicture("photo.jpg", id, 7)
        state.finishEditing()
        val note = state.active!!
        assertEquals(ConversionResult.SUCCESS, state.convertNoteToDiary(state.today, true))
        val combined = state.active!!.document()
        assertEquals(note.blocks, combined.takeLast(note.blocks.size))
        assertEquals(1, combined.pictureCount())
        state.edit()
        assertEquals(combined, state.draftBlocks)
    }
    @Test fun editingTextDoesNotDropPicturesAndLimitDoesNotConsumeSource() {
        val state = PrototypeState()
        state.newEntry(null)
        repeat(13) { state.addPicture("photo$it.jpg", state.draftBlocks.last().id, 0) }
        val first = state.draftBlocks.first().id
        state.updateText(first, TextFieldValue("说明", TextRange(2)))
        assertEquals(13, state.draftBlocks.pictureCount())
        state.addPicture("extra.jpg", first, 0)
        assertEquals(14, state.draftBlocks.pictureCount())
        state.finishEditing()
        val note = state.active!!
        val target = state.entries.first { it.date == state.today }
        val targetWithImage = target.copy(blocks = listOf(DocumentBlock.Text(target.body), DocumentBlock.Picture("existing.jpg")))
        state.entries[state.entries.indexOf(target)] = targetWithImage
        assertEquals(ConversionResult.SUCCESS, state.convertNoteToDiary(state.today, true))
        assertFalse(state.entries.any { it.id == note.id })
        assertEquals(15, state.active!!.document().pictureCount())
    }
}
