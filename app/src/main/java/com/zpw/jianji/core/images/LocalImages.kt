package com.zpw.jianji.core.images

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.io.FileOutputStream

/** Normalized image kept only in memory, used for encryption so no plaintext copy touches the disk. */
class NormalizedImage(val bytes: ByteArray, val extension: String)

/** Durable private attachments. Call import/decode/recovery on a worker thread. */
class LocalImages(context: Context) {
    private val resolver = context.applicationContext.contentResolver
    private val directory = File(context.noBackupFilesDir, "record-images")
    private val legacyRoot = File(context.noBackupFilesDir, "preview-images")
    init {
        synchronized(lock) {
            if (!directory.mkdirs() && !directory.isDirectory) throw IOException("无法创建图片目录")
            if (directory.canonicalFile.parentFile != context.noBackupFilesDir.canonicalFile) throw IOException("图片目录无效")
        }
    }
    /** Only unreferenced files in our permanent directory, older than 7 days. Legacy images are never deleted. */
    fun recover(referenced: Set<String>, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            directory.listFiles()?.filter { it.isFile && it.canonicalFile.parentFile == directory.canonicalFile }?.forEach {
                if (it.name !in referenced && it.name !in protectedDrafts && now - it.lastModified() > 7L * 86400000 &&
                    (filename.matches(it.name) || it.name.startsWith("import-") || it.name.endsWith(".pending"))) it.delete()
            }
        }
    }
    fun legacyNames(): List<String> = legacyRoot.listFiles().orEmpty().filter {
        uuid.matches(it.name) && it.isDirectory && it.canonicalFile.parentFile == legacyRoot.canonicalFile
    }.flatMap { folder -> folder.listFiles().orEmpty().filter { filename.matches(it.name) && it.isFile && it.canonicalFile.parentFile == folder.canonicalFile }.map { it.name } }.distinct()
    fun copyLegacy(name: String): String {
        require(filename.matches(name))
        val source = legacyRoot.listFiles().orEmpty().filter { uuid.matches(it.name) && it.isDirectory && it.canonicalFile.parentFile == legacyRoot.canonicalFile }
            .map { File(it, name) }.firstOrNull { it.isFile && it.canonicalFile.parentFile == it.parentFile?.canonicalFile }
            ?: throw IOException("旧图片不存在")
        if (source.length() > 20L * 1024 * 1024) throw IOException("旧图片过大")
        val target = file(name)
        if (!target.exists()) {
            val pending = File(directory, "$name.pending")
            try {
                source.inputStream().use { input -> FileOutputStream(pending).use { out -> input.copyTo(out); out.fd.sync() } }
                load(pending, 512)?.recycle() ?: throw IOException("旧图片无效")
                Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            } finally { pending.delete() }
        }
        return name
    }
    fun file(name: String): File {
        require(filename.matches(name)) { "无效的图片名称" }
        return File(directory, name).also {
            require(it.canonicalFile.parentFile == directory.canonicalFile) { "无效的图片路径" }
        }
    }
    fun delete(name: String) { file(name).delete() }
    fun installVerified(source: File): String {
        val name = UUID.randomUUID().toString() + if (source.name.endsWith(".png")) ".png" else if (source.name.endsWith(".bin")) ".bin" else ".jpg"
        val target = file(name); val pending = File(directory, "$name.pending")
        try {
            source.inputStream().use { input -> FileOutputStream(pending).use { out -> input.copyTo(out); out.fd.sync() } }
            Files.move(pending.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE)
            return name
        } finally { pending.delete() }
    }

    fun importImage(uri: Uri, checkCancelled: () -> Unit = {}): String {
        checkCancelled()
        if (uri.scheme != "content" && uri.scheme != "android.resource") throw IOException("不支持的图片来源")
        val temporary = File.createTempFile("import-", ".tmp", directory)
        var output: File? = null
        var bitmap: Bitmap? = null
        var pending: File? = null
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
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, orientationMatrix(orientation), true)
            if (rotated !== bitmap) { bitmap.recycle(); bitmap = rotated }
            val alpha = bitmap.hasAlpha()
            val name = UUID.randomUUID().toString() + if (alpha) ".png" else ".jpg"
            output = file(name)
            pending = File(directory, "$name.pending")
            FileOutputStream(pending).use {
                checkCancelled()
                if (!bitmap.compress(if (alpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, it)) throw IOException("无法保存图片")
                it.fd.sync()
            }
            Files.move(pending.toPath(), output.toPath(), StandardCopyOption.ATOMIC_MOVE)
            checkCancelled()
            return name
        } catch (error: OutOfMemoryError) {
            output?.delete()
            throw IOException("图片过大，内存不足，请选择较小图片", error)
        } catch (error: Exception) {
            output?.delete()
            throw error
        } finally { bitmap?.recycle(); temporary.delete(); pending?.delete() }
    }
    /**
     * Reads, bounds-checks, rotates and re-compresses an image strictly in memory.
     * Encrypted editing uses this so a selected picture never exists as a plaintext file.
     */
    fun normalizeImage(uri: Uri, checkCancelled: () -> Unit = {}): NormalizedImage {
        checkCancelled()
        if (uri.scheme != "content" && uri.scheme != "android.resource") throw IOException("不支持的图片来源")
        val raw = ByteArrayOutputStream()
        (resolver.openInputStream(uri) ?: throw IOException("无法读取图片")).use { input ->
            val buffer = ByteArray(8192)
            var total = 0L
            while (true) {
                checkCancelled()
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > 20L * 1024 * 1024) throw IOException("图片不能超过 20MiB")
                raw.write(buffer, 0, count)
            }
        }
        val source = raw.toByteArray()
        var bitmap: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(source, 0, source.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("无法识别图片")
            if (bounds.outWidth.toLong() * bounds.outHeight > 100_000_000L) throw IOException("图片像素过多")
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
            bitmap = BitmapFactory.decodeByteArray(source, 0, source.size, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: throw IOException("无法识别图片")
            checkCancelled()
            val orientation = try { ExifInterface(ByteArrayInputStream(source)).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) } catch (_: IOException) { 1 }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, orientationMatrix(orientation), true)
            if (rotated !== bitmap) { bitmap.recycle(); bitmap = rotated }
            val alpha = bitmap.hasAlpha()
            val output = ByteArrayOutputStream()
            if (!bitmap.compress(if (alpha) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 90, output)) throw IOException("无法处理图片")
            checkCancelled()
            return NormalizedImage(output.toByteArray(), if (alpha) ".png" else ".jpg")
        } catch (error: OutOfMemoryError) {
            throw IOException("图片过大，内存不足，请选择较小图片", error)
        } finally { bitmap?.recycle() }
    }
    private fun orientationMatrix(orientation: Int) = Matrix().apply {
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
        private val protectedDrafts = mutableSetOf<String>()
        fun protectDraft(files: Collection<String>) = synchronized(lock) { protectedDrafts.addAll(files) }
        private val uuid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        private val filename = Regex("${uuid.pattern}\\.(jpg|png|bin)")
    }
}
