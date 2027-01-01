package com.hurry.voicechat

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URI
import java.net.URLDecoder
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** One shared OkHttp transport; legacy callers retain HttpURLConnection semantics. */
internal object ZyoraHttpGateway {
    // Reuse the same dispatcher and connection pool across all five app sections.
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun openConnection(url: URL): HttpURLConnection =
        SharedOkHttpConnection(url, client)

    /** Accept legacy string call sites while keeping URL-based transport internally. */
    fun openConnection(url: String): HttpURLConnection =
        openConnection(URL(url))
}

private class SharedOkHttpConnection(
    url: URL,
    private val client: OkHttpClient
) : HttpURLConnection(url) {
    private val requestHeaders = linkedMapOf<String, String>()
    private val requestBytes = ByteArrayOutputStream()
    private var response: okhttp3.Response? = null
    private var requestMethodValue: String = "GET"

    override fun setRequestProperty(key: String, value: String) { requestHeaders[key] = value }
    override fun addRequestProperty(key: String, value: String) {
        val previous = requestHeaders[key]
        requestHeaders[key] = if (previous.isNullOrBlank()) value else "$previous, $value"
    }
    override fun getRequestProperty(key: String): String? = requestHeaders[key]
    override fun setRequestMethod(method: String) { requestMethodValue = method }
    override fun getRequestMethod(): String = requestMethodValue

    override fun connect() {
        if (response != null) return
        val headers = okhttp3.Headers.Builder()
        requestHeaders.forEach { (name, value) -> headers.add(name, value) }
        val contentType = requestHeaders.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
            ?: "application/json; charset=utf-8"
        val body = if (doOutput || requestMethodValue.equals("POST", true) ||
            requestMethodValue.equals("PUT", true) || requestMethodValue.equals("PATCH", true)) {
            if (requestHeaders.keys.none { it.equals("Content-Type", true) }) {
                headers.add("Content-Type", contentType)
            }
            requestBytes.toByteArray().toRequestBody(contentType.toMediaType())
        } else null
        val configuredClient = client.newBuilder()
            .connectTimeout(if (connectTimeout > 0) connectTimeout.toLong() else 10_000L, TimeUnit.MILLISECONDS)
            .readTimeout(if (readTimeout > 0) readTimeout.toLong() else 15_000L, TimeUnit.MILLISECONDS)
            .build()
        val gateway = operationEnvelope(url, requestMethodValue, requestBytes.toByteArray())
        val requestUrl = gateway?.first ?: url.toString()
        val requestBody = gateway?.second?.toRequestBody("application/json; charset=utf-8".toMediaType()) ?: body
        val requestMethod = if (gateway != null) "POST" else requestMethodValue
        if (gateway != null) headers.set("Content-Type", "application/json; charset=utf-8")
        val request = Request.Builder().url(requestUrl).headers(headers.build())
            .method(requestMethod, requestBody).build()
        response = configuredClient.newCall(request).execute()
        connected = true
    }

    /** Map known legacy URL shapes to fixed operation IDs; never forwards arbitrary paths. */
    private fun operationEnvelope(source: URL, method: String, body: ByteArray): Pair<String, String>? {
        val uri = URI(source.toString())
        val path = uri.path ?: return null
        val query = linkedMapOf<String, String>()
        uri.rawQuery?.split("&")?.filter { it.isNotEmpty() }?.forEach { part ->
            val pair = part.split("=", limit = 2)
            query[URLDecoder.decode(pair[0], "UTF-8")] = URLDecoder.decode(pair.getOrElse(1) { "" }, "UTF-8")
        }
        val (operation, params) = when {
            path == "/api/invites/bind" && method.equals("POST", true) -> "invite_bind" to emptyMap()
            path == "/api/invites/claim" && method.equals("POST", true) -> "invite_claim" to emptyMap()
            path == "/api/invites/share" && method.equals("POST", true) -> "invite_share" to emptyMap()
            path.matches(Regex("/api/invites/[^/]+")) && method.equals("GET", true) -> "invite_stats" to mapOf("userId" to path.substringAfterLast("/"))
            path == "/api/wallet/demo-recharge" && method.equals("POST", true) -> "wallet_demo_recharge" to emptyMap()
            path == "/api/wallet/exchange" && method.equals("POST", true) -> "wallet_exchange" to emptyMap()
            path == "/api/users" && method.equals("GET", true) && query["publicProfileBundle"] == "true" -> "public_profile_bundle" to query.filterKeys { it in setOf("uid", "accountId", "search", "cacheBust") }
            path == "/api/users" && method.equals("GET", true) && query["sellers"] == "true" -> "seller_list" to emptyMap()
            path == "/api/users" && method.equals("GET", true) -> "user_search" to query.filterKeys { it in setOf("search", "accountId", "q", "searchMode") }
            path.matches(Regex("/api/seller/wallet/[^/]+")) && method.equals("GET", true) -> "seller_wallet" to mapOf("userId" to path.substringAfterLast("/"))
            path == "/api/cd-key/status" && method.equals("GET", true) -> "cd_key_status" to emptyMap()
            path == "/api/cd-key/apply" && method.equals("POST", true) -> "cd_key_apply" to emptyMap()
            path == "/api/cd-key/redeem" && method.equals("POST", true) -> "cd_key_redeem" to emptyMap()
            path == "/api/profile-visitors" && method.equals("GET", true) -> "profile_visitors" to query.filterKeys { it in setOf("userId", "type", "compact") }
            path.matches(Regex("/api/store/inventory/[^/]+")) && method.equals("GET", true) -> "store_inventory" to mapOf("userId" to path.substringAfterLast("/"))
            path == "/api/rooms" && method.equals("GET", true) && query.containsKey("roomId") -> "room_details" to mapOf("roomId" to query["roomId"].orEmpty())
            path == "/api/rooms/image" && method.equals("GET", true) -> "room_image" to mapOf("roomId" to query["roomId"].orEmpty())
            path == "/api/room-follows" && method.equals("POST", true) -> "room_follow_add" to emptyMap()
            path == "/api/room-follows" && method.equals("DELETE", true) -> "room_follow_remove" to query.filterKeys { it in setOf("userId", "roomId") }
            path == "/api/room-follows" && method.equals("GET", true) && query.containsKey("roomId") -> "room_followers" to mapOf("roomId" to query["roomId"].orEmpty())
            path == "/api/room-follows" && method.equals("GET", true) && query.containsKey("userId") -> "user_room_follows" to mapOf("userId" to query["userId"].orEmpty())
            path == "/api/leaderboard" && method.equals("GET", true) -> "leaderboard" to query.filterKeys { it in setOf("tab", "period") }
            path == "/api/leaderboard/bundle" && method.equals("GET", true) -> "leaderboard_bundle" to emptyMap()
            path == "/api/rooms" && method.equals("GET", true) -> "room_catalogue" to emptyMap()
            path == "/api/room/my" && method.equals("GET", true) -> "my_room" to mapOf("userId" to query["userId"].orEmpty())
            path == "/api/daily-checkin" && method.equals("GET", true) -> "daily_checkin_status" to mapOf("userId" to query["userId"].orEmpty())
            path == "/api/daily-checkin" && method.equals("POST", true) -> "daily_checkin_claim" to emptyMap()
            path == "/api/auth/session/verify" && method.equals("POST", true) -> "auth_session_verify" to emptyMap()
            path == "/api/check-ban" && method.equals("POST", true) -> "account_check_ban" to emptyMap()
            path == "/api/room-access" && method.equals("POST", true) -> "room_access_check" to emptyMap()
            path == "/api/rooms" && method.equals("PUT", true) -> "room_save" to emptyMap()
            else -> return null
        }
        val data = if (body.isNotEmpty()) try { JSONObject(String(body, Charsets.UTF_8)) } catch (_: Exception) { return null } else JSONObject()
        val envelope = JSONObject().put("operation", operation).put("params", JSONObject(params)).put("data", data)
        return URL(source.protocol, source.host, source.port, "/api/gateway").toString() to envelope.toString()
    }

    override fun getResponseCode(): Int { connect(); return response!!.code }
    override fun getInputStream(): java.io.InputStream {
        connect()
        val current = response!!
        if (!current.isSuccessful) throw IOException("HTTP ${current.code}")
        return current.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
    }
    override fun getErrorStream(): java.io.InputStream? {
        connect()
        val current = response!!
        return if (current.isSuccessful) null
        else current.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
    }
    override fun getOutputStream(): java.io.OutputStream = requestBytes
    override fun getHeaderField(name: String?): String? {
        connect()
        return if (name == null) null else response!!.header(name)
    }
    override fun disconnect() { response?.close(); response = null; connected = false }
    override fun usingProxy(): Boolean = false
}
