package com.zpw.jianji.feature.settings

import android.app.Application
import android.net.Uri
import android.content.Intent
import android.content.ClipData
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import java.io.File
import java.util.UUID
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.zpw.jianji.BuildConfig
import com.zpw.jianji.core.export.*
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.prototype.PreviewEntry
import kotlinx.coroutines.*

class BackupViewModel(app: Application, private val repository: RecordRepository) : AndroidViewModel(app) {
    private val engine = BackupEngine(app, repository)
    var busy by mutableStateOf(false); private set
    var cancellable by mutableStateOf(false); private set
    var status by mutableStateOf<String?>(null); private set
    var plan by mutableStateOf<ImportPlan?>(null); private set
    val replacements = mutableStateMapOf<String, Boolean>()
    var recoveryAvailable by mutableStateOf(false); private set
    var pendingTextRecord: PreviewEntry? = null
    /** One explicit, single-use authorization for exporting an unlocked locked record as plaintext. */
    var pendingPlainExport: PreviewEntry? = null; private set
    fun authorizePlainExport(entry: PreviewEntry) { pendingPlainExport = entry.takeIf { it.locked } }
    fun cancelPlainExport() { pendingPlainExport = null }
    private var job: Job? = null
    init { viewModelScope.launch(Dispatchers.IO) { val available = engine.hasRecovery(); withContext(Dispatchers.Main) { recoveryAvailable = available } } }
    fun cancel() { if (cancellable) job?.cancel() }
    fun shareRecord(entry: PreviewEntry) = launchOperation("正在准备分享文件…", true) {
        val app = getApplication<Application>()
        val file = withContext(Dispatchers.IO) {
            val folder = File(app.cacheDir, "shared-records").apply { check(mkdirs() || isDirectory) }
            folder.listFiles()?.filter { it.isFile && it.canonicalFile.parentFile == folder.canonicalFile && System.currentTimeMillis() - it.lastModified() > 86400000 }?.forEach { it.delete() }
            com.zpw.jianji.core.security.SensitiveOperations.mutex.lock()
            try {
                val current = repository.get(entry.id)
                check(!entry.locked && current?.locked != true) { "加密记录不能通过普通分享导出" }
                File(folder, "${UUID.randomUUID()}.txt").also { it.writeText(ReadableExport.text(entry), Charsets.UTF_8) }
            } finally { com.zpw.jianji.core.security.SensitiveOperations.mutex.unlock() }
        }
        val uri = FileProvider.getUriForFile(app, app.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("简记文字导出", uri) }
        app.startActivity(Intent.createChooser(send, "分享记录 TXT").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        "已打开系统分享面板。TXT 不包含图片文件。"
    }
    fun discardPlan() { if (!busy) { val old = plan; plan = null; replacements.clear(); viewModelScope.launch(Dispatchers.IO) { old?.close() } } }
    /** Export selected records either merged into one document or as one document per record. */
    fun exportBatch(uri: Uri?, kind: String, merge: Boolean, ids: Set<String>) {
        if (uri == null) { status = "已取消批量导出，记录未改变。"; return }
        if (busy || ids.isEmpty()) return
        launchOperation("正在批量导出，请勿关闭应用…", true) {
            withContext(Dispatchers.IO) {
                val entries = ids.mapNotNull { repository.get(it) }
                check(entries.isNotEmpty()) { "所选记录已不存在" }
                val resolver = getApplication<Application>().contentResolver
                val mime = if (kind == "json") "application/json" else "text/plain"
                val extension = if (kind == "json") "json" else "txt"
                suspend fun writeOne(target: Uri, selected: List<PreviewEntry>) {
                    val output = resolver.openOutputStream(target, "wt") ?: error("无法打开保存位置")
                    output.use {
                        if (kind == "json") engine.exportRecords(selected, it, BuildConfig.VERSION_NAME)
                        else engine.writeReadableText(selected, it)
                    }
                }
                if (merge) {
                    writeOne(uri, entries)
                } else {
                    for ((index, entry) in entries.withIndex()) {
                        val raw = entry.date?.toString() ?: entry.title.ifBlank { "随手记" }
                        val safe = raw.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(60)
                        val name = "简记_${safe}_${index + 1}.$extension"
                        val target = DocumentsContract.createDocument(resolver, uri, mime, name)
                            ?: error("无法在所选目录创建文件：$name")
                        writeOne(target, listOf(entry))
                    }
                }
            }
            if (kind == "json") "批量导出成功：${ids.size} 条记录，JSON 可用于完整恢复。"
            else "批量导出成功：${ids.size} 条记录，TXT 为阅读文件。"
        }
    }
    fun export(uri: Uri?, kind: String) {
        val authorized = if (kind == "plaintext") pendingPlainExport else null
        if (kind == "plaintext") pendingPlainExport = null
        if (uri == null) { status = "已取消导出，记录未改变。"; return }
        if (busy) return
        val entry = pendingTextRecord
        launchOperation("正在导出，请勿关闭应用…", true) {
            withContext(Dispatchers.IO) {
                val ctx = currentCoroutineContext()
                val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: error("无法打开保存位置")
                out.use {
                    when (kind) {
                        "txt" -> {
                            check(entry != null)
                            com.zpw.jianji.core.security.SensitiveOperations.mutex.lock()
                            try { check(!entry.locked && repository.get(entry.id)?.locked != true); it.write(ReadableExport.text(entry).toByteArray(Charsets.UTF_8)) }
                            finally { com.zpw.jianji.core.security.SensitiveOperations.mutex.unlock() }
                        }
                        "plaintext" -> {
                            check(authorized != null) { "本次明文导出未获授权，请解锁记录后重新确认" }
                            com.zpw.jianji.core.security.SensitiveOperations.mutex.lock()
                            try { it.write(ReadableExport.text(authorized.copy(locked = false, encryptedPayload = null)).toByteArray(Charsets.UTF_8)) }
                            finally { com.zpw.jianji.core.security.SensitiveOperations.mutex.unlock() }
                        }
                        "recovery" -> engine.exportRecovery(it)
                        else -> engine.export(it, BuildConfig.VERSION_NAME, kind == "zip") { ctx.ensureActive() }
                    }
                }
            }
            when (kind) {
                "plaintext" -> "导出成功。本次明文授权已结束；TXT 不含图片，文件已离开应用保护范围。"
                "zip", "txt" -> "导出成功。这是阅读文件；完整恢复请使用 JSON 备份。"
                else -> "导出成功。文件包含完整文字与图片，请妥善保管。"
            }
        }
    }
    fun prepare(uri: Uri?) {
        if (uri == null) { status = "已取消选择备份，记录未改变。"; return }
        if (busy) return
        discardPlan()
        launchOperation("正在校验备份与图片…", true) {
            var prepared: ImportPlan? = null
            try {
                withContext(Dispatchers.IO) {
                    val ctx = currentCoroutineContext()
                    getApplication<Application>().contentResolver.openInputStream(uri).use { input ->
                        check(input != null)
                        prepared = engine.prepare(input) { ctx.ensureActive() }
                    }
                }
                plan = prepared; prepared = null; replacements.clear()
                "校验通过，请确认恢复预览。尚未修改本机记录。"
            } finally { withContext(NonCancellable + Dispatchers.IO) { prepared?.close() } }
        }
    }
    fun apply() {
        val current = plan ?: return
        val selected = replacements.filterValues { it }.keys.toSet()
        launchOperation("正在创建恢复点并恢复，完成前请勿关闭应用…", false) {
            val count = withContext(Dispatchers.IO + NonCancellable) { engine.apply(current, selected, BuildConfig.VERSION_NAME) }
            plan = null; replacements.clear()
            withContext(Dispatchers.IO) { current.close() }
            recoveryAvailable = withContext(Dispatchers.IO) { engine.hasRecovery() }
            "恢复完成：写入 $count 条记录。重复项和未选择替换的冲突已保留本机版本。"
        }
    }
    fun undo() = launchOperation("正在还原恢复前的数据…", false) {
        withContext(Dispatchers.IO + NonCancellable) { engine.undo() }
        "已撤销上次恢复，本机记录回到该次恢复之前。"
    }
    private fun launchOperation(message: String, canCancel: Boolean, action: suspend () -> String) {
        if (busy) return
        busy = true; cancellable = canCancel; status = message
        job = viewModelScope.launch {
            try { status = action() }
            catch (_: CancellationException) { status = "操作已取消。导出途中取消可能留下不完整文件，请删除该文件。" }
            catch (e: BackupCapacityException) { status = e.message }
            catch (_: Exception) { status = "操作未完成：请检查文件版本、完整性、存储空间，或重新选择文件预览。本机原记录未被部分覆盖；导出失败文件请删除。" }
            finally {
                withContext(NonCancellable + Dispatchers.IO) { val available = engine.hasRecovery(); withContext(Dispatchers.Main) { recoveryAvailable = available } }
                busy = false; cancellable = false
            }
        }
    }
    override fun onCleared() {
        val old = plan
        if (!busy) CoroutineScope(Dispatchers.IO).launch { old?.close() }
    }
    companion object {
        fun factory(app: Application, repository: RecordRepository) = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST") return BackupViewModel(app, repository) as T
            }
        }
    }
}
