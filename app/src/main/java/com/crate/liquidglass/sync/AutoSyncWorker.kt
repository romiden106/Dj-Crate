package com.crate.liquidglass.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.crate.liquidglass.data.CrateDbHelper
import com.crate.liquidglass.data.PrefsStore
import com.crate.liquidglass.network.CrateApiClient

class AutoSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val db = CrateDbHelper(applicationContext)
        val prefs = PrefsStore(applicationContext)

        // 1. Discover hosts on Wi-Fi if saved URLs are blank
        val winUrl = prefs.windowsUrl
        val macUrl = prefs.macUrl
        val winUp = CrateApiClient.pingHost(winUrl)
        val macUp = CrateApiClient.pingHost(macUrl)

        // 2. Always two-way sync Ideas Vault whenever either computer is online!
        if (winUp) CrateApiClient.syncIdeasTwoWay(winUrl, db)
        if (macUp) CrateApiClient.syncIdeasTwoWay(macUrl, db)

        // 3. If Manual Review Mode is OFF, automatically push pending queued links to online targets!
        if (!prefs.manualReviewMode) {
            val pending = db.getAllBeams().filter { it.status == "pending" }
            for (beam in pending) {
                var pushed = false
                if ((beam.target == "WINDOWS" || beam.target == "BOTH") && winUp) {
                    if (CrateApiClient.beamLink(winUrl, beam.url, beam.note, beam.action)) pushed = true
                }
                if ((beam.target == "MAC" || beam.target == "BOTH") && macUp) {
                    if (CrateApiClient.beamLink(macUrl, beam.url, beam.note, beam.action)) pushed = true
                }
                if (pushed) db.updateBeamStatus(beam.id, "sent")
            }
        }
        return Result.success()
    }
}
