package com.videodownloader.app.model

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class DownloadStatus {
    PENDING,
    DOWNLOADING,
    COMPLETED,
    FAILED,
    PAUSED
}

data class DetectedVideo(
    val id: String,
    val url: String,
    val title: String,
    val mimeType: String = "video/mp4",
    val quality: String = "HD",
    val sizeBytes: Long = 0,
    val isPlaying: Boolean = false,
    val detectedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val downloadId: Long = -1,
    val url: String,
    val title: String,
    val filePath: String? = null,
    val fileSize: Long = 0,
    val bytesDownloaded: Long = 0,
    val status: DownloadStatus = DownloadStatus.PENDING,
    val mimeType: String = "video/mp4",
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)
