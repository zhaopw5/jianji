package com.zpw.jianji

import android.os.Looper
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.lifecycle.ViewModelProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.database.RecordEntity
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.core.images.LocalImages
import com.zpw.jianji.feature.editor.RecordState
import com.zpw.jianji.prototype.PrototypeState
import kotlinx.coroutines.runBlocking
import org.junit.rules.ExternalResource
import org.robolectric.Shadows.shadowOf

/** Runs outside the activity rule so startup sees deterministic, persisted fixtures. */
class FreshRecordStorage(private val seed: Boolean = true) : ExternalResource() {
    override fun before() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(RecordState.DATABASE_NAME)
        context.getSharedPreferences("record-ui", Context.MODE_PRIVATE).edit().clear().commit()
        if (seed) {
            val db = Room.databaseBuilder(context, JianjiDatabase::class.java, RecordState.DATABASE_NAME).build()
            try {
                val repository = RecordRepository(db) { LocalImages(context).file(it) }
                runBlocking { PrototypeState().entries.forEach {
                    if (it.locked) db.records().insert(RecordEntity(it.id, it.date.toString(), "", true, it.createdAt, it.updatedAt, 1))
                    else repository.save(it, 0)
                } }
            } finally { db.close() }
        }
    }
}

fun ComposeTestRule.awaitRecordCondition(condition: () -> Boolean) {
    waitUntil(10000) { shadowOf(Looper.getMainLooper()).idle(); condition() }
}

fun ComposeTestRule.freshRecordState(): RecordState {
    val context = ApplicationProvider.getApplicationContext<Context>()
    lateinit var state: RecordState
    runOnIdle { state = RecordState.factory(context).create(RecordState::class.java) }
    awaitRecordCondition { state.ready }
    return state
}
