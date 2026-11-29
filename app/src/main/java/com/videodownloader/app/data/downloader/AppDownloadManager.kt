package com.videodownloader.app.data.downloader

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import com.videodownloader.app.data.local.DownloadDao
import com.videodownloader.app.model.DownloadEntity
import com.videodownloader.app.model.DownloadStatus
import kotlinx.coroutines.*
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class AppDownloadManager(
    private val context: Context,
    private val downloadDao: DownloadDao
) {
    private val coroutineScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val activeJobs = ConcurrentHashMap<Long, Job>()

    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val CHANNEL_ID = "video_downloads_channel"

    init {
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Video Downloads",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows progress of active video downloads"
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(channel)
        }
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

        val initialEntity = DownloadEntity(
            downloadId = System.currentTimeMillis(),
            url = videoUrl,
            title = fullFilename,
            filePath = null,
            fileSize = 0,
            bytesDownloaded = 0,
            status = DownloadStatus.DOWNLOADING,
            mimeType = mimeType,
            errorMessage = null,
            createdAt = System.currentTimeMillis()
        )
        val entityId = downloadDao.insert(initialEntity)

        val downloadJob = coroutineScope.launch {
            streamVideo(entityId, videoUrl, fullFilename, mimeType)
        }
        activeJobs[entityId] = downloadJob

        return entityId
    }

    suspend fun retryDownload(item: DownloadEntity) {
        val updated = item.copy(
            status = DownloadStatus.DOWNLOADING,
            errorMessage = null,
            bytesDownloaded = 0
        )
        downloadDao.update(updated)

        val downloadJob = coroutineScope.launch {
            streamVideo(item.id, item.url, item.title, item.mimeType)
        }
        activeJobs[item.id] = downloadJob
    }

    private suspend fun streamVideo(
        entityId: Long,
        videoUrl: String,
        fullFilename: String,
        mimeType: String
    ) {
        var connection: HttpURLConnection? = null
        var outputStream: OutputStream? = null
        var targetUriString: String? = null
        var isMediaStore = false
        val notificationId = (entityId % 100000).toInt()

        try {
            updateNotification(notificationId, fullFilename, 0, 0, false)

            connection = openConnectionWithRedirects(videoUrl)
            val responseCode = connection.responseCode

            if (responseCode !in 200..299) {
                val errorMsg = "HTTP $responseCode: ${connection.responseMessage}"
                cancelNotification(notificationId)
                failDownload(entityId, errorMsg)
                return
            }

            val contentType = connection.contentType ?: ""
            if (contentType.contains("text/html", ignoreCase = true)) {
                cancelNotification(notificationId)
                failDownload(
                    entityId,
                    "Link is a web page, not a direct video stream. Use the in-app Browser tab to play and detect videos."
                )
                return
            }

            val contentLength = connection.contentLengthLong

            val streamPair = openOutputStreamForVideo(fullFilename, mimeType)
            outputStream = streamPair.first
            targetUriString = streamPair.second
            isMediaStore = targetUriString.startsWith("content://")

            val inputStream = BufferedInputStream(connection.inputStream)
            val buffer = ByteArray(32 * 1024) // 32 KB high-throughput buffer
            var bytesRead: Int
            var totalBytesRead = 0L
            var lastUpdate = System.currentTimeMillis()

            val initialRecord = downloadDao.getDownloadById(entityId)
            if (initialRecord != null) {
                downloadDao.update(
                    initialRecord.copy(
                        fileSize = if (contentLength > 0) contentLength else 0L,
                        filePath = targetUriString,
                        status = DownloadStatus.DOWNLOADING
                    )
                )
            }

            while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                if (!coroutineScope.isActive) {
                    inputStream.close()
                    outputStream.close()
                    cancelNotification(notificationId)
                    return
                }

                outputStream.write(buffer, 0, bytesRead)
                totalBytesRead += bytesRead

                val now = System.currentTimeMillis()
                if (now - lastUpdate > 500) {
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
                    updateNotification(notificationId, fullFilename, totalBytesRead, contentLength, false)
                }
            }

            outputStream.flush()
            outputStream.close()
            inputStream.close()

            // Clear MediaStore IS_PENDING on Android 10+ so gallery indexes it
            if (isMediaStore && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    val mediaUri = Uri.parse(targetUriString)
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    context.contentResolver.update(mediaUri, values, null, null)
                } catch (_: Exception) {}
            } else if (!isMediaStore && targetUriString != null) {
                try {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(targetUriString),
                        arrayOf(mimeType),
                        null
                    )
                } catch (_: Exception) {}
            }

            val completedRecord = downloadDao.getDownloadById(entityId)
            if (completedRecord != null) {
                downloadDao.update(
                    completedRecord.copy(
                        bytesDownloaded = totalBytesRead,
                        fileSize = totalBytesRead,
                        status = DownloadStatus.COMPLETED,
                        filePath = targetUriString,
                        errorMessage = null
                    )
                )
            }

            completeNotification(notificationId, fullFilename)
        } catch (e: Exception) {
            cancelNotification(notificationId)
            failDownload(entityId, e.localizedMessage ?: e.javaClass.simpleName)
        } finally {
            try { outputStream?.close() } catch (_: Exception) {}
            connection?.disconnect()
            activeJobs.remove(entityId)
        }
    }

    private fun updateNotification(id: Int, title: String, bytes: Long, total: Long, isIndeterminate: Boolean) {
        try {
            val progress = if (total > 0) ((bytes.toFloat() / total) * 100).toInt() else 0
            val subText = if (total > 0) "${formatBytes(bytes)} / ${formatBytes(total)}" else formatBytes(bytes)

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(subText)
                .setProgress(100, progress, isIndeterminate || total <= 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)

            notificationManager.notify(id, builder.build())
        } catch (_: Exception) {}
    }

    private fun completeNotification(id: Int, title: String) {
        try {
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("Download Complete")
                .setContentText(title)
                .setOngoing(false)
                .setAutoCancel(true)

            notificationManager.notify(id, builder.build())
        } catch (_: Exception) {}
    }

    private fun cancelNotification(id: Int) {
        try {
            notificationManager.cancel(id)
        } catch (_: Exception) {}
    }

    private suspend fun failDownload(entityId: Long, reason: String) {
        val record = downloadDao.getDownloadById(entityId)
        if (record != null) {
            downloadDao.update(
                record.copy(
                    status = DownloadStatus.FAILED,
                    errorMessage = reason
                )
            )
        }
    }

    private fun openOutputStreamForVideo(filename: String, mimeType: String): Pair<OutputStream, String> {
        // Strategy 1: MediaStore (Android 10+ Scoped Storage standard, no permissions needed)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val resolver = context.contentResolver
                val contentValues = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/VideoDownloader")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, contentValues)
                if (uri != null) {
                    val os = resolver.openOutputStream(uri)
                    if (os != null) {
                        return Pair(os, uri.toString())
                    }
                }
            } catch (_: Exception) {}
        }

        // Strategy 2: App-specific external storage (100% permission-free on all Android versions)
        val extMoviesDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
            ?: context.filesDir
        val appFolder = File(extMoviesDir, "VideoDownloader")
        if (!appFolder.exists()) appFolder.mkdirs()
        val targetFile = File(appFolder, filename)
        return Pair(FileOutputStream(targetFile), targetFile.absolutePath)
    }

    private fun openConnectionWithRedirects(initialUrl: String): HttpURLConnection {
        var url = if (initialUrl.contains("/videoplayback?")) {
            initialUrl.replace("&range=\\d+-\\d+".toRegex(), "").replace("range=\\d+-\\d+&".toRegex(), "")
        } else initialUrl.trim()

        var redirects = 0
        while (redirects < 5) {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 20000
            connection.readTimeout = 30000
            connection.setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
            )
            connection.setRequestProperty("Accept", "*/*")
            connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
            connection.setRequestProperty("Connection", "keep-alive")
            connection.setRequestProperty("Sec-Fetch-Mode", "no-cors")

            // Attach session cookies from in-app WebView (fixes Facebook, Instagram, etc.)
            try {
                val cookieManager = android.webkit.CookieManager.getInstance()
                val cookies = cookieManager.getCookie(url)
                if (!cookies.isNullOrBlank()) {
                    connection.setRequestProperty("Cookie", cookies)
                }
            } catch (_: Exception) {}

            // Set appropriate Referer (Critical for Facebook & YouTube CDN authorization)
            val referer = when {
                url.contains("facebook.com") || url.contains("fbcdn.net") -> "https://www.facebook.com/"
                url.contains("youtube.com") || url.contains("googlevideo.com") -> "https://www.youtube.com/"
                url.contains("instagram.com") || url.contains("cdninstagram.com") -> "https://www.instagram.com/"
                url.contains("tiktok.com") -> "https://www.tiktok.com/"
                else -> url
            }
            connection.setRequestProperty("Referer", referer)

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
        cancelNotification((downloadId % 100000).toInt())
        coroutineScope.launch {
            val record = downloadDao.getDownloadById(downloadId)
            if (record != null) {
                downloadDao.update(record.copy(status = DownloadStatus.FAILED, errorMessage = "Cancelled by user"))
            }
        }
    }

    suspend fun deleteDownload(item: DownloadEntity) {
        activeJobs[item.id]?.cancel()
        activeJobs.remove(item.id)
        cancelNotification((item.id % 100000).toInt())
        item.filePath?.let { path ->
            try {
                if (path.startsWith("content://")) {
                    context.contentResolver.delete(Uri.parse(path), null, null)
                } else {
                    val file = File(path)
                    if (file.exists()) file.delete()
                }
            } catch (_: Exception) {}
        }
        downloadDao.delete(item)
    }

    fun getPlayableUri(item: DownloadEntity): String {
        item.filePath?.let { path ->
            if (path.startsWith("content://") || path.startsWith("http://") || path.startsWith("https://")) {
                return path
            }
            val file = File(path)
            if (file.exists() && file.length() > 0) {
                return Uri.fromFile(file).toString()
            }
        }
        return item.url
    }

    private fun sanitizeFilename(name: String): String {
        return name.replace("[^a-zA-Z0-9._-]".toRegex(), "_").take(60)
            .ifBlank { "video_${System.currentTimeMillis()}" }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        var size = bytes.toDouble()
        var unitIndex = 0
        while (size >= 1024 && unitIndex < units.size - 1) {
            size /= 1024
            unitIndex++
        }
        return String.format(Locale.getDefault(), "%.1f %s", size, units[unitIndex])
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
