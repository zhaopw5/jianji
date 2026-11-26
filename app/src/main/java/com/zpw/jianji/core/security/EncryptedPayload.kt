package com.zpw.jianji.core.security

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class EncryptedImage(val token: String, val envelope: CipherEnvelope)
data class EncryptedPayload(val contextId: String, val document: CipherEnvelope, val images: List<EncryptedImage>, val version: Int = 1) {
    fun envelopes(): List<CipherEnvelope> = listOf(document) + images.map { it.envelope }
    fun validate() {
        require(version in 1..2 && UUID.fromString(contextId).toString() == contextId)
        require(images.size <= 12 && images.map { it.token }.distinct().size == images.size)
        images.forEach { require(it.token.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg)"))) }
        envelopes().forEach { it.validate() }
        require(envelopes().map { it.fileName }.distinct().size == envelopes().size)
        require(document.bytes <= 16L * 1024 * 1024 + 16)
        require(images.all { it.envelope.bytes <= 20L * 1024 * 1024 + 16 })
        require(images.sumOf { it.envelope.bytes - 16 } <= 64L * 1024 * 1024)
    }
    fun toJson(): String {
        validate()
        return JSONObject().put("version", version).put("contextId", contextId).put("document", document.toJson())
            .put("images", JSONArray().apply { images.forEach { put(JSONObject().put("token", it.token).put("envelope", it.envelope.toJson())) } }).toString()
    }
    fun remapFiles(mapping: Map<String, String>): EncryptedPayload = copy(
        document = document.copy(fileName = mapping[document.fileName] ?: document.fileName),
        images = images.map { it.copy(envelope = it.envelope.copy(fileName = mapping[it.envelope.fileName] ?: it.envelope.fileName)) }
    ).also { it.validate() }
    companion object {
        fun parse(raw: String): EncryptedPayload {
            require(raw.length <= 65536)
            val json = JSONObject(raw)
            require(json.keys().asSequence().toSet() == setOf("version", "contextId", "document", "images"))
            require(json.get("version") is Int && json.getInt("version") in 1..2)
            val images = json.getJSONArray("images")
            require(images.length() <= 12)
            val version = json.getInt("version")
            return EncryptedPayload(json.getString("contextId"), CipherEnvelope.fromJson(json.getJSONObject("document")),
                (0 until images.length()).map { i ->
                    val image = images.getJSONObject(i)
                    require(image.keys().asSequence().toSet() == setOf("token", "envelope"))
                    EncryptedImage(image.getString("token"), CipherEnvelope.fromJson(image.getJSONObject("envelope")))
                }, version = version).also { it.validate() }
        }
    }
}
