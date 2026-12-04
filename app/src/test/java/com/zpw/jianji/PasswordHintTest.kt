package com.zpw.jianji

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.security.SecureRecords
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PasswordHintTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun hintCanBeSetWithoutChangingVerifier() = runBlocking {
        val name = "hint-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).allowMainThreadQueries().build()
        val repo = RecordRepository(db) { LocalImages(context).file(it) }
        val secure = SecureRecords(context, repo)
        try {
            secure.setup("test-password-123".toCharArray())
            val verifier = db.records().password()!!.verifier
            secure.updateHint("test-password-123".toCharArray(), "科研记录")
            assertEquals("科研记录", secure.passwordHint())
            assertEquals("verifier 不得变化", verifier, db.records().password()!!.verifier)
            try { secure.updateHint("wrong-password".toCharArray(), "x"); fail("错误密码不能修改提示") } catch (_: Exception) { }
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
