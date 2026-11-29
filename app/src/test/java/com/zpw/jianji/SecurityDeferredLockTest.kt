package com.zpw.jianji

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.SecureRecords
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.DocumentBlock
import com.zpw.jianji.prototype.PreviewEntry
import java.util.UUID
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
class SecurityDeferredLockTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private fun repo(db: JianjiDatabase) = RecordRepository(db) { LocalImages(context).file(it) }
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + 30_000_000_000
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50))
            if (System.nanoTime() > deadline) fail("等待安全操作超时")
            Thread.sleep(10)
        }
    }
    private fun unlock(state: RecordState, password: CharArray) {
        state.securityAction("unlock", password.copyOf())
        await { state.unlocked && !state.securityBusy }
    }

    @Test fun rekeyBackgroundRequestDoesNotSurviveNextUnlock() = runBlocking {
        val name = "rekey-deferred-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val password = "password-123-456".toCharArray()
        val secure = SecureRecords(context, repository)
        val state = RecordState(context, repository)
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("private", null, title = "私密标题", blocks = listOf(DocumentBlock.Text("私密正文"))), 0)
            val sealed = secure.encrypt(saved, password)
            await { state.ready }
            state.open(sealed)
            unlock(state, password)
            state.rekeyActive(password.copyOf())
            state.onBackground()
            await { !state.securityBusy && !state.busy && !state.unlocked }
            unlock(state, password)
            assertEquals("私密标题", state.active!!.title)
            assertTrue(state.unlocked)
            // Let any stale deferred request run; it must not lock this fresh session.
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            assertTrue(state.unlocked)
        } finally {
            password.fill('\u0000'); db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun changePasswordBackgroundRequestDoesNotLockNextSession() = runBlocking {
        val name = "change-deferred-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repository = repo(db)
        val password = "old-password-123".toCharArray()
        val newPassword = "new-password-456".toCharArray()
        val secure = SecureRecords(context, repository)
        val state = RecordState(context, repository)
        try {
            secure.setup(password)
            val saved = repository.save(PreviewEntry("private", null, title = "私密标题", blocks = listOf(DocumentBlock.Text("私密正文"))), 0)
            val sealed = secure.encrypt(saved, password)
            await { state.ready }
            state.open(sealed)
            unlock(state, password)
            state.securityAction("change", password.copyOf(), newPassword.copyOf())
            state.onBackground()
            await { !state.securityBusy && !state.busy && !state.unlocked }
            unlock(state, newPassword)
            assertEquals("私密标题", state.active!!.title)
            assertTrue(state.unlocked)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            assertTrue(state.unlocked)
        } finally {
            password.fill('\u0000'); newPassword.fill('\u0000'); db.close(); context.deleteDatabase(name)
        }
    }
}
