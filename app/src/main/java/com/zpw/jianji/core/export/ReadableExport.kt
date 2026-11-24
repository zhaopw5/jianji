package com.zpw.jianji.core.export

import com.zpw.jianji.prototype.*
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ReadableExport {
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
                // Task 07 replaces this with a real checklist rendering.
                is DocumentBlock.Checklist -> throw UnsupportedOperationException("待办导出将在任务 07 实现")
            }).append("\n\n") }
        }
    }
    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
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
                append("<!doctype html><html lang=\"zh-CN\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><style>body{max-width:760px;margin:32px auto;padding:16px;background:#f7f6f2;color:#252923;font:16px/1.8 sans-serif}pre{white-space:pre-wrap;overflow-wrap:anywhere;font:inherit}img{max-width:100%;height:auto}small{color:#73786f}</style><body><h1>").append(escape(entry.title)).append("</h1>")
                append("<small>").append(escape(entry.date?.toString() ?: "随手记")).append(" · ").append(java.time.Instant.ofEpochMilli(entry.updatedAt)).append("</small>")
                entry.document().forEach { when(it) {
                    is DocumentBlock.Text -> append("<pre>").append(escape(it.text)).append("</pre>")
                    is DocumentBlock.Picture -> { names.add(it.fileName); append("<img alt=\"图片\" src=\"../images/").append(it.fileName).append("\">") }
                    is DocumentBlock.Checklist -> throw UnsupportedOperationException("待办导出将在任务 07 实现")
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
