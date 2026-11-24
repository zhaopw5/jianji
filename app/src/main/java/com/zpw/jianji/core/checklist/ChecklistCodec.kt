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
            val json = JSONObject(raw)
            requireKeys(json, setOf("version", "sourceText", "groups"))
            if (json.get("version") !is Int || json.getInt("version") != 1) {
                throw ChecklistFormatException("不支持的待办格式版本")
            }
            val sourceText = if (json.isNull("sourceText")) null else json.getString("sourceText")
            val groupsJson = json.getJSONArray("groups")
            if (groupsJson.length() > ChecklistLimits.MAX_GROUPS) throw ChecklistFormatException("待办分组过多")
            var itemCount = 0
            val groups = (0 until groupsJson.length()).map { index ->
                val groupJson = groupsJson.getJSONObject(index)
                requireKeys(groupJson, setOf("id", "title", "items"))
                val itemsJson = groupJson.getJSONArray("items")
                itemCount += itemsJson.length()
                if (itemCount > ChecklistLimits.MAX_ITEMS) throw ChecklistFormatException("待办事项过多")
                val items = (0 until itemsJson.length()).map { itemIndex ->
                    val itemJson = itemsJson.getJSONObject(itemIndex)
                    requireKeys(itemJson, setOf("id", "text", "completed", "note"))
                    if (itemJson.get("completed") !is Boolean) throw ChecklistFormatException("待办完成状态无效")
                    ChecklistItem(
                        id = itemJson.getString("id"),
                        text = itemJson.getString("text"),
                        completed = itemJson.getBoolean("completed"),
                        note = if (itemJson.isNull("note")) null else itemJson.getString("note")
                    )
                }
                ChecklistGroup(
                    id = groupJson.getString("id"),
                    title = groupJson.getString("title"),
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

    private fun requireKeys(json: JSONObject, expected: Set<String>) {
        if (json.keys().asSequence().toSet() != expected) throw ChecklistFormatException("待办字段不完整或包含未知字段")
    }
}
