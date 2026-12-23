package com.crate.liquidglass.download

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import com.crate.liquidglass.data.CrateDbHelper
import com.crate.liquidglass.data.DownloadFormat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object PhoneDownloader {
    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    /**
     * Resolves Spotify track links via Spotify's public oEmbed API into a clean "Artist - Title" query,
     * so yt-dlp grabs the highest-quality official audio automatically!
     */
    private fun resolveSpotifyQuery(url: String): Pair<String, String> {
        return try {
            val encoded = URLEncoder.encode(url, "UTF-8")
            val req = Request.Builder().url("https://open.spotify.com/oembed?url=$encoded").get().build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return Pair("ytsearch1:$url", url)
                val obj = JSONObject(resp.body?.string() ?: "{}")
                val title = obj.optString("title", "").trim()
                val author = obj.optString("author_name", "").trim()
                val display = if (author.isNotBlank() && !title.contains(author, ignoreCase = true)) {
                    "$author - $title"
                } else title.ifBlank { url }
                Pair("ytsearch1:$display official audio", display)
            }
        } catch (_: Exception) {
            Pair("ytsearch1:$url", url)
        }
    }

    suspend fun downloadToPhone(
        context: Context,
        db: CrateDbHelper,
        rawInput: String,
        fmt: DownloadFormat,
        onProgress: () -> Unit
    ) = withContext(Dispatchers.IO) {
        val input = rawInput.trim()
        val (targetQuery, initialTitle) = when {
            input.contains("spotify.com", ignoreCase = true) -> resolveSpotifyQuery(input)
            input.startsWith("http://") || input.startsWith("https://") -> Pair(input, input)
            else -> Pair("ytsearch1:$input official audio", input)
        }

        val dlId = db.addLocalDownload(initialTitle, input, fmt.label)
        onProgress()

        val baseDir = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            if (fmt == DownloadFormat.MP4_VIDEO) "CRATE/Reels" else "CRATE/Music"
        )
        baseDir.mkdirs()

        try {
            val beforeFiles = baseDir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
            val req = YoutubeDLRequest(targetQuery)
            req.addOption("-o", "${baseDir.absolutePath}/%(title).110s.%(ext)s")
            req.addOption("--no-playlist")
            req.addOption("--add-metadata")

            when (fmt) {
                DownloadFormat.MP3_320 -> {
                    req.addOption("-f", "bestaudio/best")
                    req.addOption("-x")
                    req.addOption("--audio-format", "mp3")
                    req.addOption("--audio-quality", "0")
                }
                DownloadFormat.M4A_BEST -> {
                    req.addOption("-f", "bestaudio/best")
                    req.addOption("-x")
                    req.addOption("--audio-format", "m4a")
                    req.addOption("--audio-quality", "0")
                }
                DownloadFormat.FLAC -> {
                    req.addOption("-f", "bestaudio/best")
                    req.addOption("-x")
                    req.addOption("--audio-format", "flac")
                }
                DownloadFormat.WAV -> {
                    req.addOption("-f", "bestaudio/best")
                    req.addOption("-x")
                    req.addOption("--audio-format", "wav")
                }
                DownloadFormat.OPUS -> {
                    req.addOption("-f", "bestaudio/best")
                    req.addOption("-x")
                    req.addOption("--audio-format", "opus")
                    req.addOption("--audio-quality", "0")
                }
                DownloadFormat.MP4_VIDEO -> {
                    req.addOption("-f", "bestvideo[ext=mp4]+bestaudio[ext=m4a]/best[ext=mp4]/best")
                    req.addOption("--merge-output-format", "mp4")
                }
            }

            YoutubeDL.getInstance().execute(req) { progress, _, _ ->
                val pct = progress.toInt().coerceIn(0, 99)
                db.updateLocalDownload(dlId, progress = pct)
                onProgress()
            }

            val newFile = baseDir.listFiles()
                ?.filter { it.name !in beforeFiles && it.isFile }
                ?.maxByOrNull { it.lastModified() }

            if (newFile != null) {
                MediaScannerConnection.scanFile(context, arrayOf(newFile.absolutePath), null, null)
                db.updateLocalDownload(
                    dlId,
                    title = newFile.name,
                    progress = 100,
                    status = "completed",
                    filePath = newFile.absolutePath
                )
            } else {
                db.updateLocalDownload(dlId, progress = 100, status = "completed")
            }
        } catch (e: Exception) {
            db.updateLocalDownload(
                dlId,
                status = "failed",
                errorMsg = (e.message ?: "Download failed").take(220)
            )
        }
        onProgress()
    }
}
