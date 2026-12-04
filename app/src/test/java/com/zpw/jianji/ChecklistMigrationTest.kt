package com.zpw.jianji

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.checklist.ChecklistCodec
import com.zpw.jianji.core.database.BlockEntity
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.database.RecordEntity
import com.zpw.jianji.core.repository.RecordRepository
import com.zpw.jianji.prototype.ChecklistGroup
import com.zpw.jianji.prototype.ChecklistItem
import com.zpw.jianji.prototype.DocumentBlock
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChecklistMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun createLegacyDatabase(name: String, schemaVersion: Int, insert: (SupportSQLiteDatabase) -> Unit) {
        context.deleteDatabase(name)
        val schema = JSONObject(File("schemas/com.zpw.jianji.core.database.JianjiDatabase/$schemaVersion.json").readText())
            .getJSONObject("database")
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(
                object : SupportSQLiteOpenHelper.Callback(schemaVersion) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val entities = schema.getJSONArray("entities")
                        for (i in 0 until entities.length()) {
                            val entity = entities.getJSONObject(i)
                            db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                            val indices = entity.optJSONArray("indices") ?: JSONArray()
                            for (j in 0 until indices.length()) {
                                db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                            }
                        }
                        insert(db)
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                }
            ).build()
        )
        helper.writableDatabase
        helper.close()
    }

    @Test fun schemaTwoMigratesToThreeWithoutLosingTextImageOrOrder() = runBlocking {
        val name = "checklist-mig2-${UUID.randomUUID().toString().take(8)}.db"
        createLegacyDatabase(name, 2) { db ->
            db.execSQL("INSERT INTO RecordEntity(id,date,title,locked,createdAt,updatedAt,revision,encryptedPayload) VALUES('diary','2026-11-17','旧日记',0,1,2,1,NULL)")
            db.execSQL("INSERT INTO RecordEntity(id,date,title,locked,createdAt,updatedAt,revision,encryptedPayload) VALUES('note',NULL,'旧随手记',0,3,4,1,NULL)")
            db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId) VALUES('diary',0,'b0','第一段',NULL)")
            db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId) VALUES('diary',1,'b1',NULL,'image-token')")
            db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId) VALUES('diary',2,'b2','第三段',NULL)")
            db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId) VALUES('note',0,'n0','便签正文',NULL)")
            db.execSQL("INSERT INTO PasswordEntity(id,verifier) VALUES(1,'old-verifier')")
        }
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name)
            .addMigrations(JianjiDatabase.MIGRATION_2_3, JianjiDatabase.MIGRATION_3_4).build()
        try {
            val repo = RecordRepository(db) { File(context.cacheDir, it) }
            assertEquals(2, db.records().records().size)
            val diary = repo.get("diary")!!
            assertEquals("旧日记", diary.title)
            assertEquals("第一段\n\n第三段", diary.body)
            assertEquals(listOf("b0", "b1", "b2"), diary.document().map { it.id })
            assertEquals(listOf(true, false, true), diary.document().map { it is DocumentBlock.Text })
            assertEquals("image-token", (diary.document()[1] as DocumentBlock.Picture).fileName)
            assertEquals("便签正文", repo.get("note")!!.body)
            assertNull(diary.encryptedPayload)
            assertTrue(db.records().blocks("diary").all { it.payload == null })
        } finally {
            db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun schemaOneMigratesThroughTwoToThree() = runBlocking {
        val name = "checklist-mig1-${UUID.randomUUID().toString().take(8)}.db"
        createLegacyDatabase(name, 1) { db ->
            db.execSQL("INSERT INTO RecordEntity(id,date,title,locked,createdAt,updatedAt,revision) VALUES('old',NULL,'旧标题',0,1,2,1)")
            db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId) VALUES('old',0,'t0','旧正文',NULL)")
            db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId) VALUES('old',1,'p0',NULL,'old-image')")
        }
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name)
            .addMigrations(JianjiDatabase.MIGRATION_1_2, JianjiDatabase.MIGRATION_2_3, JianjiDatabase.MIGRATION_3_4).build()
        try {
            val repo = RecordRepository(db) { File(context.cacheDir, it) }
            val record = repo.get("old")!!
            assertEquals("旧标题", record.title)
            assertEquals("旧正文", record.body)
            assertEquals(listOf("t0", "p0"), record.document().map { it.id })
            assertNull(record.encryptedPayload)
            assertNull(db.records().password())
            assertTrue(db.records().blocks("old").all { it.payload == null })
        } finally {
            db.close(); context.deleteDatabase(name)
        }
    }

    @Test fun checklistPayloadRoundTripsThroughBlockEntityAndCascadesOnDelete() = runBlocking {
        val name = "checklist-row-${UUID.randomUUID().toString().take(8)}.db"
        context.deleteDatabase(name)
        val db = Room.databaseBuilder(context, JianjiDatabase::class.java, name).build()
        val checklist = DocumentBlock.Checklist(
            id = "block-1",
            sourceText = "原始文字",
            groups = listOf(
                ChecklistGroup("group-1", "购物", listOf(
                    ChecklistItem("item-1", "牛奶", completed = false, note = "低脂"),
                    ChecklistItem("item-2", "面包", completed = true)
                )),
                ChecklistGroup("group-2", "工作", listOf(ChecklistItem("item-3", "写日报")))
            )
        )
        try {
            db.records().insert(RecordEntity("todo", null, "购物清单", false, 1, 2, 1))
            db.records().insertBlocks(listOf(BlockEntity("todo", 0, checklist.id, null, null, ChecklistCodec.encode(checklist))))
            val row = db.records().blocks("todo").single()
            assertNotNull(row.payload)
            val decoded = ChecklistCodec.decode(requireNotNull(row.payload), row.blockId)
            assertEquals(checklist, decoded)
            assertEquals(listOf("group-1", "group-2"), decoded.groups.map { it.id })
            assertEquals(listOf("item-1", "item-2"), decoded.groups[0].items.map { it.id })
            assertEquals(listOf(false, true), decoded.groups[0].items.map { it.completed })
            assertEquals("低脂", decoded.groups[0].items[0].note)
            db.records().delete("todo")
            assertTrue(db.records().records().isEmpty())
            assertTrue(db.records().blocks("todo").isEmpty())
        } finally {
            db.close(); context.deleteDatabase(name)
        }
    }
}
