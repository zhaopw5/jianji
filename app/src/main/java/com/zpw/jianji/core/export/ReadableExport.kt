package com.zpw.jianji.core.export

import com.zpw.jianji.prototype.*
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ReadableExport {
    fun checklistText(checklist: DocumentBlock.Checklist): String {
        val sections = mutableListOf<String>()
        checklist.groups.forEach { group ->
            val items = group.items.filter { it.hasContent() }
            if (group.title.isBlank() && items.isEmpty()) return@forEach
            val section = buildString {
                if (group.title.isNotBlank()) append(group.title).append('\n')
                items.forEach { item ->
                    append(if (item.completed) "[x] " else "[ ] ").append(item.text)
                    item.note?.takeIf { it.isNotBlank() }?.let { append("\n    备注：").append(it) }
                    append('\n')
                }
            }.trimEnd('\n')
            if (section.isNotBlank()) sections.add(section)
        }
        checklist.sourceText?.takeIf { it.isNotBlank() }?.let {
            sections.add("原始语音记录：\n$it")
        }
        return sections.joinToString("\n\n")
    }

    fun text(entry: PreviewEntry): String {
        require(!entry.locked)
        return buildString {
            append(entry.title).append('\n')
            entry.date?.let { append(it).append('\n') }
            append("创建时间：").append(java.time.Instant.ofEpochMilli(entry.createdAt)).append('\n')
            append("修改时间：").append(java.time.Instant.ofEpochMilli(entry.updatedAt)).append("\n\n")
            entry.document().forEach { append(when(it) {
                is DocumentBlock.Text -> it.text
                is DocumentBlock.Picture -> "[图片：${it.fileName}]"
                is DocumentBlock.Checklist -> checklistText(it)
            }).append("\n\n") }
        }
    }

    /** Text copied by the reading screen; pictures are intentionally omitted like the old behavior. */
    fun copyText(entry: PreviewEntry): String {
        require(!entry.locked)
        val body = entry.document().mapNotNull { block ->
            when (block) {
                is DocumentBlock.Text -> block.text.takeIf { it.isNotBlank() }
                is DocumentBlock.Picture -> null
                is DocumentBlock.Checklist -> checklistText(block).takeIf { it.isNotBlank() }
            }
        }.joinToString("\n\n")
        return listOf(entry.title, body).filter { it.isNotBlank() }.joinToString("\n\n")
    }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

    private fun textHtml(block: DocumentBlock.Text): String {
        val open = when (block.style) {
            TextBlockStyle.HEADING -> "<h2>"
            TextBlockStyle.QUOTE -> "<blockquote>"
            TextBlockStyle.ORDERED -> "<div class=\"ordered\">"
            TextBlockStyle.NORMAL -> "<p>"
        }
        val close = when (block.style) {
            TextBlockStyle.HEADING -> "</h2>"
            TextBlockStyle.QUOTE -> "</blockquote>"
            TextBlockStyle.ORDERED -> "</div>"
            TextBlockStyle.NORMAL -> "</p>"
        }
        val body = if (block.style == TextBlockStyle.ORDERED) {
            escape(block.displayTextForRead()).replace("\n", "<br>")
        } else {
            buildString {
                var cursor = 0
                block.spans.sortedBy { it.start }.forEach { span ->
                    if (span.start > cursor) append(escape(block.text.substring(cursor, span.start)))
                    val start = span.start.coerceAtLeast(cursor)
                    val end = span.end.coerceAtMost(block.text.length)
                    if (start < end) {
                        var part = escape(block.text.substring(start, end))
                        if (span.highlight) part = "<mark>$part</mark>"
                        if (span.bold) part = "<strong>$part</strong>"
                        append(part)
                    }
                    cursor = maxOf(cursor, span.end)
                }
                if (cursor < block.text.length) append(escape(block.text.substring(cursor)))
            }
        }
        return open + body + close
    }

    private fun checklistHtml(checklist: DocumentBlock.Checklist): String = buildString {
        val groups = checklist.groups.mapNotNull { group ->
            val items = group.items.filter { it.hasContent() }
            if (group.title.isBlank() && items.isEmpty()) null else group to items
        }
        val source = checklist.sourceText?.takeIf { it.isNotBlank() }
        if (groups.isEmpty() && source == null) return ""
        append("<section class=\"checklist\">")
        groups.forEach { (group, items) ->
            if (group.title.isNotBlank()) append("<h2>").append(escape(group.title)).append("</h2>")
            if (items.isNotEmpty()) {
                append("<ul>")
                items.forEach { item ->
                    append("<li><label><input type=\"checkbox\" disabled")
                    if (item.completed) append(" checked")
                    append("> <span>").append(escape(item.text)).append("</span></label>")
                    item.note?.takeIf { it.isNotBlank() }?.let {
                        append("<small class=\"note\">备注：").append(escape(it)).append("</small>")
                    }
                    append("</li>")
                }
                append("</ul>")
            }
        }
        source?.let {
            append("<div class=\"source\"><strong>原始语音记录：</strong><pre>")
                .append(escape(it)).append("</pre></div>")
        }
        append("</section>")
    }

    fun zip(records: List<PreviewEntry>, imageFile: (String) -> File, output: OutputStream, checkCancelled: () -> Unit = {}) {
        val zip = ZipOutputStream(object : java.io.FilterOutputStream(output) {
            override fun close() { flush() }
            override fun write(bytes: ByteArray, off: Int, len: Int) { out.write(bytes, off, len) }
        })
        try {
        fun put(name: String, value: String) { checkCancelled(); zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray(Charsets.UTF_8)); zip.closeEntry() }
        val names = linkedSetOf<String>()
        require(records.map { it.id }.distinct().size == records.size)
        records.filterNot { it.locked }.forEach { entry ->
            BackupLimits.validateStructure(entry)
            put("records/${entry.id}.txt", text(entry))
            val html = buildString {
                append("<!doctype html><html lang=\"zh-CN\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>body{max-width:760px;margin:32px auto;padding:16px;background:#f7f6f2;color:#252923;font:16px/1.8 sans-serif}pre{white-space:pre-wrap;overflow-wrap:anywhere;font:inherit}img{max-width:100%;height:auto}small{color:#73786f}.checklist{margin:18px 0;padding:14px 18px;border:1px solid #d8d5ca;border-radius:8px;background:#fff}.checklist h2{font-size:18px;margin:14px 0 8px}.checklist ul{list-style:none;padding:0}.checklist li{margin:8px 0}.checklist span{white-space:pre-wrap}.checklist .note{display:block;margin-left:26px;color:#73786f}.checklist .source{margin-top:14px;color:#73786f}</style><body><h1>").append(escape(entry.title)).append("</h1>")
                append("<small>").append(escape(entry.date?.toString() ?: "随手记")).append(" · ").append(java.time.Instant.ofEpochMilli(entry.updatedAt)).append("</small>")
                entry.document().forEach { when(it) {
                    is DocumentBlock.Text -> append(textHtml(it))
                    is DocumentBlock.Picture -> { names.add(it.fileName); append("<img alt=\"图片\" src=\"../images/").append(escape(it.fileName)).append("\">") }
                    is DocumentBlock.Checklist -> append(checklistHtml(it))
                } }
                append("</body></html>")
            }
            put("records/${entry.id}.html", html)
        }
        put("skipped-locked.txt", records.filter { it.locked }.joinToString("\n") { "${it.id}\t${it.date ?: ""}" })
        names.forEach { name ->
            checkCancelled(); zip.putNextEntry(ZipEntry("images/$name"))
            imageFile(name).inputStream().use { input -> val buffer = ByteArray(49152); while(true) { checkCancelled(); val n = input.read(buffer); if(n < 0) break; zip.write(buffer, 0, n) } }
            zip.closeEntry()
        }
        zip.finish(); zip.flush()
        } finally { zip.close() }
    }
}
