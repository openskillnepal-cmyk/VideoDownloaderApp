package com.videodownloader.app.data.downloader

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.videodownloader.app.data.local.DownloadDao
import com.videodownloader.app.model.DownloadEntity
import com.videodownloader.app.model.DownloadStatus
import kotlinx.coroutines.*
import java.io.File

class AppDownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao
) {
    private val systemDownloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    init {
        startProgressTracker()
    }

    suspend fun startDownload(
        videoUrl: String,
        suggestedTitle: String,
        mimeType: String = "video/mp4"
    ): Long {
        val sanitizedTitle = sanitizeFilename(suggestedTitle)
        val fileExtension = getExtensionFromMimeOrUrl(videoUrl, mimeType)
        val fullFilename = if (sanitizedTitle.endsWith(fileExtension, ignoreCase = true)) {
            sanitizedTitle
        } else {
            "$sanitizedTitle.$fileExtension"
        }

        // Ensure target directory exists
        val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val downloadFolder = File(moviesDir, "VideoDownloader")
        if (!downloadFolder.exists()) {
            downloadFolder.mkdirs()
        }
        val targetFile = File(downloadFolder, fullFilename)

        val request = DownloadManager.Request(Uri.parse(videoUrl)).apply {
            setTitle(fullFilename)
            setDescription("Downloading video...")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)

            // Save to public Movies/VideoDownloader folder (Scoped Storage)
            setDestinationInExternalPublicDir(
                Environment.DIRECTORY_MOVIES,
                "VideoDownloader/$fullFilename"
            )
            setMimeType(mimeType)
        }

        val downloadId = systemDownloadManager.enqueue(request)

        val entity = DownloadEntity(
            downloadId = downloadId,
            url = videoUrl,
            title = fullFilename,
            filePath = targetFile.absolutePath, // Pre-record absolute path
            fileSize = 0,
            bytesDownloaded = 0,
            status = DownloadStatus.DOWNLOADING,
            mimeType = mimeType,
            createdAt = System.currentTimeMillis()
        )
        downloadDao.insert(entity)

        return downloadId
    }

    fun cancelDownload(downloadId: Long) {
        systemDownloadManager.remove(downloadId)
        coroutineScope.launch {
            val record = downloadDao.getDownloadBySystemId(downloadId)
            if (record != null) {
                downloadDao.update(record.copy(status = DownloadStatus.FAILED))
            }
        }
    }

    suspend fun deleteDownload(item: DownloadEntity) {
        if (item.downloadId > 0) {
            try {
                systemDownloadManager.remove(item.downloadId)
            } catch (_: Exception) {}
        }
        item.filePath?.let { path ->
            try {
                val file = File(path)
                if (file.exists()) file.delete()
            } catch (_: Exception) {}
        }
        downloadDao.delete(item)
    }

    /**
     * Resolves the best playable URI for ExoPlayer across Android 10+ Scoped Storage.
     */
    fun getPlayableUri(item: DownloadEntity): String {
        // 1. Try system DownloadManager content URI
        if (item.downloadId > 0) {
            try {
                val dmUri = systemDownloadManager.getUriForDownloadedFile(item.downloadId)
                if (dmUri != null) return dmUri.toString()
            } catch (_: Exception) {}
        }

        // 2. Check local file on storage
        item.filePath?.let { path ->
            if (path.startsWith("content://") || path.startsWith("http://") || path.startsWith("https://")) {
                return path
            }
            val file = File(path)
            if (file.exists()) {
                return Uri.fromFile(file).toString()
            }
        }

        // 3. Fallback to expected Movies/VideoDownloader path
        val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val candidate = File(moviesDir, "VideoDownloader/${item.title}")
        if (candidate.exists()) {
            return Uri.fromFile(candidate).toString()
        }

        // 4. Fallback to stream URL
        return item.filePath ?: item.url
    }

    private fun startProgressTracker() {
        coroutineScope.launch {
            while (isActive) {
                try {
                    checkActiveDownloads()
                } catch (_: Exception) {
                }
                delay(1000) // Poll every second for active downloads
            }
        }
    }

    private suspend fun checkActiveDownloads() {
        val query = DownloadManager.Query()
        val cursor = systemDownloadManager.query(query) ?: return

        cursor.use { c ->
            val idIdx = c.getColumnIndex(DownloadManager.COLUMN_ID)
            val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val bytesDownloadedIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val totalSizeIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val localUriIdx = c.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)

            while (c.moveToNext()) {
                val downloadId = c.getLong(idIdx)
                val status = c.getInt(statusIdx)
                val bytesDownloaded = c.getLong(bytesDownloadedIdx)
                val totalSize = c.getLong(totalSizeIdx)
                val localUri = c.getString(localUriIdx)

                val existing = downloadDao.getDownloadBySystemId(downloadId) ?: continue

                val newStatus = when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> DownloadStatus.COMPLETED
                    DownloadManager.STATUS_FAILED -> DownloadStatus.FAILED
                    DownloadManager.STATUS_PAUSED -> DownloadStatus.PAUSED
                    DownloadManager.STATUS_RUNNING -> DownloadStatus.DOWNLOADING
                    else -> DownloadStatus.PENDING
                }

                // Resolve path without stripping URI schemes
                val resolvedPath = when {
                    localUri != null -> localUri
                    else -> existing.filePath
                }

                downloadDao.update(
                    existing.copy(
                        status = newStatus,
                        bytesDownloaded = bytesDownloaded,
                        fileSize = if (totalSize > 0) totalSize else existing.fileSize,
                        filePath = resolvedPath
                    )
                )
            }
        }
    }

    private fun sanitizeFilename(name: String): String {
        return name.replace("[^a-zA-Z0-9._-]".toRegex(), "_").take(60)
            .ifBlank { "video_${System.currentTimeMillis()}" }
    }

    private fun getExtensionFromMimeOrUrl(url: String, mimeType: String): String {
        val cleanUrl = url.substringBefore("?").lowercase()
        return when {
            cleanUrl.endsWith(".mp4") -> "mp4"
            cleanUrl.endsWith(".webm") -> "webm"
            cleanUrl.endsWith(".mkv") -> "mkv"
            cleanUrl.endsWith(".m3u8") -> "m3u8"
            cleanUrl.endsWith(".mov") -> "mov"
            mimeType.contains("mp4") -> "mp4"
            mimeType.contains("webm") -> "webm"
            mimeType.contains("x-matroska") -> "mkv"
            else -> "mp4"
        }
    }
}
