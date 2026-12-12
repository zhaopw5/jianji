package com.zpw.jianji.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zpw.jianji.ui.Ink
import com.zpw.jianji.ui.Line
import com.zpw.jianji.ui.Mist
import com.zpw.jianji.ui.Muted

private val linkColor = Color(0xFF2F6F9F)
private val codeBackground = Color(0x14000000)

@Composable
fun AiMarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val lines = markdown.replace("\r\n", "\n").split('\n')
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> index++
                trimmed.startsWith("```") -> {
                    val code = mutableListOf<String>()
                    index++
                    while (index < lines.size && !lines[index].trim().startsWith("```")) {
                        code.add(lines[index]); index++
                    }
                    if (index < lines.size) index++
                    Box(
                        Modifier.fillMaxWidth().background(Mist, RoundedCornerShape(8.dp))
                            .horizontalScroll(rememberScrollState()).padding(10.dp)
                    ) {
                        Text(
                            code.joinToString("\n"),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 19.sp),
                            color = Ink
                        )
                    }
                }
                trimmed.startsWith("### ") -> { Heading(trimmed.removePrefix("### "), 15); index++ }
                trimmed.startsWith("## ") -> { Heading(trimmed.removePrefix("## "), 17); index++ }
                trimmed.startsWith("# ") -> { Heading(trimmed.removePrefix("# "), 20); index++ }
                trimmed.startsWith("> ") -> {
                    Row(Modifier.fillMaxWidth()) {
                        Box(Modifier.width(3.dp).heightIn(min = 20.dp).background(Line, RoundedCornerShape(2.dp)))
                        Spacer(Modifier.width(8.dp))
                        Text(inline(trimmed.removePrefix("> ")), style = MaterialTheme.typography.bodyMedium, color = Muted)
                    }
                    index++
                }
                isBullet(trimmed) || isOrdered(trimmed) -> {
                    val marker = if (isBullet(trimmed)) "•" else orderedMarker(trimmed)
                    val text = if (isBullet(trimmed)) trimmed.drop(1).trimStart()
                    else trimmed.substringAfter('.', "").trimStart()
                    Row(Modifier.fillMaxWidth()) {
                        Text(marker, style = MaterialTheme.typography.bodyLarge, color = Muted, modifier = Modifier.width(22.dp))
                        Text(inline(text), style = MaterialTheme.typography.bodyLarge, color = Ink)
                    }
                    index++
                }
                else -> {
                    val paragraph = mutableListOf(trimmed)
                    index++
                    while (index < lines.size) {
                        val next = lines[index].trim()
                        if (next.isEmpty() || next.startsWith("#") || next.startsWith("```") ||
                            next.startsWith("> ") || isBullet(next) || isOrdered(next)) break
                        paragraph.add(next); index++
                    }
                    Text(inline(paragraph.joinToString(" ")), style = MaterialTheme.typography.bodyLarge, color = Ink)
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String, size: Int) {
    Text(
        inline(text),
        style = MaterialTheme.typography.titleMedium.copy(fontSize = size.sp, fontWeight = FontWeight.SemiBold),
        color = Ink
    )
}

private fun isBullet(line: String) = line.startsWith("- ") || line.startsWith("* ") || line.startsWith("+ ")
private fun isOrdered(line: String) = Regex("""^\d+\.\s+""").containsMatchIn(line)
private fun orderedMarker(line: String) = line.takeWhile { it.isDigit() } + "."

private fun inline(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else { append(text[i]); i++ }
            }
            text.startsWith("~~", i) -> {
                val end = text.indexOf("~~", i + 2)
                if (end > i) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(text.substring(i + 2, end)) }
                    i = end + 2
                } else { append(text[i]); i++ }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else { append(text[i]); i++ }
            }
            text[i] == '*' -> {
                val end = text.indexOf('*', i + 1)
                if (end > i) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(text.substring(i + 1, end)) }
                    i = end + 1
                } else { append(text[i]); i++ }
            }
            text.startsWith("[", i) -> {
                val close = text.indexOf(']', i + 1)
                val open = if (close > i) text.indexOf('(', close + 1) else -1
                val end = if (open > close) text.indexOf(')', open + 1) else -1
                if (close > i && open == close + 1 && end > open) {
                    withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                        append(text.substring(i + 1, close))
                    }
                    i = end + 1
                } else { append(text[i]); i++ }
            }
            else -> { append(text[i]); i++ }
        }
    }
}

private inline fun androidx.compose.ui.text.AnnotatedString.Builder.withStyle(style: SpanStyle, block: () -> Unit) {
    pushStyle(style); block(); pop()
}
