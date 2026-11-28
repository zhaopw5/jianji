package com.zpw.jianji.feature.checklist

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.plainText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

fun checklistItemKey(blockId: String, itemId: String): String = "$blockId:$itemId"

private data class ToggleRequest(
    val entryId: String,
    val blockId: String,
    val itemId: String,
    val completed: Boolean,
    val key: String
)

/**
 * Serializes rapid checkbox clicks. UI state is optimistic, but every save reads the latest
 * active revision and the queue is processed one request at a time.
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
    private val queue = Channel<ToggleRequest>(Channel.UNLIMITED)
    private val job: Job = scope.launch {
        for (request in queue) process(request)
    }

    fun toggle(blockId: String, itemId: String, completed: Boolean) {
        if (state.busy || state.securityBusy) return
        val entry = state.active ?: return
        if (entry.locked && !state.unlocked) return
        val request = ToggleRequest(entry.id, blockId, itemId, completed, checklistItemKey(blockId, itemId))
        overrides = overrides + (request.key to completed)
        error = null
        queue.trySend(request)
    }

    private suspend fun process(request: ToggleRequest) {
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
            val saved = state.saveChecklist(updated)
            val view = if (saved.locked) {
                saved.copy(title = updated.title, body = updated.body, blocks = updated.blocks)
            } else saved
            state.applyChecklistEntry(view)
            if (overrides[request.key] == request.completed) {
                overrides = overrides - request.key
            }
        } catch (_: Exception) {
            overrides = emptyMap()
            error = "待办状态保存失败，界面已回到上次保存状态；请重试。"
        }
    }

    override fun close() {
        queue.close()
        job.cancel()
    }
}
