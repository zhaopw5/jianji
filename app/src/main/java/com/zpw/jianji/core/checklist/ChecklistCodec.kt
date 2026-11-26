package com.zpw.jianji.core.checklist

import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import org.json.JSONArray
import org.json.JSONObject

/** Guard rails for the checklist payload. Values are intentionally conservative; see DATA-DESIGN.md. */
object ChecklistLimits {
    const val MAX_GROUPS = 50
    const val MAX_ITEMS = 200
    const val MAX_GROUP_TITLE_CHARS = 200
    const val MAX_ITEM_TEXT_CHARS = 500
    const val MAX_ITEM_NOTE_CHARS = 500
    const val MAX_SOURCE_CHARS = 10_000
    const val MAX_PAYLOAD_BYTES = 1 * 1024 * 1024
}

class ChecklistFormatException(message: String) : IllegalArgumentException(message)

private const val MAX_JSON_DEPTH = 64

/**
 * Encodes/decodes the JSON stored in BlockEntity.payload.
 * The block ID is stored by BlockEntity itself and is therefore passed in/out separately.
 */
object ChecklistCodec {
    private val safeId = Regex("[A-Za-z0-9._-]{1,128}")

    fun encode(checklist: DocumentBlock.Checklist): String {
        validate(checklist)
        val json = JSONObject()
            .put("version", 1)
            .put("sourceText", checklist.sourceText ?: JSONObject.NULL)
            .put("groups", JSONArray().apply {
                checklist.groups.forEach { group ->
                    put(JSONObject()
                        .put("id", group.id)
                        .put("title", group.title)
                        .put("items", JSONArray().apply {
                            group.items.forEach { item ->
                                put(JSONObject()
                                    .put("id", item.id)
                                    .put("text", item.text)
                                    .put("completed", item.completed)
                                    .put("note", item.note ?: JSONObject.NULL))
                            }
                        }))
                }
            })
        val raw = json.toString()
        if (raw.toByteArray(Charsets.UTF_8).size > ChecklistLimits.MAX_PAYLOAD_BYTES) {
            throw ChecklistFormatException("待办内容超过大小限制")
        }
        return raw
    }

    fun decode(raw: String, blockId: String): DocumentBlock.Checklist {
        if (raw.length > ChecklistLimits.MAX_PAYLOAD_BYTES ||
            raw.toByteArray(Charsets.UTF_8).size > ChecklistLimits.MAX_PAYLOAD_BYTES) {
            throw ChecklistFormatException("待办内容超过大小限制")
        }
        try {
            val root = StrictJsonParser(raw).parse().requireObject("待办数据")
            requireKeys(root.values.keys, setOf("version", "sourceText", "groups"))
            val version = root.values.getValue("version").requireNumber("待办格式版本")
            if (version.raw != "1") throw ChecklistFormatException("不支持的待办格式版本")

            val sourceValue = root.values.getValue("sourceText")
            val sourceText = if (sourceValue is JsonValue.Null) null else sourceValue.requireString("待办原始文字")
            val groupsJson = root.values.getValue("groups").requireArray("待办分组")
            if (groupsJson.values.size > ChecklistLimits.MAX_GROUPS) throw ChecklistFormatException("待办分组过多")

            var itemCount = 0
            val groups = groupsJson.values.map { groupValue ->
                val groupJson = groupValue.requireObject("待办分组")
                requireKeys(groupJson.values.keys, setOf("id", "title", "items"))
                val itemsJson = groupJson.values.getValue("items").requireArray("待办事项")
                itemCount += itemsJson.values.size
                if (itemCount > ChecklistLimits.MAX_ITEMS) throw ChecklistFormatException("待办事项过多")
                val items = itemsJson.values.map { itemValue ->
                    val itemJson = itemValue.requireObject("待办事项")
                    requireKeys(itemJson.values.keys, setOf("id", "text", "completed", "note"))
                    val noteValue = itemJson.values.getValue("note")
                    ChecklistItem(
                        id = itemJson.values.getValue("id").requireString("事项 ID"),
                        text = itemJson.values.getValue("text").requireString("事项文字"),
                        completed = itemJson.values.getValue("completed").requireBoolean("待办完成状态"),
                        note = if (noteValue is JsonValue.Null) null else noteValue.requireString("事项备注")
                    )
                }
                ChecklistGroup(
                    id = groupJson.values.getValue("id").requireString("分组 ID"),
                    title = groupJson.values.getValue("title").requireString("分组标题"),
                    items = items
                )
            }
            return DocumentBlock.Checklist(groups = groups, sourceText = sourceText, id = blockId)
                .also(::validate)
        } catch (e: ChecklistFormatException) {
            throw e
        } catch (e: Exception) {
            throw ChecklistFormatException("待办数据格式无效")
        }
    }

    fun validate(checklist: DocumentBlock.Checklist) {
        requireSafeId(checklist.id, "清单")
        if (checklist.groups.size > ChecklistLimits.MAX_GROUPS) throw ChecklistFormatException("待办分组过多")
        val itemCount = checklist.groups.sumOf { it.items.size }
        if (itemCount > ChecklistLimits.MAX_ITEMS) throw ChecklistFormatException("待办事项过多")
        if ((checklist.sourceText?.length ?: 0) > ChecklistLimits.MAX_SOURCE_CHARS) throw ChecklistFormatException("待办原始文字过长")
        val ids = mutableSetOf<String>()
        if (!ids.add(checklist.id)) throw ChecklistFormatException("待办 ID 重复")
        checklist.groups.forEach { group ->
            requireSafeId(group.id, "分组")
            if (!ids.add(group.id)) throw ChecklistFormatException("待办 ID 重复")
            if (group.title.length > ChecklistLimits.MAX_GROUP_TITLE_CHARS) throw ChecklistFormatException("待办分组标题过长")
            group.items.forEach { item ->
                requireSafeId(item.id, "事项")
                if (!ids.add(item.id)) throw ChecklistFormatException("待办 ID 重复")
                if (item.text.length > ChecklistLimits.MAX_ITEM_TEXT_CHARS) throw ChecklistFormatException("待办事项文字过长")
                if ((item.note?.length ?: 0) > ChecklistLimits.MAX_ITEM_NOTE_CHARS) throw ChecklistFormatException("待办事项备注过长")
            }
        }
    }

    private fun requireSafeId(value: String, what: String) {
        if (!safeId.matches(value)) throw ChecklistFormatException("$what ID 无效")
    }

    private fun requireKeys(keys: Set<String>, expected: Set<String>) {
        if (keys != expected) throw ChecklistFormatException("待办字段不完整或包含未知字段")
    }

    private fun JsonValue.requireObject(what: String): JsonValue.Obj =
        this as? JsonValue.Obj ?: throw ChecklistFormatException("$what 必须是对象")

    private fun JsonValue.requireArray(what: String): JsonValue.Arr =
        this as? JsonValue.Arr ?: throw ChecklistFormatException("$what 必须是数组")

    private fun JsonValue.requireString(what: String): String =
        (this as? JsonValue.Str)?.value ?: throw ChecklistFormatException("$what 必须是字符串")

    private fun JsonValue.requireBoolean(what: String): Boolean =
        (this as? JsonValue.Bool)?.value ?: throw ChecklistFormatException("$what 必须是布尔值")

    private fun JsonValue.requireNumber(what: String): JsonValue.Num =
        this as? JsonValue.Num ?: throw ChecklistFormatException("$what 必须是数字")
}

/**
 * Small strict JSON reader used only for checklist payloads.
 *
 * org.json's JSONObject silently keeps the last duplicate key and getString() coerces numbers,
 * so it cannot enforce the storage contract. This parser rejects duplicates and exposes real
 * JSON types; values are bounded by the payload-size check before parsing.
 */
private class StrictJsonParser(private val source: String) {
    private var index = 0

    fun parse(): JsonValue {
        skipWhitespace()
        val value = parseValue(0)
        skipWhitespace()
        if (index != source.length) fail("JSON 末尾存在多余字符")
        return value
    }

    private fun parseValue(depth: Int): JsonValue {
        if (depth > MAX_JSON_DEPTH) fail("JSON 嵌套过深")
        skipWhitespace()
        if (index >= source.length) fail("JSON 提前结束")
        return when (val c = source[index]) {
            '{' -> parseObject(depth + 1)
            '[' -> parseArray(depth + 1)
            '"' -> JsonValue.Str(parseString())
            't' -> { expectLiteral("true"); JsonValue.Bool(true) }
            'f' -> { expectLiteral("false"); JsonValue.Bool(false) }
            'n' -> { expectLiteral("null"); JsonValue.Null }
            '-', in '0'..'9' -> JsonValue.Num(parseNumber())
            else -> fail("JSON 值无效")
        }
    }

    private fun parseObject(depth: Int): JsonValue.Obj {
        expect('{')
        skipWhitespace()
        val values = LinkedHashMap<String, JsonValue>()
        if (peek('}')) { index++; return JsonValue.Obj(values) }
        while (true) {
            skipWhitespace()
            if (!peek('"')) fail("JSON 对象键必须是字符串")
            val key = parseString()
            if (values.containsKey(key)) fail("待办字段重复：$key")
            skipWhitespace()
            expect(':')
            skipWhitespace()
            values[key] = parseValue(depth)
            skipWhitespace()
            when {
                peek(',') -> {
                    index++
                    skipWhitespace()
                    if (peek('}')) fail("JSON 对象不能有尾随逗号")
                }
                peek('}') -> { index++; return JsonValue.Obj(values) }
                else -> fail("JSON 对象缺少逗号或右括号")
            }
        }
    }

    private fun parseArray(depth: Int): JsonValue.Arr {
        expect('[')
        skipWhitespace()
        val values = mutableListOf<JsonValue>()
        if (peek(']')) { index++; return JsonValue.Arr(values) }
        while (true) {
            values.add(parseValue(depth))
            skipWhitespace()
            when {
                peek(',') -> {
                    index++
                    skipWhitespace()
                    if (peek(']')) fail("JSON 数组不能有尾随逗号")
                }
                peek(']') -> { index++; return JsonValue.Arr(values) }
                else -> fail("JSON 数组缺少逗号或右括号")
            }
        }
    }

    private fun parseString(): String {
        expect('"')
        val result = StringBuilder()
        while (true) {
            if (index >= source.length) fail("JSON 字符串未结束")
            when (val c = source[index++]) {
                '"' -> return result.toString()
                '\\' -> {
                    if (index >= source.length) fail("JSON 字符串转义未结束")
                    when (val escaped = source[index++]) {
                        '"', '\\', '/' -> result.append(escaped)
                        'b' -> result.append('\b')
                        'f' -> result.append('\u000C')
                        'n' -> result.append('\n')
                        'r' -> result.append('\r')
                        't' -> result.append('\t')
                        'u' -> {
                            if (index + 4 > source.length) fail("JSON Unicode 转义不完整")
                            var code = 0
                            repeat(4) { code = code * 16 + hexDigit(source[index++]) }
                            result.append(code.toChar())
                        }
                        else -> fail("JSON 字符串转义无效")
                    }
                }
                else -> {
                    if (c < ' ') fail("JSON 字符串包含控制字符")
                    result.append(c)
                }
            }
        }
    }

    private fun parseNumber(): String {
        val start = index
        if (peek('-')) index++
        if (index >= source.length) fail("JSON 数字不完整")
        when {
            peek('0') -> {
                index++
                if (index < source.length && isAsciiDigit(source[index])) fail("JSON 数字不能有前导零")
            }
            source[index] in '1'..'9' -> while (index < source.length && isAsciiDigit(source[index])) index++
            else -> fail("JSON 数字无效")
        }
        if (peek('.')) {
            index++
            if (index >= source.length || !isAsciiDigit(source[index])) fail("JSON 小数不完整")
            while (index < source.length && isAsciiDigit(source[index])) index++
        }
        if (peek('e') || peek('E')) {
            index++
            if (peek('+') || peek('-')) index++
            if (index >= source.length || !isAsciiDigit(source[index])) fail("JSON 指数不完整")
            while (index < source.length && isAsciiDigit(source[index])) index++
        }
        return source.substring(start, index)
    }

    private fun expectLiteral(literal: String) {
        if (index + literal.length > source.length) fail("JSON 字面量不完整")
        for (offset in literal.indices) {
            if (source[index + offset] != literal[offset]) fail("JSON 字面量无效")
        }
        index += literal.length
    }

    private fun hexDigit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> fail("JSON Unicode 转义无效")
    }

    private fun skipWhitespace() {
        while (index < source.length) {
            when (source[index]) {
                ' ', '\t', '\n', '\r' -> index++
                else -> return
            }
        }
    }

    private fun peek(expected: Char): Boolean = index < source.length && source[index] == expected

    private fun expect(expected: Char) {
        if (!peek(expected)) fail("JSON 缺少 '$expected'")
        index++
    }

    private fun isAsciiDigit(c: Char): Boolean = c in '0'..'9'

    private fun fail(message: String): Nothing = throw ChecklistFormatException(message)
}

private sealed interface JsonValue {
    data class Obj(val values: LinkedHashMap<String, JsonValue>) : JsonValue
    data class Arr(val values: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val raw: String) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}
