package com.sumit.playfetch.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [DownloadTaskEntity::class],
    version = 1,
    exportSchema = false
)
abstract class PlayFetchDatabase : RoomDatabase() {
    abstract fun downloadTaskDao(): DownloadTaskDao
}
