package com.zpw.jianji.prototype

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.zpw.jianji.core.checklist.ChecklistFormatException
import com.zpw.jianji.core.checklist.StrictJson
import com.zpw.jianji.core.checklist.requireArray
import com.zpw.jianji.core.checklist.requireBoolean
import com.zpw.jianji.core.checklist.requireNumber
import com.zpw.jianji.core.checklist.requireObject
import com.zpw.jianji.core.checklist.requireString
import org.json.JSONArray
import org.json.JSONObject

/** Structured formatting for one Text block. No HTML is stored in the document. */
enum class TextBlockStyle { NORMAL, QUOTE, HEADING, ORDERED }

data class TextSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val highlight: Boolean = false,
    val color: String? = null,
    val strikethrough: Boolean = false
) {
    init { require(start in 0..end) }
}

private fun spanColor(hex: String?): androidx.compose.ui.graphics.Color? =
    hex?.let { runCatching { androidx.compose.ui.graphics.Color(android.graphics.Color.parseColor(it)) }.getOrNull() }

fun DocumentBlock.Text.withSpans(spans: List<TextSpan>): DocumentBlock.Text =
    copy(spans = spans.filter { it.start < it.end && it.end <= text.length }.sortedBy { it.start })

fun DocumentBlock.Text.hasFormatting(): Boolean = spans.isNotEmpty() || style != TextBlockStyle.NORMAL

/** Shift/clip spans after a plain-text edit; overlapping edits keep a conservative range. */
fun adjustTextSpans(oldText: String, newText: String, spans: List<TextSpan>): List<TextSpan> {
    if (spans.isEmpty() || oldText == newText) return spans
    var prefix = 0
    while (prefix < oldText.length && prefix < newText.length && oldText[prefix] == newText[prefix]) prefix++
    var suffix = 0
    while (suffix < oldText.length - prefix && suffix < newText.length - prefix &&
        oldText[oldText.length - 1 - suffix] == newText[newText.length - 1 - suffix]) suffix++
    val removed = oldText.length - prefix - suffix
    val inserted = newText.length - prefix - suffix
    val delta = inserted - removed
    fun map(offset: Int): Int = when {
        offset < prefix -> offset
        offset == prefix -> prefix + inserted
        offset >= oldText.length - suffix -> offset + delta
        else -> prefix + (offset - prefix).coerceAtMost(inserted)
    }
    return spans.mapNotNull { span ->
        val start = map(span.start).coerceIn(0, newText.length)
        val end = map(span.end).coerceIn(0, newText.length)
        if (start >= end) null else span.copy(start = start, end = end)
    }.distinct()
}

fun DocumentBlock.Text.annotated(): AnnotatedString = buildAnnotatedString {
    append(text)
    spans.forEach { span ->
        if (span.start >= span.end || span.end > text.length) return@forEach
        addStyle(
            SpanStyle(
                fontWeight = if (span.bold) FontWeight.Bold else null,
                background = if (span.highlight) androidx.compose.ui.graphics.Color(0xFFFFF3B0) else androidx.compose.ui.graphics.Color.Transparent,
                color = spanColor(span.color) ?: androidx.compose.ui.graphics.Color.Unspecified,
                textDecoration = if (span.strikethrough) androidx.compose.ui.text.style.TextDecoration.LineThrough else null
            ),
            span.start,
            span.end
        )
    }
}

/** Visual formatting for the editable field; text offsets are unchanged. */
fun DocumentBlock.Text.visualTransformation(): androidx.compose.ui.text.input.VisualTransformation =
    androidx.compose.ui.text.input.VisualTransformation { input ->
        val builder = AnnotatedString.Builder(input)
        spans.forEach { span ->
            if (span.start < span.end && span.end <= input.length) {
                builder.addStyle(
                    SpanStyle(
                        fontWeight = if (span.bold) FontWeight.Bold else null,
                        background = if (span.highlight) androidx.compose.ui.graphics.Color(0xFFFFF3B0) else androidx.compose.ui.graphics.Color.Transparent,
                        color = spanColor(span.color) ?: androidx.compose.ui.graphics.Color.Unspecified,
                        textDecoration = if (span.strikethrough) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                        fontSize = if (style == TextBlockStyle.HEADING) androidx.compose.ui.unit.TextUnit.Unspecified else androidx.compose.ui.unit.TextUnit.Unspecified,
                        fontStyle = if (style == TextBlockStyle.QUOTE) androidx.compose.ui.text.font.FontStyle.Italic else null
                    ),
                    span.start,
                    span.end
                )
            }
        }
        androidx.compose.ui.text.input.TransformedText(builder.toAnnotatedString(), androidx.compose.ui.text.input.OffsetMapping.Identity)
    }

/** Clip spans to a subrange; used when paragraph-level styling splits a Text block. */
fun List<TextSpan>.sliceSpans(start: Int, end: Int): List<TextSpan> = mapNotNull { span ->
    val from = maxOf(span.start, start)
    val to = minOf(span.end, end)
    if (from >= to) null else span.copy(start = from - start, end = to - start)
}

/** Toggle bold only; mixed or partial selections become fully bold, fully bold selections become plain. */
fun List<TextSpan>.toggleBold(start: Int, end: Int, textLength: Int): List<TextSpan> =
    toggleSpan(start, end, textLength, boldToggle = true)

/** Toggle highlight only; bold is preserved independently. */
fun List<TextSpan>.toggleHighlight(start: Int, end: Int, textLength: Int): List<TextSpan> =
    toggleSpan(start, end, textLength, boldToggle = false)

fun List<TextSpan>.rangeFullyFormatted(start: Int, end: Int, bold: Boolean = false, highlight: Boolean = false): Boolean {
    if (start >= end) return false
    var position = start
    while (position < end) {
        val span = firstOrNull {
            it.start <= position && it.end > position && (if (bold) it.bold else it.highlight)
        } ?: return false
        position = minOf(span.end, end)
    }
    return true
}

fun List<TextSpan>.rangeFullyStruck(start: Int, end: Int): Boolean {
    if (start >= end) return false
    var position = start
    while (position < end) {
        val span = firstOrNull { it.start <= position && it.end > position && it.strikethrough } ?: return false
        position = minOf(span.end, end)
    }
    return true
}

/** Set bold/highlight to true for a range without toggling it off; used for typing styles. */
fun List<TextSpan>.applySpanAttributes(
    start: Int,
    end: Int,
    textLength: Int,
    bold: Boolean? = null,
    highlight: Boolean? = null,
    color: String? = null,
    clearColor: Boolean = false,
    strikethrough: Boolean? = null
): List<TextSpan> {
    if (start >= end || textLength <= 0) return this
    val from = start.coerceIn(0, textLength)
    val to = end.coerceIn(from, textLength)
    if (from >= to) return this
    val cuts = sortedSetOf(0, textLength, from, to)
    forEach { cuts.add(it.start.coerceIn(0, textLength)); cuts.add(it.end.coerceIn(0, textLength)) }
    val points = cuts.toList()
    val segments = points.zipWithNext().filter { (a, b) -> a < b }.map { (a, b) ->
        val covering = filter { it.start <= a && it.end >= b }
        val selected = a >= from && b <= to
        Segment(
            start = a,
            end = b,
            bold = if (selected && bold == true) true else covering.any { it.bold },
            highlight = if (selected && highlight == true) true else covering.any { it.highlight },
            color = if (selected) {
                when {
                    clearColor -> null
                    color != null -> color
                    else -> covering.firstNotNullOfOrNull { it.color }
                }
            } else covering.firstNotNullOfOrNull { it.color },
            strikethrough = if (selected && strikethrough == true) true else covering.any { it.strikethrough },
            selected = selected
        )
    }
    val rebuilt = segments.mapNotNull { segment ->
        if (!segment.bold && !segment.highlight && segment.color == null && !segment.strikethrough) null
        else TextSpan(segment.start, segment.end, segment.bold, segment.highlight, segment.color, segment.strikethrough)
    }
    val merged = mutableListOf<TextSpan>()
    rebuilt.forEach { span ->
        val previous = merged.lastOrNull()
        if (previous != null && previous.end == span.start && previous.bold == span.bold &&
            previous.highlight == span.highlight && previous.color == span.color &&
            previous.strikethrough == span.strikethrough) {
            merged[merged.lastIndex] = previous.copy(end = span.end)
        } else merged.add(span)
    }
    return merged
}

/** Set or clear the font color for a range while preserving bold/highlight. */
fun List<TextSpan>.applyTextColor(start: Int, end: Int, textLength: Int, color: String?): List<TextSpan> {
    if (start >= end || textLength <= 0) return this
    val from = start.coerceIn(0, textLength)
    val to = end.coerceIn(from, textLength)
    if (from >= to) return this
    val cuts = sortedSetOf(0, textLength, from, to)
    forEach { cuts.add(it.start.coerceIn(0, textLength)); cuts.add(it.end.coerceIn(0, textLength)) }
    val points = cuts.toList()
    val segments = points.zipWithNext().filter { (a, b) -> a < b }.map { (a, b) ->
        val covering = filter { it.start <= a && it.end >= b }
        val selected = a >= from && b <= to
        Segment(
            start = a,
            end = b,
            bold = covering.any { it.bold },
            highlight = covering.any { it.highlight },
            color = if (selected) color else covering.firstNotNullOfOrNull { it.color },
            strikethrough = covering.any { it.strikethrough },
            selected = selected
        )
    }
    val rebuilt = segments.mapNotNull { segment ->
        if (!segment.bold && !segment.highlight && segment.color == null && !segment.strikethrough) null
        else TextSpan(segment.start, segment.end, segment.bold, segment.highlight, segment.color, segment.strikethrough)
    }
    val merged = mutableListOf<TextSpan>()
    rebuilt.forEach { span ->
        val previous = merged.lastOrNull()
        if (previous != null && previous.end == span.start && previous.bold == span.bold &&
            previous.highlight == span.highlight && previous.color == span.color &&
            previous.strikethrough == span.strikethrough) {
            merged[merged.lastIndex] = previous.copy(end = span.end)
        } else merged.add(span)
    }
    return merged
}

fun List<TextSpan>.toggleStrikethrough(start: Int, end: Int, textLength: Int): List<TextSpan> =
    toggleSpan(start, end, textLength, boldToggle = false, strikeToggle = true)

private fun List<TextSpan>.toggleSpan(
    start: Int,
    end: Int,
    textLength: Int,
    boldToggle: Boolean,
    strikeToggle: Boolean = false
): List<TextSpan> {
    if (start >= end || textLength <= 0) return this
    val from = start.coerceIn(0, textLength)
    val to = end.coerceIn(from, textLength)
    if (from >= to) return this
    val cuts = sortedSetOf(0, textLength, from, to)
    forEach { cuts.add(it.start.coerceIn(0, textLength)); cuts.add(it.end.coerceIn(0, textLength)) }
    val points = cuts.toList()
    val segments = points.zipWithNext().filter { (a, b) -> a < b }.map { (a, b) ->
        val covering = filter { it.start <= a && it.end >= b }
        val oldBold = covering.any { it.bold }
        val oldHighlight = covering.any { it.highlight }
        val oldColor = covering.firstNotNullOfOrNull { it.color }
        val oldStrike = covering.any { it.strikethrough }
        val selected = a >= from && b <= to
        Segment(a, b, oldBold, oldHighlight, oldColor, oldStrike, selected)
    }
    val selectionBold = segments.filter { it.selected }.all { it.bold }
    val selectionHighlight = segments.filter { it.selected }.all { it.highlight }
    val selectionStrike = segments.filter { it.selected }.all { it.strikethrough }
    val targetBold = if (boldToggle) !selectionBold else selectionBold
    val targetHighlight = if (boldToggle) selectionHighlight else !selectionHighlight
    val targetStrike = if (strikeToggle) !selectionStrike else selectionStrike
    val rebuilt = segments.mapNotNull { segment ->
        val bold = if (segment.selected && boldToggle) targetBold else segment.bold
        val highlight = if (segment.selected && !boldToggle && !strikeToggle) targetHighlight else segment.highlight
        val strike = if (segment.selected && strikeToggle) targetStrike else segment.strikethrough
        if (!bold && !highlight && segment.color == null && !strike) null
        else TextSpan(segment.start, segment.end, bold, highlight, segment.color, strike)
    }
    val merged = mutableListOf<TextSpan>()
    rebuilt.forEach { span ->
        val previous = merged.lastOrNull()
        if (previous != null && previous.end == span.start && previous.bold == span.bold &&
            previous.highlight == span.highlight && previous.color == span.color &&
            previous.strikethrough == span.strikethrough) {
            merged[merged.lastIndex] = previous.copy(end = span.end)
        } else merged.add(span)
    }
    return merged
}

private data class Segment(
    val start: Int,
    val end: Int,
    val bold: Boolean,
    val highlight: Boolean,
    val color: String?,
    val strikethrough: Boolean,
    val selected: Boolean
)

/** Structured payload for formatted Text. Plain legacy Text keeps payload=NULL. */
object TextBlockCodec {
    private val safeStyle = TextBlockStyle.entries
    private val safeColor = Regex("#[0-9A-Fa-f]{6}")
    const val MAX_SPANS = 2000
    const val MAX_PAYLOAD_BYTES = 1 * 1024 * 1024

    private fun requireSafeSpan(span: TextSpan, textLength: Int) {
        if (span.start < 0 || span.end > textLength || span.start >= span.end) {
            throw ChecklistFormatException("文字格式范围无效")
        }
        if (span.color != null && !safeColor.matches(span.color)) {
            throw ChecklistFormatException("文字颜色无效")
        }
    }

    fun encode(block: DocumentBlock.Text): String {
        require(block.hasFormatting())
        if (block.spans.size > MAX_SPANS) throw ChecklistFormatException("文字格式片段过多")
        block.spans.forEach { requireSafeSpan(it, block.text.length) }
        val spans = JSONArray().apply {
            block.spans.forEach { span ->
                put(JSONObject().put("start", span.start).put("end", span.end)
                    .put("bold", span.bold).put("highlight", span.highlight)
                    .put("color", span.color ?: JSONObject.NULL)
                    .put("strikethrough", span.strikethrough))
            }
        }
        val raw = JSONObject()
            .put("kind", "text")
            .put("version", 3)
            .put("style", block.style.name)
            .put("spans", spans)
            .toString()
        if (raw.toByteArray(Charsets.UTF_8).size > MAX_PAYLOAD_BYTES) {
            throw ChecklistFormatException("文字格式超过大小限制")
        }
        return raw
    }

    fun isTextPayload(raw: String): Boolean = runCatching { JSONObject(raw).optString("kind") == "text" }.getOrDefault(false)

    fun decode(raw: String, blockId: String, text: String): DocumentBlock.Text {
        if (raw.length > MAX_PAYLOAD_BYTES || raw.toByteArray(Charsets.UTF_8).size > MAX_PAYLOAD_BYTES) {
            throw ChecklistFormatException("文字格式超过大小限制")
        }
        try {
            val root = StrictJson.parse(raw).requireObject("文字格式")
            if (root.values.keys != setOf("kind", "version", "style", "spans")) {
                throw ChecklistFormatException("文字格式字段不完整或包含未知字段")
            }
            if (root.values.getValue("kind").requireString("文字格式类型") != "text") {
                throw ChecklistFormatException("文字格式类型无效")
            }
            val version = root.values.getValue("version").requireNumber("文字格式版本").raw
            if (version != "1" && version != "2" && version != "3") {
                throw ChecklistFormatException("不支持的文字格式版本")
            }
            val styleName = root.values.getValue("style").requireString("文字样式")
            val style = safeStyle.firstOrNull { it.name == styleName }
                ?: throw ChecklistFormatException("未知文字样式")
            val spansJson = root.values.getValue("spans").requireArray("文字格式片段")
            if (spansJson.values.size > MAX_SPANS) throw ChecklistFormatException("文字格式片段过多")
            val spans = spansJson.values.map { value ->
                val item = value.requireObject("文字格式片段")
                val expected = when (version) {
                    "3" -> setOf("start", "end", "bold", "highlight", "color", "strikethrough")
                    "2" -> setOf("start", "end", "bold", "highlight", "color")
                    else -> setOf("start", "end", "bold", "highlight")
                }
                if (item.values.keys != expected) {
                    throw ChecklistFormatException("文字格式字段不完整或包含未知字段")
                }
                val start = item.values.getValue("start").requireNumber("格式起点").raw.toIntOrNull()
                    ?: throw ChecklistFormatException("格式起点无效")
                val end = item.values.getValue("end").requireNumber("格式终点").raw.toIntOrNull()
                    ?: throw ChecklistFormatException("格式终点无效")
                val colorValue = if (version == "2" || version == "3") item.values.getValue("color") else com.zpw.jianji.core.checklist.JsonValue.Null
                val span = TextSpan(start, end,
                    bold = item.values.getValue("bold").requireBoolean("加粗"),
                    highlight = item.values.getValue("highlight").requireBoolean("高亮"),
                    color = if (colorValue is com.zpw.jianji.core.checklist.JsonValue.Null) null
                    else colorValue.requireString("文字颜色"),
                    strikethrough = if (version == "3") item.values.getValue("strikethrough").requireBoolean("删除线") else false)
                requireSafeSpan(span, text.length)
                span
            }.sortedBy { it.start }
            return DocumentBlock.Text(text, blockId, spans, style)
        } catch (e: ChecklistFormatException) {
            throw e
        } catch (e: Exception) {
            throw ChecklistFormatException("文字格式数据无效")
        }
    }
}

/** Ordered list visually numbers each non-empty line without adding markers to the stored text. */
fun DocumentBlock.Text.displayTextForRead(startNumber: Int = 1): String {
    if (style != TextBlockStyle.ORDERED) return text
    var number = startNumber
    return text.split('\n').joinToString("\n") { line ->
        if (line.isBlank()) line else "${number++}. $line"
    }
}

/** Legacy multi-line ORDERED blocks are split for display without mutating the stored entry. */
fun List<DocumentBlock>.normalizedOrderedParagraphs(): List<DocumentBlock> = flatMap { block ->
    if (block is DocumentBlock.Text && block.style == TextBlockStyle.ORDERED && block.text.contains('\n')) {
        val parts = block.text.split('\n')
        var offset = 0
        parts.mapIndexed { index, part ->
            val chunk = part + if (index < parts.lastIndex) "\n" else ""
            val styled = if (part.isBlank()) TextBlockStyle.NORMAL else TextBlockStyle.ORDERED
            val result = DocumentBlock.Text(
                text = chunk,
                id = if (index == 0) block.id else java.util.UUID.randomUUID().toString(),
                spans = block.spans.sliceSpans(offset, offset + chunk.length),
                style = styled
            )
            offset += chunk.length
            result
        }
    } else listOf(block)
}

/** Shared editor/reader numbering. Blank paragraphs are skipped without breaking the sequence. */
fun orderedNumberAt(blocks: List<DocumentBlock>, index: Int): Int? {
    if (blocks.getOrNull(index) !is DocumentBlock.Text) return null
    val current = blocks[index] as DocumentBlock.Text
    if (current.style != TextBlockStyle.ORDERED || current.text.isBlank()) return null
    var number = 1
    for (i in index - 1 downTo 0) {
        val previous = blocks[i] as? DocumentBlock.Text ?: break
        if (previous.text.isBlank() && previous.style == TextBlockStyle.NORMAL) continue
        if (previous.style != TextBlockStyle.ORDERED) break
        if (previous.text.isBlank()) continue
        number++
    }
    return number
}
