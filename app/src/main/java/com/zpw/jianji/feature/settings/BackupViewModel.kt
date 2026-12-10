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
import com.zpw.jianji.R
import com.zpw.jianji.core.settings.localizedString
import com.zpw.jianji.core.export.*
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.prototype.PreviewEntry
import kotlinx.coroutines.*

class BackupViewModel(app: Application, private val repository: RecordRepository) : AndroidViewModel(app) {
    private val appContext = app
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
    fun shareRecord(entry: PreviewEntry) = launchOperation(appContext.localizedString(R.string.backup_preparing_share), true) {
        val app = getApplication<Application>()
        val file = withContext(Dispatchers.IO) {
            val folder = File(app.cacheDir, "shared-records").apply { check(mkdirs() || isDirectory) }
            folder.listFiles()?.filter { it.isFile && it.canonicalFile.parentFile == folder.canonicalFile && System.currentTimeMillis() - it.lastModified() > 86400000 }?.forEach { it.delete() }
            com.zpw.jianji.core.security.SensitiveOperations.mutex.lock()
            try {
                val current = repository.get(entry.id)
                check(!entry.locked && current?.locked != true) { appContext.localizedString(R.string.backup_encrypted_share) }
                File(folder, "${UUID.randomUUID()}.txt").also { it.writeText(ReadableExport.text(entry), Charsets.UTF_8) }
            } finally { com.zpw.jianji.core.security.SensitiveOperations.mutex.unlock() }
        }
        val uri = FileProvider.getUriForFile(app, app.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri("简记文字导出", uri) }
        app.startActivity(Intent.createChooser(send, appContext.localizedString(R.string.backup_share_chooser)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        appContext.localizedString(R.string.backup_share_opened)
    }
    fun discardPlan() { if (!busy) { val old = plan; plan = null; replacements.clear(); viewModelScope.launch(Dispatchers.IO) { old?.close() } } }
    /** Export selected records either merged into one document or as one document per record. */
    fun exportBatch(uri: Uri?, kind: String, merge: Boolean, ids: Set<String>) {
        if (uri == null) { status = appContext.localizedString(R.string.backup_batch_cancelled); return }
        if (busy || ids.isEmpty()) return
        launchOperation(appContext.localizedString(R.string.backup_batch_exporting), true) {
            withContext(Dispatchers.IO) {
                val entries = ids.mapNotNull { repository.get(it) }
                check(entries.isNotEmpty()) { appContext.localizedString(R.string.backup_selection_missing) }
                val resolver = getApplication<Application>().contentResolver
                val mime = if (kind == "json") "application/json" else "text/plain"
                val extension = if (kind == "json") "json" else "txt"
                suspend fun writeOne(target: Uri, selected: List<PreviewEntry>) {
                    val output = resolver.openOutputStream(target, "wt") ?: error(appContext.localizedString(R.string.backup_open_failed))
                    output.use {
                        if (kind == "json") engine.exportRecords(selected, it, BuildConfig.VERSION_NAME)
                        else engine.writeReadableText(selected, it)
                    }
                }
                if (merge) {
                    writeOne(uri, entries)
                } else {
                    for ((index, entry) in entries.withIndex()) {
                        val raw = entry.date?.toString() ?: entry.title.ifBlank { appContext.localizedString(R.string.backup_quick_note_name) }
                        val safe = raw.replace(Regex("[\\\\/:*?\"<>|\\s]+"), "_").take(60)
                        val name = appContext.localizedString(R.string.backup_filename_prefix) + "${safe}_${index + 1}.$extension"
                        val target = DocumentsContract.createDocument(resolver, uri, mime, name)
                            ?: error(appContext.localizedString(R.string.backup_create_failed, name))
                        writeOne(target, listOf(entry))
                    }
                }
            }
            if (kind == "json") appContext.localizedString(R.string.backup_batch_json_success, ids.size)
            else appContext.localizedString(R.string.backup_batch_txt_success, ids.size)
        }
    }
    fun export(uri: Uri?, kind: String) {
        val authorized = if (kind == "plaintext") pendingPlainExport else null
        if (kind == "plaintext") pendingPlainExport = null
        if (uri == null) { status = appContext.localizedString(R.string.backup_export_cancelled); return }
        if (busy) return
        val entry = pendingTextRecord
        launchOperation(appContext.localizedString(R.string.backup_exporting), true) {
            withContext(Dispatchers.IO) {
                val ctx = currentCoroutineContext()
                val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: error(appContext.localizedString(R.string.backup_open_failed))
                out.use {
                    when (kind) {
                        "txt" -> {
                            check(entry != null)
                            com.zpw.jianji.core.security.SensitiveOperations.mutex.lock()
                            try { check(!entry.locked && repository.get(entry.id)?.locked != true); it.write(ReadableExport.text(entry).toByteArray(Charsets.UTF_8)) }
                            finally { com.zpw.jianji.core.security.SensitiveOperations.mutex.unlock() }
                        }
                        "plaintext" -> {
                            check(authorized != null) { appContext.localizedString(R.string.backup_plain_unauthorized) }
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
                "plaintext" -> appContext.localizedString(R.string.backup_plain_success)
                "zip", "txt" -> appContext.localizedString(R.string.backup_readable_success)
                else -> appContext.localizedString(R.string.backup_full_success)
            }
        }
    }
    fun prepare(uri: Uri?) {
        if (uri == null) { status = appContext.localizedString(R.string.backup_pick_cancelled); return }
        if (busy) return
        discardPlan()
        launchOperation(appContext.localizedString(R.string.backup_validating), true) {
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
                appContext.localizedString(R.string.backup_validated)
            } finally { withContext(NonCancellable + Dispatchers.IO) { prepared?.close() } }
        }
    }
    fun apply() {
        val current = plan ?: return
        val selected = replacements.filterValues { it }.keys.toSet()
        launchOperation(appContext.localizedString(R.string.backup_restoring), false) {
            val count = withContext(Dispatchers.IO + NonCancellable) { engine.apply(current, selected, BuildConfig.VERSION_NAME) }
            plan = null; replacements.clear()
            withContext(Dispatchers.IO) { current.close() }
            recoveryAvailable = withContext(Dispatchers.IO) { engine.hasRecovery() }
            appContext.localizedString(R.string.backup_restored, count)
        }
    }
    fun undo() = launchOperation(appContext.localizedString(R.string.backup_undoing), false) {
        withContext(Dispatchers.IO + NonCancellable) { engine.undo() }
        appContext.localizedString(R.string.backup_undone)
    }
    private fun launchOperation(message: String, canCancel: Boolean, action: suspend () -> String) {
        if (busy) return
        busy = true; cancellable = canCancel; status = message
        job = viewModelScope.launch {
            try { status = action() }
            catch (_: CancellationException) { status = appContext.localizedString(R.string.backup_cancelled) }
            catch (e: BackupCapacityException) { status = e.message }
            catch (_: Exception) { status = appContext.localizedString(R.string.backup_failed) }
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
