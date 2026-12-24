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

        var winUrl = prefs.windowsUrl
        var macUrl = prefs.macUrl
        var winUp = CrateApiClient.pingHost(winUrl)
        var macUp = CrateApiClient.pingHost(macUrl)

        if (!winUp || !macUp) {
            val found = CrateApiClient.autoDiscoverHosts()
            if (!winUp && found["windows"] != null) {
                winUrl = found["windows"]!!
                prefs.windowsUrl = winUrl
                winUp = true
            }
            if (!macUp && found["mac"] != null) {
                macUrl = found["mac"]!!
                prefs.macUrl = macUrl
                macUp = true
            }
        }

        if (winUp) CrateApiClient.syncIdeasTwoWay(winUrl, db)
        if (macUp) CrateApiClient.syncIdeasTwoWay(macUrl, db)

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
