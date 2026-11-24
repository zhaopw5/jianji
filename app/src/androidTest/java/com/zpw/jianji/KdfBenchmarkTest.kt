package com.zpw.jianji

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zpw.jianji.core.security.RecordCrypto
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device-only KDF/memory baseline. It prints measured PBKDF2 (600000 rounds) + AES-GCM time so a real
 * phone result can be recorded; the host JVM number is not a valid substitute.
 */
@RunWith(AndroidJUnit4::class)
class KdfBenchmarkTest {
    @Test fun pbkdf2AndSealFitDeviceBudget() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.noBackupFilesDir, "record-images").apply { mkdirs() }
        val crypto = RecordCrypto(directory)
        val password = "benchmark-password-123".toCharArray()
        val payload = ByteArray(2 * 1024 * 1024).also { java.util.Random(42).nextBytes(it) }
        try {
            val runtime = Runtime.getRuntime()
            System.gc()
            val memoryBefore = runtime.totalMemory() - runtime.freeMemory()
            val encryptStart = System.nanoTime()
            val envelope = crypto.encryptBytes(payload, password, "benchmark-record:image:token")
            val encryptMs = (System.nanoTime() - encryptStart) / 1_000_000
            val decryptStart = System.nanoTime()
            val decrypted = crypto.decryptBytes(envelope, password, "benchmark-record:image:token", 4 * 1024 * 1024)
            val decryptMs = (System.nanoTime() - decryptStart) / 1_000_000
            System.gc()
            val memoryAfter = runtime.totalMemory() - runtime.freeMemory()
            assertTrue(decrypted.contentEquals(payload))
            decrypted.fill(0)
            File(directory, envelope.fileName).delete()
            println("KDF_BENCH encryptionMs=$encryptMs decryptionMs=$decryptMs memoryDeltaBytes=${memoryAfter - memoryBefore} " +
                "device=${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL} api=${android.os.Build.VERSION.SDK_INT}")
            // Generous ceiling: fail only if a device is drastically outside the usable budget.
            assertTrue("KDF 加解密超过 20 秒，当前参数在目标设备上不可接受", encryptMs + decryptMs < 20_000)
        } finally { password.fill('\u0000') }
    }
}
