package com.zpw.jianji

import com.zpw.jianji.core.security.*
import java.io.File
import java.nio.file.Files
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RecordCryptoTest {
    @Test fun roundTripRandomnessAndFailures() {
        val root = Files.createTempDirectory("crypto-test").toFile()
        try {
            val input = File(root, "input").apply { writeText("秘密正文".repeat(20000)) }
            val crypto = RecordCrypto(File(root, "encrypted")); val password = "correct password".toCharArray()
            val first = crypto.encrypt(input, password, "record-1")
            val second = crypto.encrypt(input, password, "record-1")
            assertNotEquals(first.nonce, second.nonce); assertNotEquals(first.salt, second.salt)
            assertEquals(first, CipherEnvelope.fromJson(first.toJson()))
            assertArrayEquals(input.readBytes(), crypto.decryptBytes(first, password, "record-1"))
            val memory = crypto.encryptBytes(input.readBytes(), password, "record-1")
            assertArrayEquals(input.readBytes(), crypto.decryptBytes(memory, password, "record-1"))
            for ((p, aad) in listOf("wrong".toCharArray() to "record-1", password to "record-2")) {
                assertThrows(Exception::class.java) { crypto.decryptBytes(first, p, aad) }
                assertFalse(root.listFiles()!!.any { it.name.startsWith("decrypt-") })
            }
            val bytes = crypto.file(first).readBytes(); bytes[0] = (bytes[0].toInt() xor 1).toByte(); crypto.file(first).writeBytes(bytes)
            assertThrows(Exception::class.java) { crypto.decryptBytes(first, password, "record-1") }
            val forgedHash = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            assertThrows(javax.crypto.AEADBadTagException::class.java) { crypto.decryptBytes(first.copy(sha256 = forgedHash), password, "record-1") }
            assertThrows(Exception::class.java) { CipherEnvelope.fromJson(first.toJson().put("iterations", 1)) }
            assertThrows(Exception::class.java) { crypto.file(first.copy(fileName = "../outside.bin")) }
            assertThrows(Exception::class.java) { CipherEnvelope.fromJson(second.toJson().put("extra", true)) }
            assertThrows(Exception::class.java) { crypto.decryptBytes(second, password, "record-1", 1) }
            assertEquals("correct password", String(password))
        } finally { root.deleteRecursively() }
    }
}
