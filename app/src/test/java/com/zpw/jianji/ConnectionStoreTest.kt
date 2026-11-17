package com.zpw.jianji

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.zpw.jianji.core.ai.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.KeyGenerator
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectionStoreTest {
    @Test fun keyAndConfigurationAreEncryptedAndTamperingFailsClosed() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val store = ConnectionStore(context) { key }
        store.clear()
        val value = SavedConnection(AiConnection("https://example.com/v1", "my-model", AiProtocol.RESPONSES), "secret-example-key")
        store.save(value)
        val file = File(context.noBackupFilesDir, "ai-connection.enc")
        val first = file.readText()
        assertFalse(first.contains("secret-example-key")); assertFalse(first.contains("example.com"))
        assertEquals(value.apiKey, store.load()!!.apiKey)
        assertEquals(value.connection, store.load()!!.connection)
        store.save(value)
        val pending = File(context.noBackupFilesDir, "ai-connection.enc.new")
        if (pending.exists()) throw AssertionError("Atomic rename failed on host: pending file exists=" + pending.exists() + ", changed=" + (pending.readText() != first))
        assertNotEquals(first, file.readText())
        file.writeText("invalid encrypted content")
        assertThrows(IllegalStateException::class.java) { store.load() }
        store.clear(); assertNull(store.load())
    }
}
