package com.sumit.playfetch.di

import android.content.Context
import androidx.room.Room
import com.sumit.playfetch.data.local.DownloadTaskDao
import com.sumit.playfetch.data.local.PlayFetchDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PlayFetchDatabase =
        Room.databaseBuilder(
            context,
            PlayFetchDatabase::class.java,
            "playfetch.db"
        ).fallbackToDestructiveMigration().build()

    @Provides
    fun provideDownloadTaskDao(db: PlayFetchDatabase): DownloadTaskDao =
        db.downloadTaskDao()
}
