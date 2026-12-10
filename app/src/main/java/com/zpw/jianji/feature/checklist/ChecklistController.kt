package com.zpw.jianji.feature.checklist

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zpw.jianji.feature.editor.ChecklistSaveResult
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.R
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.plainText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class ChecklistSaveStatus { IDLE, SAVING, SAVED, FAILED }
enum class FlushResult { COMPLETED, FAILED, TIMED_OUT, CANCELLED }

fun checklistItemKey(blockId: String, itemId: String): String = "$blockId:$itemId"

private data class ToggleRequest(
    val entryId: String,
    val blockId: String,
    val itemId: String,
    val completed: Boolean,
    val key: String
)

private sealed interface Command {
    data class Toggle(val request: ToggleRequest) : Command
    data class Flush(val done: CompletableDeferred<Unit>) : Command
}

/**
 * Serializes rapid checkbox clicks. The queue lives as long as RecordState/ViewModel, not as long
 * as ReadScreen composition. Every save reads the latest active revision.
 */
@Stable
class ChecklistController(
    private val state: RecordState,
    private val scope: CoroutineScope,
    private val flushTimeoutMs: Long = 30_000
) : AutoCloseable {
    var overrides by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf(ChecklistSaveStatus.IDLE)
        private set
    private var failure: String? = null
    private val queue = Channel<Command>(Channel.UNLIMITED)
    private var pending = 0
    private val job: Job = scope.launch {
        for (command in queue) {
            when (command) {
                is Command.Toggle -> process(command.request)
                is Command.Flush -> command.done.complete(Unit)
            }
        }
    }

    fun hasPending(): Boolean = pending > 0

    fun toggle(blockId: String, itemId: String, completed: Boolean) {
        if (state.busy || state.securityBusy || state.sensitiveHidden) return
        val entry = state.active ?: return
        if (entry.locked && !state.unlocked) return
        if (!hasPending()) {
            failure = null
            error = null
        }
        val request = ToggleRequest(entry.id, blockId, itemId, completed, checklistItemKey(blockId, itemId))
        overrides = overrides + (request.key to completed)
        status = ChecklistSaveStatus.SAVING
        pending++
        if (!queue.trySend(Command.Toggle(request)).isSuccess) {
            pending--
            overrides = overrides - request.key
            failure = state.localized(R.string.checklist_queue_closed)
            error = failure
            status = ChecklistSaveStatus.FAILED
        }
    }

    /** Wait for all requests enqueued before this call and report the real result. */
    suspend fun flush(): FlushResult {
        if (job.isCancelled) return cancelledFlush()
        val done = CompletableDeferred<Unit>()
        if (!queue.trySend(Command.Flush(done)).isSuccess) return cancelledFlush()
        val completion = job.invokeOnCompletion { done.complete(Unit) }
        val waited = try {
            withTimeoutOrNull(flushTimeoutMs) { done.await() }
        } finally {
            completion.dispose()
        }
        return when {
            job.isCancelled -> cancelledFlush()
            waited == null -> {
                failure = state.localized(R.string.checklist_save_timeout)
                error = failure
                status = ChecklistSaveStatus.FAILED
                FlushResult.TIMED_OUT
            }
            failure != null -> FlushResult.FAILED
            else -> FlushResult.COMPLETED
        }
    }

    private fun cancelledFlush(): FlushResult {
        failure = state.localized(R.string.checklist_save_cancelled)
        error = failure
        status = ChecklistSaveStatus.FAILED
        return FlushResult.CANCELLED
    }

    private fun markNotProcessed(message: String, key: String) {
        overrides = overrides - key
        failure = message
        error = message
        status = ChecklistSaveStatus.FAILED
    }

    fun clearUi() {
        // Keep error/failure visible across page or lock transitions; only transient overlays clear.
        overrides = emptyMap()
        if (status == ChecklistSaveStatus.SAVED) status = ChecklistSaveStatus.IDLE
    }

    private suspend fun process(request: ToggleRequest) {
        try {
            val current = state.active ?: run {
                markNotProcessed(state.localized(R.string.checklist_record_closed), request.key)
                return
            }
            if (current.id != request.entryId) {
                markNotProcessed(state.localized(R.string.checklist_record_switched), request.key)
                return
            }
            val checklist = current.document().filterIsInstance<DocumentBlock.Checklist>()
                .firstOrNull { it.id == request.blockId }
            if (checklist == null) {
                markNotProcessed(state.localized(R.string.checklist_missing), request.key)
                return
            }
            val updatedChecklist = checklist.copy(groups = checklist.groups.map { group ->
                group.copy(items = group.items.map { item ->
                    if (item.id == request.itemId) item.copy(completed = request.completed) else item
                })
            })
            val blocks = current.document().map { if (it.id == checklist.id) updatedChecklist else it }
            val updated = current.copy(blocks = blocks, body = blocks.plainText())
            try {
                val result: ChecklistSaveResult = state.saveChecklist(updated)
                state.applyChecklistEntry(result)
                if (overrides[request.key] == request.completed) {
                    overrides = overrides - request.key
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                overrides = emptyMap()
                failure = state.localized(R.string.checklist_save_reverted)
                error = failure
            }
        } finally {
            pending = (pending - 1).coerceAtLeast(0)
            if (pending == 0) {
                status = if (failure != null) ChecklistSaveStatus.FAILED else ChecklistSaveStatus.SAVED
            }
        }
    }

    override fun close() {
        // Let already-enqueued requests drain; the owning ViewModel scope cancels the job if it is destroyed.
        queue.close()
    }
}
