package com.zpw.jianji

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.ai.AiMemoryKind
import com.zpw.jianji.core.ai.AiMemoryStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiMemoryStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun similarMemoryIsMergedInsteadOfDuplicated() {
        val dir = java.io.File(context.filesDir, "ai-memory")
        dir.deleteRecursively()
        try {
            val store = AiMemoryStore(context)
            store.add(AiMemoryKind.USER, "回答先给结论，再给步骤")
            store.add(AiMemoryKind.USER, "回答先给结论再给步骤")
            val entries = store.entries(AiMemoryKind.USER)
            assertEquals(1, entries.size)
            assertTrue(entries.single().contains("回答先给结论"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun memoryPersistsAndRendersForPrompt() {
        val dir = java.io.File(context.filesDir, "ai-memory")
        dir.deleteRecursively()
        try {
            val store = AiMemoryStore(context)
            assertTrue(store.add(AiMemoryKind.USER, "回答先给结论，再给步骤"))
            assertTrue(store.add(AiMemoryKind.MEMORY, "用户常用 DeepSeek"))
            assertTrue(store.add(AiMemoryKind.USER, "回答先给结论，再给步骤"))

            val reloaded = AiMemoryStore(context)
            assertEquals(listOf("回答先给结论，再给步骤"), reloaded.entries(AiMemoryKind.USER))
            val prompt = reloaded.renderPrompt()
            assertTrue(prompt.contains("用户画像"))
            assertTrue(prompt.contains("回答先给结论"))
            assertTrue(prompt.contains("助手笔记"))
            assertTrue(prompt.contains("DeepSeek"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun pendingCandidatesCanBeApprovedOrRejected() {
        val dir = java.io.File(context.filesDir, "ai-memory")
        dir.deleteRecursively()
        try {
            val store = AiMemoryStore(context)
            val drafts = listOf(
                com.zpw.jianji.core.ai.AiMemoryDraft(AiMemoryKind.USER, "喜欢先看结论"),
                com.zpw.jianji.core.ai.AiMemoryDraft(AiMemoryKind.MEMORY, "正在做简记 App")
            )
            assertEquals(2, store.addPending(drafts, "测试会话"))
            val pending = store.pending()
            assertEquals(2, pending.size)
            val userCandidate = pending.first { it.kind == AiMemoryKind.USER }
            assertTrue(store.updatePending(userCandidate.id, "更喜欢先看结论"))
            assertEquals("更喜欢先看结论", store.pending().first { it.kind == AiMemoryKind.USER }.text)

            assertTrue(store.approvePending(pending.first { it.kind == AiMemoryKind.USER }.id))
            assertTrue(store.rejectPending(pending.first { it.kind == AiMemoryKind.MEMORY }.id))
            assertTrue(store.pending().isEmpty())
            assertEquals(listOf("更喜欢先看结论"), store.entries(AiMemoryKind.USER))
            assertTrue(store.entries(AiMemoryKind.MEMORY).isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun replaceAllRestoresMemoryAndPending() {
        val dir = java.io.File(context.filesDir, "ai-memory")
        dir.deleteRecursively()
        try {
            val store = AiMemoryStore(context)
            val candidate = com.zpw.jianji.core.ai.AiMemoryCandidate("c1", AiMemoryKind.MEMORY, "候选", "会话", 0L)
            assertTrue(store.replaceAll(listOf("用户偏好"), listOf("助手笔记"), listOf(candidate)))
            val reloaded = AiMemoryStore(context)
            assertEquals(listOf("用户偏好"), reloaded.entries(AiMemoryKind.USER))
            assertEquals(listOf("助手笔记"), reloaded.entries(AiMemoryKind.MEMORY))
            assertEquals("候选", reloaded.pending().single().text)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun editDeleteAndClearPersist() {
        val dir = java.io.File(context.filesDir, "ai-memory")
        dir.deleteRecursively()
        try {
            val store = AiMemoryStore(context)
            store.add(AiMemoryKind.USER, "旧偏好")
            assertTrue(store.update(AiMemoryKind.USER, 0, "新偏好"))
            assertEquals("新偏好", store.entries(AiMemoryKind.USER).single())
            store.delete(AiMemoryKind.USER, 0)
            assertTrue(store.entries(AiMemoryKind.USER).isEmpty())
            store.add(AiMemoryKind.MEMORY, "笔记")
            store.clear(AiMemoryKind.MEMORY)
            assertTrue(AiMemoryStore(context).entries(AiMemoryKind.MEMORY).isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }
}
