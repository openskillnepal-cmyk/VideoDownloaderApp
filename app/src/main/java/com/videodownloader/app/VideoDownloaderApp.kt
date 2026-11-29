package com.videodownloader.app

import android.app.Application
import com.videodownloader.app.data.local.DownloadDatabase
import com.videodownloader.app.data.downloader.AppDownloadManager

class VideoDownloaderApp : Application() {

    lateinit var database: DownloadDatabase
        private set

    lateinit var downloadManager: AppDownloadManager
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        database = DownloadDatabase.getDatabase(this)
        downloadManager = AppDownloadManager(this, database.downloadDao())
    }

    companion object {
        lateinit var instance: VideoDownloaderApp
            private set
    }
}
