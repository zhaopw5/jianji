package com.zpw.jianji.core.database

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(indices = [Index(value = ["date"], unique = true)])
data class RecordEntity(@PrimaryKey val id: String, val date: String?, val title: String, val locked: Boolean, val createdAt: Long, val updatedAt: Long, val revision: Long)

@Entity(primaryKeys = ["recordId", "position"], foreignKeys = [ForeignKey(entity = RecordEntity::class, parentColumns = ["id"], childColumns = ["recordId"], onDelete = ForeignKey.CASCADE)], indices = [Index(value = ["recordId", "blockId"], unique = true)])
data class BlockEntity(val recordId: String, val position: Int, val blockId: String, val text: String?, val attachmentId: String?)

@Entity
data class AttachmentEntity(@PrimaryKey val fileName: String, val width: Int, val height: Int, val bytes: Long, val sha256: String, val mimeType: String, val state: String = "READY")

@Dao
interface RecordDao {
    @Query("SELECT * FROM RecordEntity ORDER BY createdAt DESC, id") suspend fun records(): List<RecordEntity>
    @Query("SELECT * FROM RecordEntity ORDER BY createdAt DESC, id") fun observeRecords(): Flow<List<RecordEntity>>
    @Query("SELECT * FROM BlockEntity WHERE recordId = :id ORDER BY position") suspend fun blocks(id: String): List<BlockEntity>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insert(record: RecordEntity)
    @Update suspend fun update(record: RecordEntity)
    @Insert suspend fun insertBlocks(blocks: List<BlockEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun attachment(attachment: AttachmentEntity)
    @Query("DELETE FROM BlockEntity WHERE recordId = :id") suspend fun clearBlocks(id: String)
    @Query("DELETE FROM RecordEntity WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT DISTINCT attachmentId FROM BlockEntity WHERE attachmentId IS NOT NULL") suspend fun referenced(): List<String>
}

@Database(entities = [RecordEntity::class, BlockEntity::class, AttachmentEntity::class], version = 1, exportSchema = true)
abstract class JianjiDatabase : RoomDatabase() { abstract fun records(): RecordDao }
