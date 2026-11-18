package com.zpw.jianji
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.core.security.SecureRecords
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class SecurityStartupTest {
 @Test fun emptyStartup() = runBlocking {
  val c=ApplicationProvider.getApplicationContext<Context>()
  val db=Room.inMemoryDatabaseBuilder(c,JianjiDatabase::class.java).build()
  try { val r=RecordRepository(db){LocalImages(c).file(it)}; val s=SecureRecords(c,r)
   s.finishPendingCleanup(); assertFalse(s.hasPassword()); assertTrue(r.list().isEmpty()); LocalImages(c).recover(r.referencedAttachments())
  } finally { db.close() }
 }
}
