package com.zpw.jianji

import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChecklistSafetyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { LocalImages(context).file(it) }
    private fun sample() = DocumentBlock.Checklist(
        id = "block-1",
        sourceText = "原始语音",
        groups = listOf(
            ChecklistGroup("group-1", "购物", listOf(
                ChecklistItem("item-1", "牛奶", completed = false, note = "低脂")
            ))
        )
    )
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            if (System.nanoTime() > deadline) fail("等待本地状态超时")
            Thread.sleep(10)
        }
    }

    @Test fun draftBodySetterCannotReplaceChecklistBlocks() {
        val db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        val repository = repo(db)
        val store = ViewModelStore()
        val state = RecordState(context, repository)
        store.put("record", state)
        try {
            val saved = runBlocking { repository.save(PreviewEntry("todo", null, blocks = listOf(sample())), 0) }
            await { state.ready }
            state.open(saved)
            state.edit()
            val before = state.draftBlocks
            assertTrue(before.any { it is DocumentBlock.Checklist })

            state.draftBody = "整段替换会清空清单"

            assertEquals(before, state.draftBlocks)
            assertTrue("必须保留清单块", state.draftBlocks.any { it is DocumentBlock.Checklist })
            assertTrue("必须明确提示不能整段替换", state.saveError?.contains("待办") == true)
        } finally {
            store.clear()
            db.close()
        }
    }
}
