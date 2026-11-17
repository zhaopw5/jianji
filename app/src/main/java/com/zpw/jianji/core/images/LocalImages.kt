package com.zpw.jianji.core.images

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.IOException
import java.util.UUID

/** Private, process-lifetime previews. Call import/decode on a worker thread. */
class LocalImages(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val directory: File
    init {
        synchronized(lock) {
            val root = File(context.noBackupFilesDir, "preview-images")
            if (!root.mkdirs() && !root.isDirectory) throw IOException("无法创建图片目录")
            val canonicalRoot = root.canonicalFile
            root.listFiles()?.forEach { old ->
                if (old.name != session && uuid.matches(old.name) && old.canonicalFile.parentFile == canonicalRoot && old.absoluteFile == old.canonicalFile) old.deleteRecursively()
            }
            directory = File(root, session)
            if (!directory.mkdirs() && !directory.isDirectory) throw IOException("无法创建图片目录")
            if (directory.canonicalFile.parentFile != canonicalRoot) throw IOException("图片目录无效")
        }
    }
    fun file(name: String): File {
        require(filename.matches(name)) { "无效的图片名称" }
        return File(directory, name).also {
            require(it.canonicalFile.parentFile == directory.canonicalFile) { "无效的图片路径" }
        }
    }
    fun delete(name: String) { file(name).delete() }

    fun importImage(uri: Uri, checkCancelled: () -> Unit = {}): String {
        checkCancelled()
        if (uri.scheme != "content" && uri.scheme != "android.resource") throw IOException("不支持的图片来源")
        val temporary = File.createTempFile("import-", ".tmp", directory)
        var output: File? = null
        var bitmap: Bitmap? = null
        try {
            (resolver.openInputStream(uri) ?: throw IOException("无法读取图片")).use { input ->
                temporary.outputStream().use { destination ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        checkCancelled()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 20L * 1024 * 1024) throw IOException("图片不能超过 20MiB")
                        destination.write(buffer, 0, count)
                    }
                }
            }
            checkCancelled()
            bitmap = load(temporary, 2048) ?: throw IOException("无法识别图片")
            checkCancelled()
            val orientation = try { ExifInterface(temporary.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } catch (_: IOException) { 1 }
            val matrix = Matrix().apply {
                when (orientation) {
                    2 -> setScale(-1f, 1f)
                    3 -> setRotate(180f)
                    4 -> setScale(1f, -1f)
                    5 -> { setRotate(90f); postScale(-1f, 1f) }
                    6 -> setRotate(90f)
                    7 -> { setRotate(-90f); postScale(-1f, 1f) }
                    8 -> setRotate(-90f)
                }
            }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) { bitmap.recycle(); bitmap = rotated }
            val alpha = bitmap.hasAlpha()
            val name = UUID.randomUUID().toString() + if (alpha) ".png" else ".jpg"
            output = file(name)
            output.outputStream().use {
                checkCancelled()
                if (!bitmap.compress(if (alpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it)) throw IOException("无法保存图片")
            }
            checkCancelled()
            return name
        } catch (error: OutOfMemoryError) {
            output?.delete()
            throw IOException("图片过大，内存不足，请选择较小图片", error)
        } catch (error: Exception) {
            output?.delete()
            throw error
        } finally { bitmap?.recycle(); temporary.delete() }
    }
    fun decode(name: String, maxSide: Int = 1200): Bitmap? {
        require(maxSide > 0)
        return try { load(file(name), maxSide.coerceAtMost(2048)) }
        catch (error: OutOfMemoryError) { throw IOException("图片内存不足", error) }
    }
    private fun load(source: File, limit: Int): Bitmap? {
        if (!source.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        source.inputStream().use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (bounds.outWidth.toLong() * bounds.outHeight > 100_000_000L) throw IOException("图片像素过多")
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > limit) sample *= 2
        val decoded = source.inputStream().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val side = maxOf(decoded.width, decoded.height)
        if (side <= limit) return decoded
        return try { Bitmap.createScaledBitmap(decoded, (decoded.width.toLong() * limit / side).toInt().coerceAtLeast(1), (decoded.height.toLong() * limit / side).toInt().coerceAtLeast(1), true) }
        finally { decoded.recycle() }
    }
    companion object {
        private val lock = Any()
        private val session = UUID.randomUUID().toString()
        private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private val filename = Regex("${uuid.pattern}\\.(jpg|png)")
    }
}
