package com.hurry.voicechat

import android.content.Context
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.SingletonImageLoader
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Fire-and-forget warm for first open / new users.
 * Pulls room catalogue + daily/weekly/monthly leaderboard in parallel so Home
 * and Leaderboard are not stuck on empty caches waiting on a cold Render instance.
 * Does not block UI. Safe to call multiple times.
 */
object ZyoraStartupWarm {
    @Volatile private var roomsStarted = false
    @Volatile private var leaderboardStarted = false

    private val PERIODS = listOf("daily", "weekly", "monthly")
    private val TABS = listOf("honour", "charm", "room")
    private val prefetchedImageUrls = ConcurrentHashMap.newKeySet<String>()

    fun warmAfterLogin(context: Context) {
        warmRooms(context)
        warmLeaderboard(context)
    }

    fun warmRooms(context: Context) {
        if (roomsStarted) return
        roomsStarted = true
        requestHomeRoomRefresh()
    }

    fun warmLeaderboard(context: Context) {
        if (leaderboardStarted) return
        leaderboardStarted = true
        val app = context.applicationContext
        // Parallel: daily + weekly + monthly so every period tab is warm, not only daily.
        for (period in PERIODS) {
            Thread({
                warmLeaderboardPeriod(app, period)
            }, "zyora-warm-lb-$period").start()
        }
    }

    private fun warmLeaderboardPeriod(app: Context, period: String) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(
                SocketIOConfig.BASE_URL.trimEnd('/') +
                    "/api/leaderboard/bundle?period=" +
                    java.net.URLEncoder.encode(period, "UTF-8")
            )
            connection = ZyoraHttpGateway.openConnection(url) as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 4000
            connection.readTimeout = 8000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Cache-Control", "no-cache")
            if (connection.responseCode !in 200..299) return
            val envelope = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val snapshots = envelope.optJSONObject("snapshots") ?: return
            val prefs = app.getSharedPreferences("zyora_leaderboard_smart_cache_v1", Context.MODE_PRIVATE)
            val editor = prefs.edit()
            for (tab in TABS) {
                val snap = snapshots.optJSONObject(tab) ?: continue
                val disk = snapshotToDiskJson(snap, tab) ?: continue
                editor.putString("$tab|$period", disk)
            }
            editor.apply()
        } catch (_: Throwable) {
            // Leaderboard screen will retry on open.
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    /** Convert server snapshot shape to LeaderboardSmartCache disk JSON (rows + endsAt). */
    private fun snapshotToDiskJson(snap: JSONObject, tab: String): String? {
        val array = snap.optJSONArray("leaderboard") ?: return null
        val isRoom = tab == "room"
        val rows = JSONArray()
        val limit = minOf(array.length(), 50)
        for (i in 0 until limit) {
            val item = array.optJSONObject(i) ?: continue
            val profile = item.optJSONObject("profile")
                ?: item.optJSONObject("userData")
                ?: item.optJSONObject("user")
                ?: item.optJSONObject("owner")
            val imageKeys = listOf(
                "image", "dp", "roomImage", "roomDp", "cover", "photoURL", "photoUrl",
                "avatar", "avatarUrl", "profileImage", "imageUrl", "photo"
            )
            val image = (imageKeys.map { item.optString(it).trim() } +
                imageKeys.map { profile?.optString(it)?.trim().orEmpty() })
                .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }
                .orEmpty()
            val id = item.optString("id").ifBlank {
                item.optString(if (isRoom) "roomId" else "userId")
            }.ifBlank { item.optString("accountId") }
            val name = item.optString("name").ifBlank {
                item.optString(if (isRoom) "roomName" else "userName")
            }.ifBlank { "User" }
            val coins = item.optLong(
                "coins",
                item.optLong("score", item.optLong("total", item.optLong("amount", 0L)))
            )
            rows.put(
                JSONObject()
                    .put("id", id)
                    .put("name", name)
                    .put("image", image)
                    .put("coins", coins)
                    .put("country", item.optString("country"))
                    .put("gender", item.optString("gender"))
                    .put("level", item.optInt("level"))
                    .put("ownerId", item.optString("ownerId"))
                    .put("ownerName", item.optString("ownerName"))
                    .put("isRoom", isRoom)
                    .put("rank", item.optInt("rank", i + 1))
            )
        }
        if (rows.length() == 0) return null
        return JSONObject()
            .put("rows", rows)
            .put("endsAt", snap.optLong("endsAt", snap.optLong("endAt", 0L)))
            .toString()
    }

    /** Prefetch room DPs into Coil so new users do not wait on serial Render fetches. */
    fun prefetchRoomImages(context: Context, imageUrls: List<String>, limit: Int = 24) {
        if (imageUrls.isEmpty()) return
        val app = context.applicationContext
        val loader = SingletonImageLoader.get(app)
        imageUrls.asSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && it.startsWith("http", true) }
            .distinct()
            .take(limit)
            .filter { prefetchedImageUrls.add(it) }
            .forEach { url ->
                loader.enqueue(
                    ImageRequest.Builder(app)
                        .data(url)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .networkCachePolicy(CachePolicy.ENABLED)
                        .build()
                )
            }
        // Bound the process-local de-duplication set during long sessions.
        if (prefetchedImageUrls.size > 1_000) prefetchedImageUrls.clear()
    }
}
