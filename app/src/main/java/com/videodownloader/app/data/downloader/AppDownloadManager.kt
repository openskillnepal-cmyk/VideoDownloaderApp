package com.videodownloader.app.data.downloader

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Environment
import com.videodownloader.app.data.local.DownloadDao
import com.videodownloader.app.model.DownloadEntity
import com.videodownloader.app.model.DownloadStatus
import kotlinx.coroutines.*
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

class AppDownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao
) {
    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeJobs = ConcurrentHashMap<Long, Job>()

    /**
     * Starts a high-speed background video download using direct streaming with coroutines.
     * This avoids DownloadManager permission bottlenecks and never remains stuck in "PENDING".
     */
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

        val targetFile = getDestinationFile(fullFilename)

        // Create initial record in database
        val initialEntity = DownloadEntity(
            downloadId = System.currentTimeMillis(),
            url = videoUrl,
            title = fullFilename,
            filePath = targetFile.absolutePath,
            fileSize = 0,
            bytesDownloaded = 0,
            status = DownloadStatus.DOWNLOADING,
            mimeType = mimeType,
            createdAt = System.currentTimeMillis()
        )
        val entityId = downloadDao.insert(initialEntity)

        // Launch direct streaming downloader
        val downloadJob = coroutineScope.launch {
            streamVideoToFile(entityId, videoUrl, fullFilename, targetFile, mimeType)
        }
        activeJobs[entityId] = downloadJob

        return entityId
    }

    private suspend fun streamVideoToFile(
        entityId: Long,
        videoUrl: String,
        fullFilename: String,
        targetFile: File,
        mimeType: String
    ) {
        var connection: HttpURLConnection? = null
        try {
            connection = openConnectionWithRedirects(videoUrl)
            val responseCode = connection.responseCode

            if (responseCode in 200..299) {
                val contentLength = connection.contentLengthLong
                val inputStream = BufferedInputStream(connection.inputStream)
                val outputStream = FileOutputStream(targetFile)

                val buffer = ByteArray(32 * 1024) // 32 KB high-throughput buffer
                var bytesRead: Int
                var totalBytesRead = 0L
                var lastUpdate = System.currentTimeMillis()

                // Update total size if provided by server
                val record = downloadDao.getDownloadById(entityId)
                if (record != null) {
                    downloadDao.update(
                        record.copy(
                            fileSize = if (contentLength > 0) contentLength else 0L,
                            status = DownloadStatus.DOWNLOADING
                        )
                    )
                }

                while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                    if (!coroutineScope.isActive) {
                        outputStream.close()
                        inputStream.close()
                        return
                    }

                    outputStream.write(buffer, 0, bytesRead)
                    totalBytesRead += bytesRead

                    val now = System.currentTimeMillis()
                    if (now - lastUpdate > 500) { // Smooth UI progress update every 500ms
                        lastUpdate = now
                        val current = downloadDao.getDownloadById(entityId)
                        if (current != null) {
                            downloadDao.update(
                                current.copy(
                                    bytesDownloaded = totalBytesRead,
                                    fileSize = if (contentLength > 0) contentLength else totalBytesRead,
                                    status = DownloadStatus.DOWNLOADING
                                )
                            )
                        }
                    }
                }

                outputStream.flush()
                outputStream.close()
                inputStream.close()

                // Trigger MediaScanner so video appears in Gallery & VLC instantly
                try {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(targetFile.absolutePath),
                        arrayOf(mimeType),
                        null
                    )
                } catch (_: Exception) {}

                // Mark as completed
                val completedRecord = downloadDao.getDownloadById(entityId)
                if (completedRecord != null) {
                    downloadDao.update(
                        completedRecord.copy(
                            bytesDownloaded = totalBytesRead,
                            fileSize = totalBytesRead,
                            status = DownloadStatus.COMPLETED,
                            filePath = targetFile.absolutePath
                        )
                    )
                }
            } else {
                val failedRecord = downloadDao.getDownloadById(entityId)
                if (failedRecord != null) {
                    downloadDao.update(failedRecord.copy(status = DownloadStatus.FAILED))
                }
            }
        } catch (e: Exception) {
            val failedRecord = downloadDao.getDownloadById(entityId)
            if (failedRecord != null) {
                downloadDao.update(failedRecord.copy(status = DownloadStatus.FAILED))
            }
        } finally {
            connection?.disconnect()
            activeJobs.remove(entityId)
        }
    }

    private fun openConnectionWithRedirects(initialUrl: String): HttpURLConnection {
        var url = initialUrl
        var redirects = 0
        while (redirects < 5) {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 15000
            connection.readTimeout = 30000
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
            )
            connection.setRequestProperty("Accept", "*/*")
            connection.setRequestProperty("Connection", "keep-alive")

            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_MOVED_PERM ||
                status == HttpURLConnection.HTTP_MOVED_TEMP ||
                status == HttpURLConnection.HTTP_SEE_OTHER ||
                status == 307 || status == 308
            ) {
                val newUrl = connection.getHeaderField("Location")
                if (!newUrl.isNullOrBlank()) {
                    connection.disconnect()
                    url = if (newUrl.startsWith("http")) newUrl else URL(URL(url), newUrl).toString()
                    redirects++
                    continue
                }
            }
            return connection
        }
        throw IOException("Too many redirects: $initialUrl")
    }

    fun cancelDownload(downloadId: Long) {
        activeJobs[downloadId]?.cancel()
        activeJobs.remove(downloadId)
        coroutineScope.launch {
            val record = downloadDao.getDownloadById(downloadId)
                ?: downloadDao.getDownloadBySystemId(downloadId)
            if (record != null) {
                downloadDao.update(record.copy(status = DownloadStatus.FAILED))
            }
        }
    }

    suspend fun deleteDownload(item: DownloadEntity) {
        activeJobs[item.id]?.cancel()
        activeJobs.remove(item.id)
        item.filePath?.let { path ->
            try {
                val file = File(path)
                if (file.exists()) file.delete()
            } catch (_: Exception) {}
        }
        downloadDao.delete(item)
    }

    fun getPlayableUri(item: DownloadEntity): String {
        // 1. Direct verified file path
        item.filePath?.let { path ->
            if (path.startsWith("content://") || path.startsWith("http://") || path.startsWith("https://")) {
                return path
            }
            val file = File(path)
            if (file.exists() && file.length() > 0) {
                return Uri.fromFile(file).toString()
            }
        }

        // 2. Check standard public storage directories
        val candidateMovies = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
            "VideoDownloader/${item.title}"
        )
        if (candidateMovies.exists() && candidateMovies.length() > 0) {
            return Uri.fromFile(candidateMovies).toString()
        }

        val candidateDownloads = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "VideoDownloader/${item.title}"
        )
        if (candidateDownloads.exists() && candidateDownloads.length() > 0) {
            return Uri.fromFile(candidateDownloads).toString()
        }

        // 3. Fallback to stream URL
        return item.url
    }

    private fun getDestinationFile(filename: String): File {
        // Priority 1: Movies/VideoDownloader
        val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val moviesAppDir = File(moviesDir, "VideoDownloader")
        if (moviesAppDir.exists() || moviesAppDir.mkdirs()) {
            return File(moviesAppDir, filename)
        }

        // Priority 2: Download/VideoDownloader
        val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val downloadAppDir = File(downloadDir, "VideoDownloader")
        if (downloadAppDir.exists() || downloadAppDir.mkdirs()) {
            return File(downloadAppDir, filename)
        }

        // Priority 3: App-specific external files (100% permission-free guarantee)
        val fallbackDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        return File(fallbackDir, filename)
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
