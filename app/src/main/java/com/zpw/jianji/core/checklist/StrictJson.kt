package com.zpw.jianji.core.checklist

/**
 * Strict JSON reader shared by checklist payloads and the decrypted v2 document.
 *
 * org.json's JSONObject silently keeps the last duplicate key and getString() coerces numbers,
 * so it cannot enforce the storage contract. This parser rejects duplicates and exposes real
 * JSON types. Payload/document sizes are bounded by callers before parsing.
 */
internal object StrictJson {
    fun parse(raw: String): JsonValue = StrictJsonParser(raw).parse()
}

internal sealed interface JsonValue {
    data class Obj(val values: LinkedHashMap<String, JsonValue>) : JsonValue
    data class Arr(val values: List<JsonValue>) : JsonValue
    data class Str(val value: String) : JsonValue
    data class Num(val raw: String) : JsonValue
    data class Bool(val value: Boolean) : JsonValue
    data object Null : JsonValue
}

internal fun JsonValue.requireObject(what: String): JsonValue.Obj =
    this as? JsonValue.Obj ?: throw ChecklistFormatException("$what 必须是对象")

internal fun JsonValue.requireArray(what: String): JsonValue.Arr =
    this as? JsonValue.Arr ?: throw ChecklistFormatException("$what 必须是数组")

internal fun JsonValue.requireString(what: String): String =
    (this as? JsonValue.Str)?.value ?: throw ChecklistFormatException("$what 必须是字符串")

internal fun JsonValue.requireBoolean(what: String): Boolean =
    (this as? JsonValue.Bool)?.value ?: throw ChecklistFormatException("$what 必须是布尔值")

internal fun JsonValue.requireNumber(what: String): JsonValue.Num =
    this as? JsonValue.Num ?: throw ChecklistFormatException("$what 必须是数字")

/** Canonical JSON used only for size checks after the tree has already been strictly parsed. */
internal fun JsonValue.toJson(): String = buildString { appendJson(this@toJson) }

private fun StringBuilder.appendJson(value: JsonValue) {
    when (value) {
        is JsonValue.Obj -> {
            append('{')
            value.values.entries.forEachIndexed { index, (key, child) ->
                if (index > 0) append(',')
                appendQuoted(key)
                append(':')
                appendJson(child)
            }
            append('}')
        }
        is JsonValue.Arr -> {
            append('[')
            value.values.forEachIndexed { index, child ->
                if (index > 0) append(',')
                appendJson(child)
            }
            append(']')
        }
        is JsonValue.Str -> appendQuoted(value.value)
        is JsonValue.Num -> append(value.raw)
        is JsonValue.Bool -> append(if (value.value) "true" else "false")
        JsonValue.Null -> append("null")
    }
}

private fun StringBuilder.appendQuoted(value: String) {
    append('"')
    value.forEach { c ->
        when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\b' -> append("\\b")
            '\u000C' -> append("\\f")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u").append(c.code.toString(16).padStart(4, '0')) else append(c)
        }
    }
    append('"')
}

private const val MAX_JSON_DEPTH = 64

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
            if (values.containsKey(key)) fail("字段重复：$key")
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
