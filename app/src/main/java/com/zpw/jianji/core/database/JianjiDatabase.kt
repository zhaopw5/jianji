package com.zpw.jianji.core.database

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(indices = [Index(value = ["date"], unique = true)])
data class RecordEntity(@PrimaryKey val id: String, val date: String?, val title: String, val locked: Boolean, val createdAt: Long, val updatedAt: Long, val revision: Long, @ColumnInfo(defaultValue = "NULL") val encryptedPayload: String? = null, @ColumnInfo(defaultValue = "0") val isPinned: Boolean = false, @ColumnInfo(defaultValue = "NULL") val trashedAt: Long? = null)

@Entity(primaryKeys = ["recordId", "position"], foreignKeys = [ForeignKey(entity = RecordEntity::class, parentColumns = ["id"], childColumns = ["recordId"], onDelete = ForeignKey.CASCADE)], indices = [Index(value = ["recordId", "blockId"], unique = true)])
data class BlockEntity(val recordId: String, val position: Int, val blockId: String, val text: String?, val attachmentId: String?, val payload: String? = null)

@Entity
data class AttachmentEntity(@PrimaryKey val fileName: String, val width: Int, val height: Int, val bytes: Long, val sha256: String, val mimeType: String, val state: String = "READY")

@Dao
interface RecordDao {
    @Query("SELECT * FROM PasswordEntity WHERE id=1") suspend fun password(): PasswordEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun setPassword(value: PasswordEntity)
    @Query("SELECT * FROM RecordEntity ORDER BY createdAt DESC, id") suspend fun records(): List<RecordEntity>
    @Query("SELECT * FROM RecordEntity ORDER BY createdAt DESC, id") fun observeRecords(): Flow<List<RecordEntity>>
    @Query("SELECT * FROM BlockEntity WHERE recordId = :id ORDER BY position") suspend fun blocks(id: String): List<BlockEntity>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(record: RecordEntity)
    @Update suspend fun update(record: RecordEntity)
    @Insert suspend fun insertBlocks(blocks: List<BlockEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun attachment(attachment: AttachmentEntity)
    @Query("DELETE FROM BlockEntity WHERE recordId = :id") suspend fun clearBlocks(id: String)
    @Query("DELETE FROM AttachmentEntity WHERE fileName NOT IN (SELECT attachmentId FROM BlockEntity WHERE attachmentId IS NOT NULL)") suspend fun clearUnusedAttachmentMetadata()
    @Query("DELETE FROM RecordEntity WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT DISTINCT attachmentId FROM BlockEntity WHERE attachmentId IS NOT NULL") suspend fun referenced(): List<String>
}

@Entity
data class PasswordEntity(@PrimaryKey val id: Int = 1, val verifier: String, val hint: String? = null)

@Database(entities = [RecordEntity::class, BlockEntity::class, AttachmentEntity::class, PasswordEntity::class], version = 4, exportSchema = true)
abstract class JianjiDatabase : RoomDatabase() { abstract fun records(): RecordDao
    companion object {
        const val NAME = "jianji-records.db"

        /** Single production entry point; every schema migration must be registered here. */
        fun open(context: Context, name: String = NAME): JianjiDatabase =
            Room.databaseBuilder(context.applicationContext, JianjiDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("PRAGMA synchronous=FULL")
                        db.query("PRAGMA secure_delete=ON").use {
                            check(it.moveToFirst() && it.getInt(0) == 1)
                        }
                    }
                })
                .build()

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE RecordEntity ADD COLUMN encryptedPayload TEXT DEFAULT NULL")
                db.execSQL("CREATE TABLE IF NOT EXISTS PasswordEntity (id INTEGER NOT NULL, verifier TEXT NOT NULL, PRIMARY KEY(id))")
            }
        }
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                // Nullable on purpose: existing Text/Picture rows keep NULL and retain their old meaning.
                db.execSQL("ALTER TABLE BlockEntity ADD COLUMN payload TEXT")
            }
        }
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE RecordEntity ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE RecordEntity ADD COLUMN trashedAt INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE PasswordEntity ADD COLUMN hint TEXT DEFAULT NULL")
            }
        }
    }
}
