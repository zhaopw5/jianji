package com.zpw.jianji

import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class BackupShareProviderTest {
    @Test fun scopedFileProviderReadsSharedTextAndRejectsUnsharedCache() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "shared-records").apply { mkdirs() }
        val shared = File(folder, "device-test-${UUID.randomUUID()}.txt")
        val outside = File(context.cacheDir, "unshared-test-${UUID.randomUUID()}.txt")
        try {
            shared.writeText("中文 😀", Charsets.UTF_8); outside.writeText("不共享")
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", shared)
            assertEquals("content", uri.scheme)
            context.contentResolver.openInputStream(uri)!!.use { assertEquals("中文 😀", it.reader(Charsets.UTF_8).readText()) }
            try { FileProvider.getUriForFile(context, context.packageName + ".files", outside); fail("unshared path was exposed") }
            catch (_: IllegalArgumentException) { }
        } finally { shared.delete(); outside.delete() }
    }
}
