package com.crate.liquidglass

import android.app.Application
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.crate.liquidglass.sync.AutoSyncWorker
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class CrateApp : Application() {
    companion object {
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val ytDlpReady = MutableStateFlow(false)
        val ytDlpStatus = MutableStateFlow("Initializing yt-dlp...")
    }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            try {
                YoutubeDL.getInstance().init(this@CrateApp)
                FFmpeg.getInstance().init(this@CrateApp)
                ytDlpReady.value = true
                ytDlpStatus.value = "Updating yt-dlp..."
                try {
                    val status = YoutubeDL.getInstance().updateYoutubeDL(
                        this@CrateApp,
                        YoutubeDL.UpdateChannel.NIGHTLY
                    )
                    ytDlpStatus.value = "yt-dlp ready ($status)"
                } catch (e: Exception) {
                    Log.w("CRATE", "yt-dlp update skipped: ${e.message}")
                    ytDlpStatus.value = "yt-dlp ready"
                }
            } catch (e: Exception) {
                Log.e("CRATE", "yt-dlp init error: ${e.message}")
                ytDlpStatus.value = "yt-dlp init failed"
            }
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val syncWork = PeriodicWorkRequestBuilder<AutoSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "crate_auto_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            syncWork
        )
    }
}
