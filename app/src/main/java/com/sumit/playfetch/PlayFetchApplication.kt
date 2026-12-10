package com.sumit.playfetch

import android.app.Application
import com.sumit.playfetch.data.downloader.YoutubeDlEngine
import com.sumit.playfetch.data.local.DownloadTaskDao
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class PlayFetchApplication : Application() {

    @Inject
    lateinit var youtubeDlEngine: YoutubeDlEngine

    @Inject
    lateinit var downloadTaskDao: DownloadTaskDao

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            runCatching {
                downloadTaskDao.markInterruptedRunningAsFailed(System.currentTimeMillis())
            }
            runCatching { youtubeDlEngine.ensureInitializedAndFresh() }
        }
    }
}
