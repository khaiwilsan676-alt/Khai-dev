package com.hurry.voicechat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val API_BASE = SocketIOConfig.BASE_URL
private val ROOM_API_BASE = SocketIOConfig.BASE_URL

data class HomeBanner(val imageUrl: String, val link: String, val imageRes: Int? = null)

object HurryApi {
    // HomeScreen leaves composition during tab navigation. Keep the last confirmed
    // banner snapshot and coalesce refreshes so returning to Home does not issue
    // another identical GET while the data is still fresh.
    private val bannerRefreshMutex = Mutex()
    @Volatile private var cachedHomeBanners: List<HomeBanner>? = null
    @Volatile private var homeBannersFetchedAt: Long = 0L
    private const val HOME_BANNERS_TTL_MS = 60_000L

    suspend fun fetchHomeBanners(forceRefresh: Boolean = false): List<HomeBanner>? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val snapshot = cachedHomeBanners
        if (!forceRefresh && snapshot != null && now - homeBannersFetchedAt in 0 until HOME_BANNERS_TTL_MS) {
            return@withContext snapshot
        }
        bannerRefreshMutex.withLock {
            val checkedAt = System.currentTimeMillis()
            val latest = cachedHomeBanners
            if (!forceRefresh && latest != null && checkedAt - homeBannersFetchedAt in 0 until HOME_BANNERS_TTL_MS) {
                return@withLock latest
            }
            runCatching {
                val connection = URL("$API_BASE/api/banners").openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.useCaches = false
                connection.setRequestProperty("Cache-Control", "no-cache")
                try {
                    if (connection.responseCode !in 200..299) throw java.io.IOException("Banner request failed")
                    val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val rows = root.optJSONArray("banners") ?: JSONArray()
                    buildList {
                        for (index in 0 until rows.length()) {
                            val item = rows.optJSONObject(index) ?: continue
                            val image = item.optString("imageUrl").trim()
                            if (image.startsWith("https://")) {
                                add(HomeBanner(image, item.optString("link").trim()))
                            }
                        }
                    }.also { fresh ->
                        cachedHomeBanners = fresh
                        homeBannersFetchedAt = System.currentTimeMillis()
                    }
                } finally {
                    connection.disconnect()
                }
            }.getOrElse { cachedHomeBanners }
        }
    }

    suspend fun bindInvite(inviterId: String, targetId: String, idToken: String, source: String = "link"): JSONObject? = inviteRequest("/api/invites/bind", JSONObject().put("inviterId", inviterId).put("targetId", targetId).put("source", source), idToken)
    suspend fun claimInvite(userId: String, idToken: String): JSONObject? = inviteRequest("/api/invites/claim", JSONObject().put("userId", userId), idToken)
    suspend fun recordInviteShare(userId: String, idToken: String, platform: String): JSONObject? = inviteRequest("/api/invites/share", JSONObject().put("userId", userId).put("platform", platform), idToken)
    suspend fun inviteStats(userId: String, idToken: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(userId, "UTF-8")
            val c = URL("$API_BASE/api/invites/$encoded").openConnection() as HttpURLConnection
            c.requestMethod = "GET"; c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("Authorization", "Bearer $idToken")
            try { val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream; JSONObject(stream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
        }.getOrNull()
    }
    private suspend fun inviteRequest(path: String, body: JSONObject, idToken: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("$API_BASE$path").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer $idToken")
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            try { val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream; JSONObject(stream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
        }.getOrNull()
    }

}
