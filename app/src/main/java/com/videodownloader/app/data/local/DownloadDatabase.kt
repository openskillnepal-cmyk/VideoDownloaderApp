package com.videodownloader.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.videodownloader.app.model.DownloadEntity
import com.videodownloader.app.model.DownloadStatus

class Converters {
    @TypeConverter
    fun toStatus(value: String): DownloadStatus = enumValueOf(value)

    @TypeConverter
    fun fromStatus(status: DownloadStatus): String = status.name
}

@Database(entities = [DownloadEntity::class], version = 2, exportSchema = false)
@TypeConverters(Converters::class)
abstract class DownloadDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao

    companion object {
        @Volatile
        private var INSTANCE: DownloadDatabase? = null

        fun getDatabase(context: Context): DownloadDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    DownloadDatabase::class.java,
                    "video_downloader_db"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
