package com.zpw.jianji

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.images.LocalImages
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LocalImagesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun source(bytes: ByteArray): Uri = Uri.parse("content://test/${UUID.randomUUID()}").also {
        shadowOf(context.contentResolver).registerInputStream(it, ByteArrayInputStream(bytes))
    }
    @Test fun cancellationStopsCopyAndCleansTemporaryFile() {
        val images = LocalImages(context)
        val before = context.noBackupFilesDir.walkTopDown().filter { it.isFile }.map { it.path }.toSet()
        var checks = 0
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            images.importImage(source(ByteArray(100000))) {
                if (++checks == 4) throw java.util.concurrent.CancellationException()
            }
        }
        assertEquals(4, checks)
        assertEquals(before, context.noBackupFilesDir.walkTopDown().filter { it.isFile }.map { it.path }.toSet())
    }
    @Test fun importsIndependentBoundedImageAndDeletes() {
        val bitmap = Bitmap.createBitmap(3000, 100, Bitmap.Config.ARGB_8888)
        val bytes = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        bitmap.recycle()
        val images = LocalImages(context)
        val name = images.importImage(source(bytes))
        assertFalse(name.contains('/'))
        assertTrue(images.file(name).exists())
        val decoded = images.decode(name, 500)!!
        assertTrue(maxOf(decoded.width, decoded.height) <= 500)
        decoded.recycle()
        images.delete(name)
        assertNull(images.decode(name))
    }
    @Test fun rejectsInvalidDataAndOversizedStream() {
        val images = LocalImages(context)
        assertThrows(IOException::class.java) { images.importImage(source(byteArrayOf(1, 2, 3))) }
        assertThrows(IOException::class.java) { images.importImage(source(ByteArray(20 * 1024 * 1024 + 1))) }
    }
    @Test fun rejectsPathsAndUnsupportedSource() {
        val images = LocalImages(context)
        assertThrows(IllegalArgumentException::class.java) { images.file("../outside.jpg") }
        assertThrows(IllegalArgumentException::class.java) { images.delete("/outside.jpg") }
        assertThrows(IOException::class.java) { images.importImage(Uri.parse("file:///outside.jpg")) }
    }
}
