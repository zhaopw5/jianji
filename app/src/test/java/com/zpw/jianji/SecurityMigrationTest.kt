package com.zpw.jianji

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.zpw.jianji.core.database.JianjiDatabase
import com.zpw.jianji.core.repository.RecordRepository
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class SecurityMigrationTest {
 @Test fun schemaOneMigratesWithoutLosingRecords() = runBlocking {
  val context = ApplicationProvider.getApplicationContext<Context>(); val name="security-migration.db"
  context.deleteDatabase(name)
  val schema = JSONObject(File("schemas/com.zpw.jianji.core.database.JianjiDatabase/1.json").readText()).getJSONObject("database")
  val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(object : SupportSQLiteOpenHelper.Callback(1) {
   override fun onCreate(db: SupportSQLiteDatabase) {
    val entities = schema.getJSONArray("entities")
    for(i in 0 until entities.length()) { val e=entities.getJSONObject(i); db.execSQL(e.getString("createSql").replace("$" + "{TABLE_NAME}",e.getString("tableName")))
     val indices=e.optJSONArray("indices") ?: org.json.JSONArray(); for(j in 0 until indices.length()) db.execSQL(indices.getJSONObject(j).getString("createSql").replace("$" + "{TABLE_NAME}",e.getString("tableName")))
    }
    db.execSQL("INSERT INTO RecordEntity(id,date,title,locked,createdAt,updatedAt,revision) VALUES('old',NULL,'旧标题',0,1,2,1)")
    db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId) VALUES('old',0,'text','旧正文',NULL)")
   }
   override fun onUpgrade(db:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int) {}
  }).build())
  helper.writableDatabase; helper.close()
  val db=Room.databaseBuilder(context,JianjiDatabase::class.java,name).addMigrations(JianjiDatabase.MIGRATION_1_2, JianjiDatabase.MIGRATION_2_3, JianjiDatabase.MIGRATION_3_4).build()
  try { val record=RecordRepository(db){context.getFileStreamPath(it)}.get("old")!!
   assertEquals("旧标题",record.title); assertEquals("旧正文",record.body); assertNull(record.encryptedPayload); assertNull(db.records().password())
  } finally { db.close();context.deleteDatabase(name) }
 }
 @Test fun schemaThreeMigratesPinnedTrashAndHintDefaults() = runBlocking {
  val context = ApplicationProvider.getApplicationContext<Context>(); val name="migration-3-4.db"
  context.deleteDatabase(name)
  val schema = JSONObject(File("schemas/com.zpw.jianji.core.database.JianjiDatabase/3.json").readText()).getJSONObject("database")
  val helper = FrameworkSQLiteOpenHelperFactory().create(SupportSQLiteOpenHelper.Configuration.builder(context).name(name).callback(object : SupportSQLiteOpenHelper.Callback(3) {
   override fun onCreate(db: SupportSQLiteDatabase) {
    val entities = schema.getJSONArray("entities")
    for(i in 0 until entities.length()) { val e=entities.getJSONObject(i); db.execSQL(e.getString("createSql").replace("$" + "{TABLE_NAME}",e.getString("tableName")))
     val indices=e.optJSONArray("indices") ?: org.json.JSONArray(); for(j in 0 until indices.length()) db.execSQL(indices.getJSONObject(j).getString("createSql").replace("$" + "{TABLE_NAME}",e.getString("tableName")))
    }
    db.execSQL("INSERT INTO RecordEntity(id,date,title,locked,createdAt,updatedAt,revision,encryptedPayload) VALUES('old',NULL,'旧标题',0,1,2,1,'legacy-encrypted-payload')")
    db.execSQL("INSERT INTO RecordEntity(id,date,title,locked,createdAt,updatedAt,revision,encryptedPayload) VALUES('locked',NULL,'',1,3,4,1,'legacy-ciphertext')")
    db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId,payload) VALUES('old',0,'text-1','旧正文',NULL,NULL)")
    db.execSQL("INSERT INTO BlockEntity(recordId,position,blockId,text,attachmentId,payload) VALUES('old',1,'picture-1',NULL,'00000000-0000-0000-0000-000000000001.png',NULL)")
    db.execSQL("INSERT INTO PasswordEntity(id,verifier) VALUES(1,'legacy-verifier')")
   }
   override fun onUpgrade(db:SupportSQLiteDatabase,oldVersion:Int,newVersion:Int) {}
  }).build())
  helper.writableDatabase; helper.close()
  val db = JianjiDatabase.open(context, name)
  try {
   assertEquals(4, db.openHelper.readableDatabase.version)
   val record = RecordRepository(db) { context.getFileStreamPath(it) }.get("old")!!
   assertEquals("旧标题", record.title)
   assertEquals("旧正文", record.body)
   assertEquals("00000000-0000-0000-0000-000000000001.png", record.document().filterIsInstance<com.zpw.jianji.prototype.DocumentBlock.Picture>().single().fileName)
   assertEquals("legacy-encrypted-payload", record.encryptedPayload)
   assertFalse(record.isPinned); assertNull(record.trashedAt)
   val locked = RecordRepository(db) { context.getFileStreamPath(it) }.get("locked")!!
   assertTrue(locked.locked)
   assertEquals("legacy-ciphertext", locked.encryptedPayload)
   assertEquals("", locked.title)
   val password=db.records().password()!!; assertEquals("legacy-verifier",password.verifier); assertNull(password.hint)
  } finally { db.close();context.deleteDatabase(name) }
 }
}
