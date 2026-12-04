package com.zpw.jianji.core.export

import android.graphics.BitmapFactory
import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import com.zpw.jianji.prototype.*
import com.zpw.jianji.prototype.TextBlockCodec
import com.zpw.jianji.core.checklist.ChecklistCodec
import com.zpw.jianji.core.checklist.ChecklistLimits
import com.zpw.jianji.core.security.EncryptedPayload
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.time.LocalDate
import java.util.UUID

class DecodedBackup(val records: List<PreviewEntry>, val attachments: Map<String, File>, val directory: File) : Closeable {
    override fun close() { directory.deleteRecursively() }
}

object BackupCodec {
    fun references(r: PreviewEntry): List<String> = if(r.locked) EncryptedPayload.parse(requireNotNull(r.encryptedPayload)).envelopes().map { it.fileName } else r.document().filterIsInstance<DocumentBlock.Picture>().map { it.fileName }
    private fun verifyEncrypted(records: List<PreviewEntry>, files: Map<String, File>) {
        records.filter { it.locked }.forEach { r -> EncryptedPayload.parse(requireNotNull(r.encryptedPayload)).envelopes().forEach { e -> require(files.getValue(e.fileName).length() == e.bytes && hash(files.getValue(e.fileName)) == e.sha256) } }
    }
    fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val buffer = ByteArray(65536); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
    fun write(records: List<PreviewEntry>, imageFile: (String) -> File, output: OutputStream, appVersion: String, checkCancelled: () -> Unit = {}) {
        require(records.size <= BackupLimits.MAX_RECORDS) { "记录数量超过当前备份格式限制" }
        records.forEach { BackupLimits.validateRecord(it) }
        require(records.sumOf { it.document().size.toLong() } <= BackupLimits.MAX_TOTAL_BLOCKS)
        require(records.sumOf { BackupLimits.recordTextLength(it) } <= BackupLimits.MAX_TOTAL_TEXT_CHARS)
        require(records.map { it.id }.distinct().size == records.size)
        val dates = records.mapNotNull { it.date }; require(dates.distinct().size == dates.size)
        val schemaVersion = if (records.any { record ->
                record.isPinned || record.trashedAt != null ||
                    (!record.locked && record.document().filterIsInstance<DocumentBlock.Text>().any { it.hasFormatting() }) ||
                    (record.locked && EncryptedPayload.parse(requireNotNull(record.encryptedPayload)).version >= 3)
            }) 4 else if (records.any { record ->
                (record.locked && EncryptedPayload.parse(requireNotNull(record.encryptedPayload)).version >= 2) ||
                    (!record.locked && record.document().any { it is DocumentBlock.Checklist })
            }) 3 else 2
        val names = records.flatMap(::references).toSet()
        var bytes = 0L
        val files = names.associateWith { name -> imageFile(name).also { file ->
            require(file.isFile && file.length() in 1..(BackupLimits.MAX_IMAGE_BYTES + 16))
            bytes += file.length(); require(bytes <= BackupLimits.MAX_TOTAL_IMAGE_BYTES)
        } }
        verifyEncrypted(records, files)
        var written = 0L
        val bounded = object : FilterOutputStream(output) {
            override fun write(b: Int) { written++; require(written <= BackupLimits.MAX_FILE_BYTES); out.write(b) }
            override fun write(b: ByteArray, off: Int, len: Int) { written += len; require(written <= BackupLimits.MAX_FILE_BYTES); out.write(b, off, len) }
        }
        val writer = JsonWriter(OutputStreamWriter(bounded, Charsets.UTF_8))
        writer.beginObject().name("schemaVersion").value(schemaVersion).name("appVersion").value(appVersion)
            .name("exportedAt").value(System.currentTimeMillis()).name("records").beginArray()
        records.forEach { r ->
            checkCancelled()
            writer.beginObject().name("id").value(r.id).name("date").value(r.date?.toString()).name("title").value(r.title)
                .name("createdAt").value(r.createdAt).name("updatedAt").value(r.updatedAt).name("revision").value(r.revision)
                .name("locked").value(r.locked).name("encryptedPayload").value(r.encryptedPayload)
            if (schemaVersion >= 4) writer.name("isPinned").value(r.isPinned).name("trashedAt").value(r.trashedAt)
            writer.name("blocks").beginArray()
            (if (r.locked) emptyList() else r.document()).forEach { b ->
                writer.beginObject().name("id").value(b.id)
                when (b) {
                    is DocumentBlock.Text -> {
                        writer.name("type").value("text").name("text").value(b.text)
                        if (b.hasFormatting()) {
                            writer.name("payload")
                            writeJsonValue(writer, JSONObject(TextBlockCodec.encode(b)))
                        }
                    }
                    is DocumentBlock.Picture -> writer.name("type").value("image").name("fileName").value(b.fileName)
                    is DocumentBlock.Checklist -> {
                        writer.name("type").value("checklist").name("payload")
                        writeChecklistPayload(writer, b)
                    }
                }
                writer.endObject()
            }
            writer.endArray().endObject()
        }
        writer.endArray().name("attachments").beginArray()
        files.forEach { (name, file) ->
            checkCancelled()
            val digest = hash(file)
            writer.beginObject().name("fileName").value(name).name("bytes").value(file.length()).name("sha256").value(digest).name("data").beginArray()
            file.inputStream().use { input ->
                val chunk = ByteArray(48 * 1024)
                while (true) { checkCancelled(); val n = input.read(chunk); if (n < 0) break; writer.value(Base64.encodeToString(chunk, 0, n, Base64.NO_WRAP)) }
            }
            check(hash(file) == digest) { "备份期间图片发生变化" }
            writer.endArray().endObject()
        }
        writer.endArray().endObject(); writer.flush()
    }

    private fun writeChecklistPayload(writer: JsonWriter, checklist: DocumentBlock.Checklist) {
        writeJsonValue(writer, JSONObject(ChecklistCodec.encode(checklist)))
    }

    private fun writeJsonValue(writer: JsonWriter, value: Any?) {
        when (value) {
            null, JSONObject.NULL -> writer.nullValue()
            is JSONObject -> {
                writer.beginObject()
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    writer.name(key)
                    writeJsonValue(writer, value.get(key))
                }
                writer.endObject()
            }
            is JSONArray -> {
                writer.beginArray()
                for (index in 0 until value.length()) writeJsonValue(writer, value.get(index))
                writer.endArray()
            }
            is String -> writer.value(value)
            is Boolean -> writer.value(value)
            is Int -> writer.value(value.toLong())
            is Long -> writer.value(value)
            is Double -> writer.value(value)
            is Float -> writer.value(value.toDouble())
            is Number -> writer.value(value.toDouble())
            else -> error("待办备份字段类型不支持")
        }
    }
    fun read(input: InputStream, stagingRoot: File, checkCancelled: () -> Unit = {}): DecodedBackup {
        check(stagingRoot.mkdirs() || stagingRoot.isDirectory)
        val directory = File(stagingRoot, UUID.randomUUID().toString()).apply { check(mkdir()) }
        try {
            var consumed = 0L
            val bounded = object : FilterInputStream(input) {
                override fun read(): Int { checkCancelled(); val n = super.read(); if (n >= 0) consumed++; require(consumed <= BackupLimits.MAX_FILE_BYTES); return n }
                override fun read(b: ByteArray, off: Int, len: Int): Int { checkCancelled(); val n = `in`.read(b, off, len); if (n > 0) consumed += n; require(consumed <= BackupLimits.MAX_FILE_BYTES); return n }
            }
            val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            val guardedReader = object : FilterReader(InputStreamReader(bounded, decoder)) {
                var quoted = false; var escaped = false; var length = 0
                fun checkChar(c: Char) {
                    if (quoted) {
                        length++; require(length <= 6 * BackupLimits.MAX_TEXT_CHARS + 2) { "JSON 字符串过长" }
                        if (escaped) escaped = false else if (c == '\\') escaped = true else if (c == '"') quoted = false
                    } else if (c == '"') { quoted = true; length = 0 }
                }
                override fun read(): Int = super.read().also { if (it >= 0) checkChar(it.toChar()) }
                override fun read(c: CharArray, off: Int, len: Int): Int = super.read(c, off, len).also { n -> if (n > 0) for (i in off until off + n) checkChar(c[i]) }
            }
            val reader = JsonReader(guardedReader).apply { isLenient = false }
            val records = mutableListOf<PreviewEntry>(); val files = linkedMapOf<String, File>()
            val seen = mutableSetOf<String>(); var total = 0L; var schema = 0; val presence = mutableListOf<Boolean>()
            reader.beginObject()
            while (reader.hasNext()) {
                checkCancelled(); val key = reader.nextName(); require(seen.add(key))
                when (key) {
                    "schemaVersion" -> { val v = reader.integer(); require(v in 1L..4L); schema = v.toInt() }
                    "appVersion" -> require(reader.string().length <= 100)
                    "exportedAt" -> require(reader.integer() >= 0)
                    "records" -> {
                        reader.beginArray()
                        var textChars = 0L; var blockCount = 0L
                        while (reader.hasNext()) {
                            require(records.size < BackupLimits.MAX_RECORDS)
                            val record = readRecord(reader, presence, schema); textChars += BackupLimits.recordTextLength(record); blockCount += record.document().size
                            require(blockCount <= BackupLimits.MAX_TOTAL_BLOCKS)
                            require(textChars <= BackupLimits.MAX_TOTAL_TEXT_CHARS); records.add(record); checkCancelled()
                        }
                        reader.endArray()
                    }
                    "attachments" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            require(files.size < BackupLimits.MAX_TOTAL_BLOCKS)
                            val fields = mutableSetOf<String>(); var name: String? = null; var length: Long? = null; var digest: String? = null
                            val temp = File(directory, UUID.randomUUID().toString() + ".part")
                            var actual = 0L
                            reader.beginObject()
                            while (reader.hasNext()) {
                                val field = reader.nextName(); require(fields.add(field))
                                when (field) {
                                    "fileName" -> name = reader.string().also { require(BackupLimits.safeImage(it) || (it.endsWith(".bin") && BackupLimits.safeImage(it.removeSuffix(".bin") + ".png"))) }
                                    "bytes" -> length = reader.integer().also { require(it in 1..(BackupLimits.MAX_IMAGE_BYTES + 16)) }
                                    "sha256" -> digest = reader.string().also { require(it.matches(Regex("[0-9a-f]{64}"))) }
                                    "data" -> temp.outputStream().use { out ->
                                        reader.beginArray()
                                        while (reader.hasNext()) {
                                            checkCancelled(); val encoded = reader.string()
                                            require(encoded.isNotEmpty() && encoded.length <= 65536 && encoded.matches(Regex("[A-Za-z0-9+/]*={0,2}")))
                                            val chunk = Base64.decode(encoded, Base64.NO_WRAP)
                                            require(Base64.encodeToString(chunk, Base64.NO_WRAP) == encoded)
                                            actual += chunk.size; total += chunk.size
                                            require(actual <= (BackupLimits.MAX_IMAGE_BYTES + 16) && total <= BackupLimits.MAX_TOTAL_IMAGE_BYTES)
                                            out.write(chunk)
                                        }
                                        reader.endArray()
                                    }
                                    else -> error("未知附件字段")
                                }
                            }
                            reader.endObject()
                            require(fields == setOf("fileName", "bytes", "sha256", "data"))
                            require(actual == length && hash(temp) == digest && !files.containsKey(name)) { "图片缺失、重复或校验失败" }
                            if (!name!!.endsWith(".bin")) {
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            temp.inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
                            require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 100_000_000)
                            require(bounds.outMimeType == if (name!!.endsWith(".png")) "image/png" else "image/jpeg")
                            var sample = 1
                            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 512) sample *= 2
                            val decoded = temp.inputStream().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                                ?: error("图片无法解码")
                            decoded.recycle()
                            }
                            val file = File(directory, name!!); check(temp.renameTo(file)); files[name!!] = file
                        }
                        reader.endArray()
                    }
                    else -> error("未知备份字段")
                }
            }
            reader.endObject(); require(reader.peek() == JsonToken.END_DOCUMENT)
            require(seen == setOf("schemaVersion", "appVersion", "exportedAt", "records", "attachments"))
            require(records.map { it.id }.distinct().size == records.size) { "重复记录 ID" }
            val dates = records.mapNotNull { it.date }; require(dates.distinct().size == dates.size) { "重复日记日期" }
            val referenced = records.flatMap(::references).toSet()
            require(referenced == files.keys) { "图片引用不完整" }
            require(presence.all { it == (schema >= 2) })
            if (schema == 1) require(records.none { it.locked } && files.keys.none { it.endsWith(".bin") })
            if (schema < 3) {
                require(records.none { record -> record.document().any { it is DocumentBlock.Checklist } }) { "格式 1/2 不支持 Checklist" }
                require(records.none { record -> record.locked && EncryptedPayload.parse(requireNotNull(record.encryptedPayload)).version >= 2 }) { "格式 1/2 不支持 v2 加密记录" }
            }
            if (schema < 4) {
                require(records.none { it.isPinned || it.trashedAt != null }) { "旧格式不支持置顶/回收站" }
                require(records.none { it.document().filterIsInstance<DocumentBlock.Text>().any { text -> text.hasFormatting() } }) { "旧格式不支持富文本" }
            }
            verifyEncrypted(records, files)
            return DecodedBackup(records, files, directory)
        } catch (e: Throwable) { directory.deleteRecursively(); throw e }
    }
    private fun JsonReader.string(): String {
        require(peek() == JsonToken.STRING) { "字段需要字符串" }
        return nextString()
    }
    private fun JsonReader.integer(): Long {
        require(peek() == JsonToken.NUMBER) { "字段需要整数" }
        val token = nextString()
        require(token.matches(Regex("-?(0|[1-9][0-9]*)")))
        return token.toLong()
    }

    /** Preserve duplicate object keys so ChecklistCodec's strict parser can reject them. */
    private fun JsonReader.readJsonValue(): String {
        val out = BoundedJsonPayload(ChecklistLimits.MAX_PAYLOAD_BYTES)
        appendJsonValue(out, 0)
        return out.toString()
    }

    private fun JsonReader.appendJsonValue(out: BoundedJsonPayload, depth: Int) {
        require(depth <= ChecklistLimits.MAX_JSON_DEPTH) { "待办 payload 嵌套过深" }
        when (peek()) {
            JsonToken.BEGIN_OBJECT -> {
                out.append("{"); beginObject(); var first = true
                while (hasNext()) {
                    if (!first) out.append(","); first = false
                    out.append(JSONObject.quote(nextName())).append(":")
                    appendJsonValue(out, depth + 1)
                }
                endObject(); out.append("}")
            }
            JsonToken.BEGIN_ARRAY -> {
                out.append("["); beginArray(); var first = true
                while (hasNext()) {
                    if (!first) out.append(","); first = false
                    appendJsonValue(out, depth + 1)
                }
                endArray(); out.append("]")
            }
            JsonToken.STRING -> out.append(JSONObject.quote(nextString()))
            JsonToken.NUMBER -> out.append(nextString())
            JsonToken.BOOLEAN -> out.append(if (nextBoolean()) "true" else "false")
            JsonToken.NULL -> { nextNull(); out.append("null") }
            else -> error("待办备份字段类型不支持")
        }
    }

    private class BoundedJsonPayload(private val maxBytes: Int) {
        private val text = StringBuilder()
        private var bytes = 0
        fun append(value: String): BoundedJsonPayload {
            val add = value.toByteArray(Charsets.UTF_8).size
            require(bytes + add <= maxBytes) { "待办 payload 超过大小限制" }
            text.append(value); bytes += add
            return this
        }
        override fun toString(): String = text.toString()
    }
    private fun readRecord(reader: JsonReader, presence: MutableList<Boolean>, schema: Int): PreviewEntry {
        val seen = mutableSetOf<String>(); var id = ""; var date: LocalDate? = null; var title = ""; var created = 0L; var updated = 0L; var revision = 0L
        var locked = false; var payload: String? = null; var isPinned = false; var trashedAt: Long? = null
        val blocks = mutableListOf<DocumentBlock>()
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName(); require(seen.add(key))
            when (key) {
                "id" -> id = reader.string().also { require(BackupLimits.safeId(it)) }
                "date" -> if (reader.peek() == JsonToken.NULL) reader.nextNull() else date = LocalDate.parse(reader.string())
                "title" -> title = reader.string().also { require(it.length <= BackupLimits.MAX_TITLE_CHARS) }
                "createdAt" -> created = reader.integer()
                "updatedAt" -> updated = reader.integer()
                "revision" -> revision = reader.integer()
                "locked" -> locked = reader.nextBoolean()
                "encryptedPayload" -> if(reader.peek() == JsonToken.NULL) reader.nextNull() else payload = reader.string()
                "isPinned" -> isPinned = reader.nextBoolean()
                "trashedAt" -> if (reader.peek() == JsonToken.NULL) reader.nextNull() else trashedAt = reader.integer()
                "blocks" -> {
                    reader.beginArray(); var chars = 0L
                    while (reader.hasNext()) {
                        require(blocks.size < BackupLimits.MAX_BLOCKS)
                        val fields = linkedMapOf<String, String>(); var payloadJson: String? = null
                        reader.beginObject()
                        while (reader.hasNext()) {
                            val field = reader.nextName()
                            require(field in setOf("id", "type", "text", "fileName", "payload") && !fields.containsKey(field) && !(field == "payload" && payloadJson != null))
                            if (field == "payload") {
                                payloadJson = reader.readJsonValue()
                            } else {
                                fields[field] = reader.string().also {
                                    require(it.length <= when (field) { "id" -> 128; "type" -> 16; "fileName" -> 40; else -> BackupLimits.MAX_TEXT_CHARS })
                                }
                            }
                        }
                        reader.endObject()
                        val blockId = fields["id"] ?: error("缺少内容 ID")
                        val block = when (fields["type"]) {
                            "text" -> {
                                require(fields.keys == setOf("id", "type", "text"))
                                val text = fields.getValue("text"); chars += text.length
                                require(chars <= BackupLimits.MAX_TEXT_CHARS)
                                if (payloadJson == null) DocumentBlock.Text(text, blockId)
                                else {
                                    require(schema >= 4) { "旧格式不支持富文本" }
                                    TextBlockCodec.decode(requireNotNull(payloadJson), blockId, text)
                                }
                            }
                            "image" -> {
                                require(payloadJson == null)
                                require(fields.keys == setOf("id", "type", "fileName"))
                                DocumentBlock.Picture(fields.getValue("fileName"), blockId)
                            }
                            "checklist" -> {
                                require(payloadJson != null) { "缺少待办载荷" }
                                require(fields.keys == setOf("id", "type"))
                                ChecklistCodec.decode(requireNotNull(payloadJson), blockId)
                            }
                            else -> error("未知内容类型")
                        }
                        blocks.add(block)
                    }
                    reader.endArray()
                }
                else -> error("未知记录字段")
            }
        }
        reader.endObject()
        presence.add("encryptedPayload" in seen)
        require(seen - setOf("encryptedPayload", "isPinned", "trashedAt") == setOf("id", "date", "title", "createdAt", "updatedAt", "revision", "locked", "blocks"))
        return PreviewEntry(id, date, title, blocks.plainText(), locked, created, blocks, updated, revision, encryptedPayload = payload, isPinned = isPinned, trashedAt = trashedAt).also(BackupLimits::validateRecord)
    }
}
