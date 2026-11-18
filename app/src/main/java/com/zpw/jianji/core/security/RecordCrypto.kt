package com.zpw.jianji.core.security

import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private const val LIMIT = 512L * 1024 * 1024

data class CipherEnvelope(val version: Int = 1, val iterations: Int = 600000, val salt: String,
    val nonce: String, val fileName: String, val sha256: String, val bytes: Long) {
    fun validate() {
        require(version == 1 && iterations in 600000..2000000)
        require(salt.length == 44 && nonce.length == 16)
        require(Base64.getDecoder().decode(salt).size == 32 && Base64.getDecoder().decode(nonce).size == 12)
        require(fileName.matches(Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.bin")))
        require(sha256.matches(Regex("[0-9a-f]{64}")) && bytes in 16..LIMIT)
    }
    fun toJson(): JSONObject { validate(); return JSONObject().put("version", version).put("algorithm", "AES-256-GCM")
        .put("kdf", "PBKDF2WithHmacSHA256").put("iterations", iterations).put("salt", salt).put("nonce", nonce)
        .put("fileName", fileName).put("sha256", sha256).put("bytes", bytes) }
    companion object {
        fun fromJson(json: JSONObject): CipherEnvelope {
            require(json.keys().asSequence().toSet() == setOf("version", "algorithm", "kdf", "iterations", "salt", "nonce", "fileName", "sha256", "bytes"))
            require(json.getString("algorithm") == "AES-256-GCM" && json.getString("kdf") == "PBKDF2WithHmacSHA256")
            fun number(name: String): Long { val n = json.get(name); require(n is Int || n is Long); return (n as Number).toLong() }
            val v = number("version"); val i = number("iterations")
            require(v == 1L && i in 600000L..2000000L)
            return CipherEnvelope(v.toInt(), i.toInt(), json.getString("salt"), json.getString("nonce"),
                json.getString("fileName"), json.getString("sha256"), number("bytes")).also { it.validate() }
        }
    }
}

class RecordCrypto(private val directory: File) {
    fun file(envelope: CipherEnvelope): File { envelope.validate(); return File(directory, envelope.fileName).also {
        require(it.canonicalFile.parentFile == directory.canonicalFile)
    } }
    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray, iterations: Int, aad: String): Cipher {
        require(password.isNotEmpty() && aad.isNotEmpty())
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val key = try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded } finally { spec.clearPassword() }
        return try { Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            updateAAD(("jianji-record-v1:" + aad).toByteArray(Charsets.UTF_8))
        } } finally { key.fill(0) }
    }
    private fun transform(input: File, output: File, cipher: Cipher, max: Long) {
        var total = 0L
        input.inputStream().use { source -> FileOutputStream(output).use { target ->
            val buffer = ByteArray(65536)
            try {
                while (true) { val n = source.read(buffer); if (n < 0) break; total += n; require(total <= max)
                    cipher.update(buffer, 0, n)?.let { target.write(it); it.fill(0) }
                }
                cipher.doFinal().let { target.write(it); it.fill(0) }; target.fd.sync()
            } finally { buffer.fill(0) }
        } }
    }
    private fun hash(input: File): String { val digest = MessageDigest.getInstance("SHA-256"); input.inputStream().use { stream ->
        val b = ByteArray(65536); while(true) { val n = stream.read(b); if(n < 0) break; digest.update(b, 0, n) }
    }; return digest.digest().joinToString("") { "%02x".format(it) } }
    fun encrypt(input: File, password: CharArray, aad: String): CipherEnvelope {
        require(input.length() <= LIMIT - 16); check(directory.isDirectory || directory.mkdirs())
        val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }; val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val destination = File(directory, "${UUID.randomUUID()}.bin"); val temp = File.createTempFile("encrypt-", ".tmp", directory)
        try {
            transform(input, temp, cipher(Cipher.ENCRYPT_MODE, password, salt, nonce, 600000, aad), LIMIT - 16)
            val result = CipherEnvelope(salt = Base64.getEncoder().encodeToString(salt), nonce = Base64.getEncoder().encodeToString(nonce),
                fileName = destination.name, sha256 = hash(temp), bytes = temp.length())
            check(temp.renameTo(destination)); return result
        } finally { temp.delete() }
    }
    fun encryptBytes(input: ByteArray, password: CharArray, aad: String): CipherEnvelope {
        require(input.size.toLong() <= LIMIT - 16); check(directory.isDirectory || directory.mkdirs())
        val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val destination = File(directory, "${UUID.randomUUID()}.bin")
        val temp = File.createTempFile("encrypt-", ".tmp", directory)
        try {
            val encrypted = cipher(Cipher.ENCRYPT_MODE, password, salt, nonce, 600000, aad).doFinal(input)
            FileOutputStream(temp).use { it.write(encrypted); it.fd.sync() }
            val result = CipherEnvelope(salt = Base64.getEncoder().encodeToString(salt), nonce = Base64.getEncoder().encodeToString(nonce),
                fileName = destination.name, sha256 = hash(temp), bytes = temp.length())
            check(temp.renameTo(destination)); return result
        } finally { temp.delete() }
    }
    fun decryptBytes(envelope: CipherEnvelope, password: CharArray, aad: String, maxPlainBytes: Int = 20 * 1024 * 1024): ByteArray {
        require(maxPlainBytes in 0..(LIMIT - 16).toInt())
        val source = file(envelope)
        require(envelope.bytes <= maxPlainBytes.toLong() + 16 && source.length() == envelope.bytes)
        // A bounded ciphertext snapshot prevents replacement between checksum and authentication.
        val encrypted = source.inputStream().use { stream ->
            val data = ByteArray(envelope.bytes.toInt())
            var offset = 0
            while (offset < data.size) { val n = stream.read(data, offset, data.size - offset); require(n > 0); offset += n }
            require(stream.read() == -1); data
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(encrypted).joinToString("") { "%02x".format(it) }
        require(digest == envelope.sha256)
        return cipher(Cipher.DECRYPT_MODE, password, Base64.getDecoder().decode(envelope.salt),
            Base64.getDecoder().decode(envelope.nonce), envelope.iterations, aad).doFinal(encrypted)
    }
}
