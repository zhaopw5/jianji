package com.zpw.jianji.feature.checklist

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zpw.jianji.feature.editor.ChecklistSaveResult
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.plainText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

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
    private val scope: CoroutineScope
) : AutoCloseable {
    var overrides by mutableStateOf<Map<String, Boolean>>(emptyMap())
        private set
    var error by mutableStateOf<String?>(null)
        private set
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
        if (state.busy || state.securityBusy) return
        val entry = state.active ?: return
        if (entry.locked && !state.unlocked) return
        val request = ToggleRequest(entry.id, blockId, itemId, completed, checklistItemKey(blockId, itemId))
        overrides = overrides + (request.key to completed)
        error = null
        pending++
        if (!queue.trySend(Command.Toggle(request)).isSuccess) {
            pending--
            overrides = overrides - request.key
            error = "待办保存队列已关闭，状态未提交；请重新打开记录。"
        }
    }

    /** Wait until every request enqueued before this call has been processed. */
    suspend fun flush() {
        if (job.isCancelled) return
        val done = CompletableDeferred<Unit>()
        if (!queue.trySend(Command.Flush(done)).isSuccess) return
        val completion = job.invokeOnCompletion { done.complete(Unit) }
        try {
            withTimeoutOrNull(30_000) { done.await() }
        } finally {
            completion.dispose()
        }
    }

    fun clearUi() {
        overrides = emptyMap()
        error = null
    }

    private suspend fun process(request: ToggleRequest) {
        try {
            val current = state.active ?: return
        if (current.id != request.entryId) {
            overrides = overrides - request.key
            return
        }
        val checklist = current.document().filterIsInstance<DocumentBlock.Checklist>()
            .firstOrNull { it.id == request.blockId }
        if (checklist == null) {
            overrides = overrides - request.key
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
            error = "待办状态保存失败，界面已回到上次保存状态；请重试。"
        }
        } finally {
            pending = (pending - 1).coerceAtLeast(0)
        }
    }

    override fun close() {
        // Let already-enqueued requests drain; the owning ViewModel scope cancels the job if it is destroyed.
        queue.close()
    }
}
