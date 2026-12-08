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
    const val MAX_JSON_DEPTH = 64
}

class ChecklistFormatException(message: String) : IllegalArgumentException(message)

/**
 * Encodes/decodes the JSON stored in BlockEntity.payload.
 * The block ID is stored by BlockEntity itself and is therefore passed in/out separately.
 */
object ChecklistCodec {
    private val safeId = Regex("[A-Za-z0-9._-]{1,128}")
    private val safeColor = Regex("#[0-9A-Fa-f]{6}")

    fun encode(checklist: DocumentBlock.Checklist): String {
        validate(checklist)
        val json = JSONObject()
            .put("version", 2)
            .put("sourceText", checklist.sourceText ?: JSONObject.NULL)
            .put("groups", JSONArray().apply {
                checklist.groups.forEach { group ->
                    put(JSONObject()
                        .put("id", group.id)
                        .put("title", group.title)
                        .put("color", group.color ?: JSONObject.NULL)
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
            return decodeParsed(StrictJson.parse(raw).requireObject("待办数据"), blockId)
        } catch (e: ChecklistFormatException) {
            throw e
        } catch (e: Exception) {
            throw ChecklistFormatException("待办数据格式无效")
        }
    }

    /** Decode an already strictly parsed payload object; used by the encrypted document reader. */
    internal fun decode(value: JsonValue.Obj, blockId: String): DocumentBlock.Checklist {
        val canonical = value.toJson()
        if (canonical.length > ChecklistLimits.MAX_PAYLOAD_BYTES ||
            canonical.toByteArray(Charsets.UTF_8).size > ChecklistLimits.MAX_PAYLOAD_BYTES) {
            throw ChecklistFormatException("待办内容超过大小限制")
        }
        try {
            return decodeParsed(value, blockId)
        } catch (e: ChecklistFormatException) {
            throw e
        } catch (e: Exception) {
            throw ChecklistFormatException("待办数据格式无效")
        }
    }

    private fun decodeParsed(root: JsonValue.Obj, blockId: String): DocumentBlock.Checklist {
        requireKeys(root.values.keys, setOf("version", "sourceText", "groups"))
        val version = root.values.getValue("version").requireNumber("待办格式版本")
        if (version.raw != "1" && version.raw != "2") throw ChecklistFormatException("不支持的待办格式版本")

        val sourceValue = root.values.getValue("sourceText")
        val sourceText = if (sourceValue is JsonValue.Null) null else sourceValue.requireString("待办原始文字")
        val groupsJson = root.values.getValue("groups").requireArray("待办分组")
        if (groupsJson.values.size > ChecklistLimits.MAX_GROUPS) throw ChecklistFormatException("待办分组过多")

        var itemCount = 0
        val groups = groupsJson.values.map { groupValue ->
            val groupJson = groupValue.requireObject("待办分组")
            val groupKeys = if (version.raw == "2") setOf("id", "title", "items", "color") else setOf("id", "title", "items")
            requireKeys(groupJson.values.keys, groupKeys)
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
            val colorValue = if (version.raw == "2") groupJson.values.getValue("color") else JsonValue.Null
            ChecklistGroup(
                id = groupJson.values.getValue("id").requireString("分组 ID"),
                title = groupJson.values.getValue("title").requireString("分组标题"),
                items = items,
                color = if (colorValue is JsonValue.Null) null else colorValue.requireString("分组颜色")
            )
        }
        return DocumentBlock.Checklist(groups = groups, sourceText = sourceText, id = blockId)
            .also(::validate)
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
            group.color?.let { color ->
                if (!safeColor.matches(color)) throw ChecklistFormatException("待办分组颜色无效")
            }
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
}
