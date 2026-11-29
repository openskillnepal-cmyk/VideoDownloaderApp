package com.videodownloader.app.data.local

import androidx.room.*
import com.videodownloader.app.model.DownloadEntity
import com.videodownloader.app.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun getAllDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getDownloadById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE downloadId = :downloadId")
    suspend fun getDownloadBySystemId(downloadId: Long): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(download: DownloadEntity): Long

    @Update
    suspend fun update(download: DownloadEntity)

    @Query("UPDATE downloads SET status = :status, bytesDownloaded = :bytesDownloaded, filePath = :filePath WHERE downloadId = :downloadId")
    suspend fun updateStatus(downloadId: Long, status: DownloadStatus, bytesDownloaded: Long, filePath: String?)

    @Delete
    suspend fun delete(download: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)
}
