package com.zpw.jianji.core.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SavedConnection(val connection: AiConnection, val apiKey: String) {
    override fun toString() = "SavedConnection(redacted)"
}

class ConnectionStore(context: Context, private val keyProvider: () -> SecretKey = { deviceKey() }) {
    private val file = File(context.noBackupFilesDir, "ai-connection.enc")
    fun load(): SavedConnection? {
        if (!file.exists()) return null
        try {
            val bytes = Base64.decode(file.readBytes(), Base64.NO_WRAP)
            require(bytes.size >= 28)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(128, bytes.copyOfRange(0, 12)))
            val json = JSONObject(String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8))
            require(json.getInt("version") == 1)
            return SavedConnection(AiConnection(json.getString("baseUrl"), json.getString("model"), AiProtocol.valueOf(json.getString("protocol"))), json.getString("apiKey"))
        } catch (_: Exception) { throw IllegalStateException("已保存的连接无法读取，请重新填写；记录不受影响。") }
    }
    fun save(value: SavedConnection) {
        try {
            val json = JSONObject().put("version", 1).put("baseUrl", value.connection.baseUrl)
                .put("model", value.connection.model).put("protocol", value.connection.protocol.name).put("apiKey", value.apiKey)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
            val encrypted = Base64.encode(cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
            val pending = File(file.parentFile, file.name + ".new")
            try {
                java.io.FileOutputStream(pending).use { it.write(encrypted); it.fd.sync() }
                // Fail visibly if replacement fails; the previous encrypted file stays intact.
                Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally { pending.delete() }
        } catch (_: Exception) { throw IllegalStateException("连接未保存：安全存储不可用，请重试。") }
    }
    fun clear() {
        file.delete()
        val pending = File(file.parentFile, file.name + ".new")
        pending.delete()
        check(!file.exists() && !pending.exists()) { "连接未能清除，请重试。" }
    }
    companion object {
        @Synchronized private fun deviceKey(): SecretKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val alias = "jianji-ai-connection-v1"
            (store.getKey(alias, null) as? SecretKey)?.let { return it }
            return KeyGenerator.getInstance("AES", "AndroidKeyStore").apply {
                init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256).build())
            }.generateKey()
        }
    }
}
