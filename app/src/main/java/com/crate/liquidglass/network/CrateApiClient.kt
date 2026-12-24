package com.crate.liquidglass.network

import com.crate.liquidglass.data.BeamAction
import com.crate.liquidglass.data.CrateDbHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

object CrateApiClient {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(2200, TimeUnit.MILLISECONDS)
        .readTimeout(6000, TimeUnit.MILLISECONDS)
        .writeTimeout(6000, TimeUnit.MILLISECONDS)
        .build()

    private val fastProbeClient = OkHttpClient.Builder()
        .connectTimeout(320, TimeUnit.MILLISECONDS)
        .readTimeout(450, TimeUnit.MILLISECONDS)
        .build()

    private val proxyDownloadClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    suspend fun pingHost(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext false
        try {
            val req = Request.Builder().url("$baseUrl/api/health").get().build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun beamLink(baseUrl: String, url: String, note: String, action: String): Boolean = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext false
        try {
            val (endpoint, payload) = when (action) {
                BeamAction.SCAN_FAST.name -> "/api/scans" to JSONObject().apply {
                    put("url", url); put("mode", "fast")
                }
                BeamAction.SCAN_DEEP.name -> "/api/scans" to JSONObject().apply {
                    put("url", url); put("mode", "deep")
                }
                BeamAction.ARCHIVE_REEL.name -> "/api/downloads" to JSONObject().apply {
                    put("query_or_url", url)
                    put("title", note.ifBlank { url })
                    put("source_platform", "Phone Beam")
                    put("format", "mp4")
                    put("category", "reels")
                }
                else -> "/api/inbox" to JSONObject().apply {
                    put("url", url); put("note", note); put("preferred_action", "review")
                }
            }
            val req = Request.Builder()
                .url("$baseUrl$endpoint")
                .post(payload.toString().toRequestBody(jsonType))
                .build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun syncIdeasTwoWay(baseUrl: String, db: CrateDbHelper): Pair<Boolean, Int> = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext Pair(false, 0)
        try {
            val localIdeas = db.getAllIdeas()
            val arr = JSONArray()
            for (it in localIdeas) {
                arr.put(JSONObject().apply {
                    put("sync_uid", it.syncUid)
                    put("title", it.title)
                    put("artist", it.artist)
                    put("mashup_with", it.mashupWith)
                    put("source_url", it.sourceUrl)
                    put("folder_name", it.folderName)
                    put("notes", it.notes)
                    put("is_fav", if (it.isFav) 1 else 0)
                    put("is_liked", if (it.isLiked) 1 else 0)
                    put("created_at", it.createdAt)
                })
            }
            val body = JSONObject().put("ideas", arr).toString().toRequestBody(jsonType)
            val req = Request.Builder().url("$baseUrl/api/sync/ideas").post(body).build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext Pair(false, 0)
                val resJson = JSONObject(resp.body?.string() ?: "{}")
                val merged = resJson.optJSONArray("ideas") ?: return@withContext Pair(true, 0)
                for (i in 0 until merged.length()) {
                    val o = merged.getJSONObject(i)
                    db.upsertIdea(
                        syncUid = o.optString("sync_uid").ifBlank { "desk_${o.optInt("id")}" },
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        mashupWith = o.optString("mashup_with"),
                        sourceUrl = o.optString("source_url"),
                        folderName = o.optString("folder_name"),
                        notes = o.optString("notes"),
                        isFav = o.optInt("is_fav", 0) == 1,
                        isLiked = o.optInt("is_liked", 0) == 1,
                        createdAt = o.optString("created_at")
                    )
                }
                Pair(true, merged.length())
            }
        } catch (_: Exception) {
            Pair(false, 0)
        }
    }

    suspend fun downloadViaDesktopProxy(
        baseUrl: String,
        url: String,
        ext: String,
        destDir: File
    ): File? = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext null
        try {
            val payload = JSONObject().apply {
                put("url", url)
                put("format", ext)
            }.toString().toRequestBody(jsonType)
            val req = Request.Builder().url("$baseUrl/api/phone-proxy-download").post(payload).build()
            proxyDownloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val cd = resp.header("Content-Disposition") ?: ""
                val fname = cd.substringAfter("filename=\"", "").substringBefore("\"", "")
                    .ifBlank { "CRATE_${System.currentTimeMillis()}.$ext" }
                val outFile = File(destDir, fname)
                resp.body?.byteStream()?.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                if (outFile.exists() && outFile.length() > 1024) outFile else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun getLocalSubnets(): List<String> {
        val prefixes = mutableSetOf<String>()
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val parts = ip.split(".")
                        if (parts.size == 4) prefixes.add("${parts[0]}.${parts[1]}.${parts[2]}")
                    }
                }
            }
        } catch (_: Exception) {}
        return prefixes.toList()
    }

    suspend fun autoDiscoverHosts(): Map<String, String> = coroutineScope {
        val found = mutableMapOf<String, String>()

        val udpJob = async(Dispatchers.IO) {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    bind(InetSocketAddress(9749))
                    soTimeout = 500
                }
                val buf = ByteArray(512)
                val endAt = System.currentTimeMillis() + 1800L
                while (System.currentTimeMillis() < endAt) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val obj = JSONObject(String(packet.data, 0, packet.length, Charsets.UTF_8))
                        if (obj.optString("app") == "CRATE") {
                            val os = obj.optString("os", "windows").lowercase()
                            val port = obj.optInt("port", 9740)
                            val ip = packet.address.hostAddress ?: continue
                            val key = if (os.contains("mac") || os.contains("darwin")) "mac" else "windows"
                            synchronized(found) { found[key] = "http://$ip:$port" }
                        }
                    } catch (_: Exception) {}
                }
            } catch (_: Exception) {
            } finally {
                try { socket?.close() } catch (_: Exception) {}
            }
        }

        val scanJob = async(Dispatchers.IO) {
            val subnets = getLocalSubnets()
            val sem = Semaphore(48)
            val tasks = subnets.flatMap { prefix ->
                (1..254).map { host ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            val url = "http://$prefix.$host:9740"
                            try {
                                val req = Request.Builder().url("$url/api/device-info").get().build()
                                fastProbeClient.newCall(req).execute().use { resp ->
                                    if (resp.isSuccessful) {
                                        val obj = JSONObject(resp.body?.string() ?: "{}")
                                        if (obj.optString("app") == "CRATE") {
                                            val os = obj.optString("os", "windows").lowercase()
                                            val key = if (os.contains("mac") || os.contains("darwin")) "mac" else "windows"
                                            synchronized(found) { found[key] = url }
                                        }
                                    }
                                }
                            } catch (_: Exception) {}
                        }
                    }
                }
            }
            tasks.awaitAll()
        }

        udpJob.await()
        scanJob.await()
        found
    }
}
