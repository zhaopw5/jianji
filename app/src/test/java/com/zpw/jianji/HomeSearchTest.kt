package com.zpw.jianji

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.feature.home.HomeScreen
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.Page
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.ui.JianjiTheme
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class HomeSearchTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: JianjiDatabase
    private lateinit var repository: RecordRepository
    private lateinit var state: RecordState

    @Before fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(context, JianjiDatabase::class.java).allowMainThreadQueries().build()
        repository = RecordRepository(db) { LocalImages(context).file(it) }
        repository.save(PreviewEntry("diary", LocalDate.of(2026, 11, 29), title = "日记标题", blocks = listOf(DocumentBlock.Text("日记跨栏内容"))), 0)
        repository.save(PreviewEntry("note", null, title = "跨栏随手记", blocks = listOf(DocumentBlock.Text("普通正文"))), 0)
        state = RecordState(context, repository)
        await { state.ready }
    }

    @After fun tearDown() { db.close() }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 30_000_000_000
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            if (System.nanoTime() > deadline) throw AssertionError("等待首页搜索超时")
            Thread.sleep(10)
        }
    }

    @Test fun searchesAcrossTabsAndOpensResult() {
        state.section = com.zpw.jianji.prototype.Section.DIARY
        compose.setContent { JianjiTheme { HomeScreen(state) } }
        compose.onNodeWithTag("home-search-toggle").performClick()
        compose.onNodeWithTag("home-search").performTextInput("跨栏")
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("跨栏随手记")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("跨栏随手记").assertExists()
        compose.onNodeWithText("跨栏随手记").performClick()
        compose.runOnIdle {
            assertEquals(Page.READ, state.page)
            assertEquals("note", state.active?.id)
        }
    }

    @Test fun contentChangeWithSameRecordCountRefreshesResults() = runBlocking {
        compose.setContent { JianjiTheme { HomeScreen(state) } }
        compose.onNodeWithTag("home-search-toggle").performClick()
        compose.onNodeWithTag("home-search").performTextInput("正文")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("普通正文", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        val current = repository.get("note")!!
        repository.save(current.copy(blocks = listOf(DocumentBlock.Text("更新后的正文"))), current.revision)
        state.load()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("更新后的正文", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("更新后的正文", substring = true).assertExists()
        Unit
    }

    @Test fun lockingARecordRemovesCachedHitWithoutChangingCount() = runBlocking {
        compose.setContent { JianjiTheme { HomeScreen(state) } }
        compose.onNodeWithTag("home-search-toggle").performClick()
        compose.onNodeWithTag("home-search").performTextInput("正文")
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("跨栏随手记")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("搜索结果 · 1").assertExists()
        val countBefore = state.entries.size

        val current = repository.get("note")!!
        val secure = SecureRecords(context, repository)
        secure.setup("test-password-123".toCharArray())
        secure.encrypt(current, "test-password-123".toCharArray())
        await { state.entries.firstOrNull { it.id == "note" }?.locked == true }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("搜索结果 · 0")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("跨栏随手记").assertDoesNotExist()
        compose.onNodeWithText("普通正文").assertDoesNotExist()
        assertEquals(countBefore, state.entries.size)
        val note = state.entries.single { it.id == "note" }
        assertTrue(note.locked)
        assertEquals("", note.title)
    }

    @Test fun clearingSearchRestoresPager() {
        compose.setContent { JianjiTheme { HomeScreen(state) } }
        compose.onNodeWithTag("home-search-toggle").performClick()
        compose.onNodeWithTag("home-search").performTextInput("跨栏")
        compose.waitUntil(5_000) { compose.onAllNodes(androidx.compose.ui.test.hasText("跨栏随手记")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("home-search-close").performClick()
        compose.onNodeWithTag("home-pager").assertExists()
    }
}
