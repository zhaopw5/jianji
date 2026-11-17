package com.zpw.jianji

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.prototype.PreviewEntry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Uses a separate test DB only; never clears the user's application database. */
@RunWith(AndroidJUnit4::class)
class DevicePersistenceTest {
    @Test fun recordSurvivesDatabaseCloseOnDevice() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "device-test-${UUID.randomUUID()}.db"
        fun open() = Room.databaseBuilder(context, JianjiDatabase::class.java, name).build()
        var db = open()
        try {
            val id = UUID.randomUUID().toString()
            RecordRepository(db) { context.getFileStreamPath(it) }.save(PreviewEntry(id, null, title = "设备测试", body = "重建后保留 ✅"), 0)
            db.close(); db = open()
            val restored = RecordRepository(db) { context.getFileStreamPath(it) }.get(id)!!
            assertEquals("设备测试", restored.title); assertEquals("重建后保留 ✅", restored.body)
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
