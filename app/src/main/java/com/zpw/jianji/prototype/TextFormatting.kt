package com.zpw.jianji.prototype

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.json.JSONArray
import org.json.JSONObject

/** Structured formatting for one Text block. No HTML is stored in the document. */
enum class TextBlockStyle { NORMAL, QUOTE, HEADING, ORDERED }

data class TextSpan(
    val start: Int,
    val end: Int,
    val bold: Boolean = false,
    val highlight: Boolean = false
) {
    init { require(start in 0..end) }
}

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
                textDecoration = if (span.highlight) TextDecoration.Underline else null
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
                        textDecoration = if (span.highlight) TextDecoration.Underline else null,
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

/** Structured payload for formatted Text. Plain legacy Text keeps payload=NULL. */
object TextBlockCodec {
    private val safeStyle = TextBlockStyle.entries
    const val MAX_SPANS = 2000

    fun encode(block: DocumentBlock.Text): String {
        require(block.hasFormatting())
        val spans = JSONArray().apply {
            block.spans.forEach { span ->
                put(JSONObject().put("start", span.start).put("end", span.end)
                    .put("bold", span.bold).put("highlight", span.highlight))
            }
        }
        return JSONObject()
            .put("kind", "text")
            .put("version", 1)
            .put("style", block.style.name)
            .put("spans", spans)
            .toString()
    }

    fun isTextPayload(raw: String): Boolean = runCatching { JSONObject(raw).optString("kind") == "text" }.getOrDefault(false)

    fun decode(raw: String, blockId: String, text: String): DocumentBlock.Text {
        val json = JSONObject(raw)
        require(json.keys().asSequence().toSet() == setOf("kind", "version", "style", "spans"))
        require(json.optString("kind") == "text" && json.getInt("version") == 1)
        val style = safeStyle.firstOrNull { it.name == json.getString("style") } ?: error("未知文字样式")
        val spansJson = json.getJSONArray("spans")
        require(spansJson.length() <= MAX_SPANS)
        val spans = (0 until spansJson.length()).map { index ->
            val item = spansJson.getJSONObject(index)
            require(item.keys().asSequence().toSet() == setOf("start", "end", "bold", "highlight"))
            val span = TextSpan(item.getInt("start"), item.getInt("end"), item.getBoolean("bold"), item.getBoolean("highlight"))
            require(span.end <= text.length) { "格式范围超出文字" }
            span
        }.sortedBy { it.start }
        return DocumentBlock.Text(text, blockId, spans, style)
    }
}

/** Ordered list visually numbers each non-empty line without adding markers to the stored text. */
fun DocumentBlock.Text.displayTextForRead(): String {
    if (style != TextBlockStyle.ORDERED) return text
    var number = 1
    return text.split('\n').joinToString("\n") { line ->
        if (line.isBlank()) line else "${number++}. $line"
    }
}
