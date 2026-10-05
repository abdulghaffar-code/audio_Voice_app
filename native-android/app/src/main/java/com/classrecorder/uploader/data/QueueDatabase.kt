package com.classrecorder.uploader.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest

object QueueStatus {
    const val PENDING = "PENDING"
    const val UPLOADING = "UPLOADING"
    const val UPLOADED = "UPLOADED"
    const val FAILED = "FAILED"
}

fun fingerprint(uri: String, size: Long, modified: Long): String =
    MessageDigest.getInstance("SHA-256").digest("$uri\n$size\n$modified".toByteArray())
        .joinToString("") { "%02x".format(it) }

@Entity(tableName = "uploads")
data class UploadRecord(
    @PrimaryKey val id: String,
    val sourceUri: String,
    val name: String,
    val size: Long,
    val modified: Long,
    val localPath: String,
    val mimeType: String,
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = QueueStatus.PENDING,
    val uploadedBytes: Long = 0,
    val driveId: String? = null,
    val sessionUri: String? = null,
    val ownerEmail: String? = null,
    val folderId: String? = null,
    val error: String? = null,
    val completedAt: Long? = null,
)

@Entity(tableName = "observed")
data class ObservedFile(@PrimaryKey val uri: String, val size: Long, val modified: Long, val stableSince: Long)

@Dao
interface QueueDao {
    @Query("SELECT * FROM uploads ORDER BY createdAt DESC") fun observe(): Flow<List<UploadRecord>>
    @Query("SELECT * FROM uploads WHERE id = :id") suspend fun get(id: String): UploadRecord?
    @Query("SELECT * FROM uploads WHERE status IN ('PENDING', 'UPLOADING')") suspend fun active(): List<UploadRecord>
    @Query("SELECT * FROM uploads WHERE status != 'UPLOADED'") suspend fun unfinished(): List<UploadRecord>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(record: UploadRecord): Long
    @Update suspend fun update(record: UploadRecord)
    @Query("UPDATE uploads SET status = 'PENDING', error = NULL WHERE id = :id AND status = 'FAILED'") suspend fun retry(id: String)
    @Query("SELECT * FROM observed WHERE uri = :uri") suspend fun observed(uri: String): ObservedFile?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun observeFile(file: ObservedFile)
}

@Database(entities = [UploadRecord::class, ObservedFile::class], version = 1, exportSchema = true)
abstract class QueueDatabase : RoomDatabase() { abstract fun queue(): QueueDao }
