package com.crate.liquidglass.network

import com.crate.liquidglass.data.BeamAction
import com.crate.liquidglass.data.CrateDbHelper
import com.crate.liquidglass.data.PhoneIdea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

object CrateApiClient {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(5000, TimeUnit.MILLISECONDS)
        .writeTimeout(5000, TimeUnit.MILLISECONDS)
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

    suspend fun getDeviceInfo(baseUrl: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext null
        try {
            val req = Request.Builder().url("$baseUrl/api/device-info").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val obj = JSONObject(resp.body?.string() ?: "{}")
                Pair(obj.optString("os", "unknown"), obj.optString("name", baseUrl))
            }
        } catch (_: Exception) {
            null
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

    /**
     * Two-way sync of Ideas Vault (including Folders, Favourites, Likes, Mashup Notes)
     * between Phone and Windows / MacBook Air!
     */
    suspend fun syncIdeasTwoWay(baseUrl: String, db: CrateDbHelper): Int = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank()) return@withContext 0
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
                if (!resp.isSuccessful) return@withContext 0
                val resJson = JSONObject(resp.body?.string() ?: "{}")
                val merged = resJson.optJSONArray("ideas") ?: return@withContext 0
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
                merged.length()
            }
        } catch (_: Exception) {
            0
        }
    }

    /**
     * Listens briefly on UDP port 9749 for CRATE Desktop beacons (Windows & Mac broadcast every 2s).
     * Never conflicts with GlassBridge!
     */
    suspend fun discoverHostsUdp(listenMs: Long = 2600L): Map<String, String> = withContext(Dispatchers.IO) {
        val found = mutableMapOf<String, String>()
        var socket: DatagramSocket? = null
        try {
            socket = DatagramSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress(9749))
                soTimeout = 700
            }
            val buf = ByteArray(512)
            val endAt = System.currentTimeMillis() + listenMs
            while (System.currentTimeMillis() < endAt) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val obj = JSONObject(msg)
                    if (obj.optString("app") == "CRATE") {
                        val os = obj.optString("os", "windows").lowercase()
                        val port = obj.optInt("port", 9740)
                        val ip = packet.address.hostAddress ?: continue
                        val key = if (os.contains("mac") || os.contains("darwin")) "mac" else "windows"
                        found[key] = "http://$ip:$port"
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        } finally {
            try { socket?.close() } catch (_: Exception) {}
        }
        found
    }
}
