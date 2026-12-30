package com.hurry.voicechat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection

private val API_BASE = SocketIOConfig.BASE_URL

data class HomeBanner(val imageUrl: String, val link: String, val imageRes: Int? = null)

object HurryApi {
    suspend fun searchUsers(queryText: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val token = SocketIOConfig.getFirebaseIdToken() ?: return@withContext null
            val query = java.net.URLEncoder.encode(queryText.trim(), "UTF-8")
            val c = ZyoraHttpGateway.openConnection("$API_BASE/api/users?search=$query") as HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = 5000
            c.readTimeout = 7000
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("Authorization", "Bearer $token")
            try {
                val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
                stream?.bufferedReader()?.use { JSONObject(it.readText()) }
            } finally { c.disconnect() }
        }.getOrNull()
    }

    suspend fun searchUsersById(accountId: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val token = SocketIOConfig.getFirebaseIdToken() ?: return@withContext null
            val query = java.net.URLEncoder.encode(accountId.trim(), "UTF-8")
            val c = ZyoraHttpGateway.openConnection("$API_BASE/api/users?search=$query&searchMode=exact") as HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = 5000
            c.readTimeout = 7000
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("Authorization", "Bearer $token")
            try {
                val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
                stream?.bufferedReader()?.use { JSONObject(it.readText()) }
            } finally { c.disconnect() }
        }.getOrNull()
    }

    suspend fun storeInventorySnapshot(userId: String, idToken: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(userId.trim(), "UTF-8")
            val c = ZyoraHttpGateway.openConnection("$API_BASE/api/store/inventory/$encoded") as HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = 5000
            c.readTimeout = 8000
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("Authorization", "Bearer $idToken")
            try {
                val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
                stream?.bufferedReader()?.use { JSONObject(it.readText()) }
            } finally { c.disconnect() }
        }.getOrNull()
    }

    suspend fun bindInvite(inviterId: String, targetId: String, idToken: String, source: String = "link"): JSONObject? = inviteRequest("/api/invites/bind", JSONObject().put("inviterId", inviterId).put("targetId", targetId).put("source", source), idToken)
    suspend fun claimInvite(userId: String, idToken: String): JSONObject? = inviteRequest("/api/invites/claim", JSONObject().put("userId", userId), idToken)
    suspend fun recordInviteShare(userId: String, idToken: String, platform: String): JSONObject? = inviteRequest("/api/invites/share", JSONObject().put("userId", userId).put("platform", platform), idToken)
    suspend fun inviteStats(userId: String, idToken: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = java.net.URLEncoder.encode(userId, "UTF-8")
            val c = ZyoraHttpGateway.openConnection("$API_BASE/api/invites/$encoded") as HttpURLConnection
            c.requestMethod = "GET"; c.connectTimeout = 8000; c.readTimeout = 8000; c.setRequestProperty("Authorization", "Bearer $idToken")
            try { val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream; JSONObject(stream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
        }.getOrNull()
    }
    private suspend fun inviteRequest(path: String, body: JSONObject, idToken: String): JSONObject? = withContext(Dispatchers.IO) {
        runCatching {
            val c = ZyoraHttpGateway.openConnection("$API_BASE$path") as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("Authorization", "Bearer $idToken")
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            try { val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream; JSONObject(stream.bufferedReader().use { it.readText() }) } finally { c.disconnect() }
        }.getOrNull()
    }

}
