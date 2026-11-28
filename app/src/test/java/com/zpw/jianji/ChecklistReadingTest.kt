package com.zpw.jianji

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.feature.checklist.ChecklistController
import com.zpw.jianji.feature.checklist.ChecklistSaveStatus
import com.zpw.jianji.feature.checklist.FlushResult
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import com.zpw.jianji.prototype.progress
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ChecklistReadingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { LocalImages(context).file(it) }
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 30_000_000_000
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            if (System.nanoTime() > deadline) fail("等待待办保存超时")
            Thread.sleep(10)
        }
    }
    private fun checklist() = DocumentBlock.Checklist(
        id = "checklist",
        groups = listOf(ChecklistGroup("group", "工作", listOf(
            ChecklistItem("i1", "第一项"),
            ChecklistItem("i2", "第二项", completed = true)
        )))
    )
    private fun openState(db: JianjiDatabase): Pair<RecordState, CoroutineScope> {
        val state = RecordState(context, repo(db))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        await { state.ready }
        return state to scope
    }

    @Test fun rapidTogglesAreSerializedAndSurviveNewState() = runBlocking {
        val name = "checklist-reading-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
        val (state, scope) = openState(db)
        val controller = ChecklistController(state, scope)
        try {
            state.open(saved)
            controller.toggle("checklist", "i1", true)
            controller.toggle("checklist", "i2", false)
            controller.toggle("checklist", "i1", false)
            await {
                controller.overrides.isEmpty() &&
                    runBlocking { repository.get("todo")!!.document().filterIsInstance<DocumentBlock.Checklist>().single()
                        .groups.single().items.map { it.completed } } == listOf(false, false)
            }
            assertEquals(0 to 2, repository.get("todo")!!.document()
                .filterIsInstance<DocumentBlock.Checklist>().single().progress())
            val restored = RecordState(context, repository)
            await { restored.ready }
            val current = repository.get("todo")!!
            restored.open(current)
            val restoredItems = restored.active!!.document().filterIsInstance<DocumentBlock.Checklist>().single()
            assertEquals(listOf(false, false), restoredItems.groups.single().items.map { it.completed })
        } finally {
            controller.close(); scope.cancel(); db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun submittedTogglesSurviveLeavingReadPageAndOpeningAnotherRecord() = runBlocking {
        val name = "checklist-leave-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
        val other = repository.save(PreviewEntry("other", null, title = "另一条", blocks = listOf(DocumentBlock.Text("内容"))), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved)
            val controller = state.checklistController
            controller.toggle("checklist", "i1", true)
            controller.toggle("checklist", "i2", false)
            // Leave and open another record immediately; navigation must wait for the queue.
            state.back()
            state.open(other)
            await {
                controller.overrides.isEmpty() &&
                    runBlocking { repository.get("todo")!!.document().filterIsInstance<DocumentBlock.Checklist>().single()
                        .groups.single().items.map { it.completed } } == listOf(true, false)
            }
            assertEquals("other", state.active!!.id)
            state.open(repository.get("todo")!!)
            assertEquals(listOf(true, false), state.active!!.document().filterIsInstance<DocumentBlock.Checklist>()
                .single().groups.single().items.map { it.completed })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun rapidToggleThenEditWaitsForLatestChecklistState() = runBlocking {
        val name = "checklist-edit-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
        val state = RecordState(context, repository)
        try {
            await { state.ready }
            state.open(saved)
            val controller = state.checklistController
            controller.toggle("checklist", "i1", true)
            state.edit()
            await { state.page == com.zpw.jianji.prototype.Page.EDIT && !state.busy }
            val edited = state.draftBlocks.filterIsInstance<DocumentBlock.Checklist>().single()
            assertTrue(edited.groups.single().items.first().completed)
            assertEquals(listOf(true, true), edited.groups.single().items.map { it.completed })
        } finally { db.close(); context.deleteDatabase(name) }
    }

    @Test fun backgroundLockHidesImmediatelyThenDrainsChecklistQueue() = runBlocking {
        val name = "checklist-background-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val password = "checklist-password-123".toCharArray()
        val secure = SecureRecords(context, repository)
        val state = RecordState(context, repository)
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
            val sealed = secure.encrypt(saved, password)
            await { state.ready }
            state.open(sealed)
            state.securityAction("unlock", password.copyOf())
            await { state.unlocked && !state.securityBusy }
            state.checklistController.toggle("checklist", "i1", true)
            state.onBackground()
            // The text view must disappear before the queue finishes.
            assertFalse(state.unlocked)
            await { !state.unlocked && !state.securityBusy }
            assertEquals("", state.active!!.body)
            assertTrue(state.active!!.blocks.isEmpty())
            secure.unlock(repository.get("todo")!!, password).use { unlocked ->
                assertTrue(unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>()
                    .single().groups.single().items.first().completed)
            }
        } finally {
            password.fill('\u0000'); db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun timedOutFlushIsNotReportedAsSuccess() = runBlocking {
        val name = "checklist-timeout-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
        val state = RecordState(context, repository)
        // This dispatcher never runs the actor, so the barrier cannot complete within 1 ms.
        val blocked = object : CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) = Unit
        }
        val scope = CoroutineScope(SupervisorJob() + blocked)
        val controller = ChecklistController(state, scope, flushTimeoutMs = 1)
        try {
            await { state.ready }
            state.open(saved)
            controller.toggle("checklist", "i1", true)
            assertEquals(FlushResult.TIMED_OUT, controller.flush())
            assertEquals(ChecklistSaveStatus.FAILED, controller.status)
            assertNotNull(controller.error)
        } finally {
            controller.close(); scope.cancel(); db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun backgroundLockWhileBusyHidesImmediatelyAndClearsAfterSave() = runBlocking {
        val name = "checklist-busy-lock-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val password = "checklist-password-123".toCharArray()
        val secure = SecureRecords(context, repository)
        val state = RecordState(context, repository)
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(DocumentBlock.Text("私密正文"))), 0)
            val sealed = secure.encrypt(saved, password)
            await { state.ready }
            state.open(sealed)
            state.securityAction("unlock", password.copyOf())
            await { state.unlocked && !state.securityBusy }
            state.edit()
            val textId = state.draftBlocks.filterIsInstance<DocumentBlock.Text>().first().id
            state.updateText(textId, androidx.compose.ui.text.input.TextFieldValue("修改后的私密正文"))
            state.finishEditing()
            // finishEditing owns busy; a background request must hide the UI immediately without
            // cancelling that in-flight save.
            state.onBackground()
            assertTrue(state.sensitiveHidden)
            await { !state.unlocked && !state.securityBusy && !state.busy }
            assertFalse(state.sensitiveHidden)
            assertEquals("", state.active!!.body)
        } finally {
            password.fill('\u0000'); db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun failedSaveReportsFailedFlushAndState() = runBlocking {
        val name = "checklist-failure-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
        val state = RecordState(context, repository)
        val controller = state.checklistController
        try {
            await { state.ready }
            state.open(saved)
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_checklist_update BEFORE UPDATE ON RecordEntity BEGIN SELECT RAISE(ABORT, 'injected'); END"
            )
            controller.toggle("checklist", "i1", true)
            await { controller.error != null }
            assertEquals(ChecklistSaveStatus.FAILED, controller.status)
            assertEquals(FlushResult.FAILED, controller.flush())
            assertTrue(controller.overrides.isEmpty())
            assertFalse(repository.get("todo")!!.document().filterIsInstance<DocumentBlock.Checklist>()
                .single().groups.single().items.first().completed)
        } finally {
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_checklist_update")
            db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun lockWaitsForQueuedChecklistSaveAndClearsPlaintext() = runBlocking {
        val name = "checklist-lock-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val password = "checklist-password-123".toCharArray()
        val secure = SecureRecords(context, repository)
        val state = RecordState(context, repository)
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
            val sealed = secure.encrypt(saved, password)
            await { state.ready }
            state.open(sealed)
            state.securityAction("unlock", password.copyOf())
            await { state.unlocked && !state.securityBusy }
            val controller = state.checklistController
            controller.toggle("checklist", "i1", true)
            // Lock immediately: it must flush the queue before clearing plaintext.
            state.lockSensitive()
            await { !state.unlocked && !state.securityBusy }
            assertEquals("", state.active!!.title)
            assertEquals("", state.active!!.body)
            assertTrue(state.active!!.blocks.isEmpty())
            val entry = state.entries.single { it.id == "todo" }
            assertEquals("", entry.title)
            assertEquals("", entry.body)
            assertTrue(entry.blocks.isEmpty())
            val locked = repository.get("todo")!!
            assertTrue(locked.locked)
            secure.unlock(locked, password).use { unlocked ->
                assertTrue(unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>().single()
                    .groups.single().items.first().completed)
            }
            state.securityAction("unlock", password.copyOf())
            await { state.unlocked && !state.securityBusy }
            assertTrue(state.active!!.document().filterIsInstance<DocumentBlock.Checklist>().single()
                .groups.single().items.first().completed)
        } finally {
            password.fill('\u0000'); db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun encryptedToggleUsesSaveUnlockedAndKeepsCiphertext() = runBlocking {
        val name = "checklist-encrypted-reading-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val password = "checklist-password-123".toCharArray()
        val secure = SecureRecords(context, repository)
        val state = RecordState(context, repository)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
            val sealed = secure.encrypt(saved, password)
            await { state.ready }
            state.open(sealed)
            state.securityAction("unlock", password.copyOf())
            await { state.unlocked && !state.securityBusy }
            val controller = ChecklistController(state, scope)
            try {
                controller.toggle("checklist", "i1", true)
                await {
                    controller.overrides.isEmpty() &&
                        runBlocking { repository.get("todo")!!.blocks.isEmpty() }
                }
                val listed = state.entries.single { it.id == "todo" }
                assertTrue("entries 必须是密文投影", listed.locked)
                assertEquals("", listed.title)
                assertEquals("", listed.body)
                assertTrue(listed.blocks.isEmpty())
                val locked = repository.get("todo")!!
                assertTrue(locked.locked)
                assertTrue(locked.blocks.isEmpty())
                secure.unlock(locked, password).use { unlocked ->
                    val item = unlocked.record.document().filterIsInstance<DocumentBlock.Checklist>().single()
                        .groups.single().items.first()
                    assertTrue(item.completed)
                }
            } finally { controller.close() }
        } finally {
            password.fill('\u0000'); scope.cancel(); db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun closingControllerDrainsSubmittedRequests() = runBlocking {
        val name = "checklist-close-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
        val state = RecordState(context, repository)
        val controller = ChecklistController(state, kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate
        ))
        try {
            await { state.ready }
            state.open(saved)
            controller.toggle("checklist", "i1", true)
            controller.close()
            await {
                runBlocking {
                    repository.get("todo")!!.document().filterIsInstance<DocumentBlock.Checklist>().single()
                        .groups.single().items.first().completed
                }
            }
            assertTrue(repository.get("todo")!!.document().filterIsInstance<DocumentBlock.Checklist>()
                .single().groups.single().items.first().completed)
        } finally {
            db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun failedSaveRevertsOverridesAndKeepsDatabaseState() = runBlocking {
        val name = "checklist-failure-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val saved = repository.save(PreviewEntry("todo", null, blocks = listOf(checklist())), 0)
        val (state, scope) = openState(db)
        val controller = ChecklistController(state, scope)
        try {
            state.open(saved)
            db.openHelper.writableDatabase.execSQL(
                "CREATE TRIGGER fail_checklist_update BEFORE UPDATE ON RecordEntity BEGIN SELECT RAISE(ABORT, 'injected'); END"
            )
            controller.toggle("checklist", "i1", true)
            await { controller.error != null }
            assertTrue(controller.overrides.isEmpty())
            val current = repository.get("todo")!!
            assertFalse(current.document().filterIsInstance<DocumentBlock.Checklist>().single()
                .groups.single().items.first().completed)
            assertFalse(state.active!!.document().filterIsInstance<DocumentBlock.Checklist>().single()
                .groups.single().items.first().completed)
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_checklist_update")
        } finally {
            controller.close(); scope.cancel(); db.close(); context.deleteDatabase(name)
        }
    }
}
