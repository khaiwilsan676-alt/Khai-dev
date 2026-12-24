package com.hurry.voicechat

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SocialFollowUser(
    val id:String,
    val uid:String,
    val accountId:String,
    val name:String,
    val image:String,
    val gender:String,
    val country:String,
    val countryFlag:String
)
data class SocialFollowSnapshot(
    val followers:Int=0,
    val followingCount:Int=0,
    val friends:Int=0,
    val isFollowing:Boolean=false
)

object SocialFollowApi {
    private const val API=SocketIOConfig.BASE_URL
    private fun enc(v:String)=URLEncoder.encode(v,"UTF-8")
    private suspend fun request(path:String,method:String="GET",body:JSONObject?=null):JSONObject = withContext(Dispatchers.IO) {
        val token = SocketIOConfig.getFirebaseIdToken() ?: error("Please sign in again.")
        val c=(URL(API+path).openConnection() as HttpURLConnection).apply {
            requestMethod=method; connectTimeout=10000; readTimeout=12000
            useCaches=false
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Cache-Control", "no-store")
            setRequestProperty("Pragma", "no-cache")
            if(body!=null){doOutput=true;setRequestProperty("Content-Type","application/json; charset=utf-8")}
        }
        try {
            if(body!=null)c.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
            val code=c.responseCode
            val stream=if(code in 200..299)c.inputStream else c.errorStream
            val raw=stream?.bufferedReader()?.use{it.readText()}.orEmpty()
            if(code !in 200..299) error("Follow API HTTP $code")
            JSONObject(raw)
        } finally { c.disconnect() }
    }
    suspend fun snapshot(context:Context, userId:String, targetId:String):SocialFollowSnapshot?=withContext(Dispatchers.IO){
        if(userId.isBlank()||targetId.isBlank())return@withContext null
        runCatching {
            val root=request("/api/follows?targetUid=${enc(targetId)}&followerId=${enc(userId)}&stateOnly=true")
            val snap=SocialFollowSnapshot(root.optInt("followers"),root.optInt("followingCount"),root.optInt("friends"),root.optBoolean("isFollowing",root.optBoolean("following")))
            saveSnapshot(context,targetId,snap)
            snap
        }.getOrNull()
    }
    suspend fun toggle(context:Context,userId:String,targetId:String,follow:Boolean):SocialFollowSnapshot?=withContext(Dispatchers.IO){
        if(userId.isBlank()||targetId.isBlank()||userId==targetId)return@withContext null
        runCatching {
            // The mutation response already contains the authoritative counts/state.
            // Do not issue a second GET here: that doubled latency on every tap,
            // especially when Render was waking from its idle state.
            // If the POST times out after MongoDB commits, reconcile with a fresh
            // uncached GET instead of restoring an obsolete local Follow state.
            val body = JSONObject()
                .put("followerId", userId)
                .put("targetUid", targetId)
                .put("action", if (follow) "follow" else "unfollow")
            val root = try {
                request("/api/follows", "POST", body)
            } catch (firstError: Exception) {
                // POST is idempotent. Retry once after a transient connection
                // failure; if both attempts fail, accept reconciliation only
                // when the server confirms the exact requested relationship.
                try {
                    request("/api/follows", "POST", body)
                } catch (retryError: Exception) {
                    val reconciled = request("/api/follows?targetUid=${enc(targetId)}&followerId=${enc(userId)}")
                    val actual = reconciled.optBoolean("isFollowing", reconciled.optBoolean("following", false))
                    if (!reconciled.optBoolean("success", false) || actual != follow) throw retryError
                    reconciled
                }
            }
            if (!root.optBoolean("success", false)) error("Follow update was not accepted")
            val confirmed = root.optBoolean("isFollowing", root.optBoolean("following", follow))
            if (confirmed != follow) error("Server did not confirm the requested follow state")
            val confirmedFollowing = root.optBoolean("isFollowing", root.optBoolean("following", follow))
            val previousTarget = cachedSnapshot(context, targetId)
            val targetSnapshot = SocialFollowSnapshot(
                followers = root.optInt("followers"),
                followingCount = previousTarget?.followingCount ?: 0,
                friends = root.optInt("targetFriends", previousTarget?.friends ?: 0),
                isFollowing = confirmedFollowing
            )
            saveSnapshot(context, targetId, targetSnapshot)
            val previousViewer = cachedSnapshot(context, userId)
            cacheSnapshot(context, userId, SocialFollowSnapshot(
                followers = previousViewer?.followers ?: 0,
                followingCount = root.optInt("followingCount"),
                friends = root.optInt("friends"),
                isFollowing = previousViewer?.isFollowing ?: false
            ))
            // Apply the committed relationship to all affected local lists now.
            // Socket events update other devices; the HTTP response updates this one.
            applyFollowEvent(context, userId, "following", root)
            applyFollowEvent(context, targetId, "fans", root)
            applyFollowEvent(context, userId, "friends", root)
            applyFollowEvent(context, targetId, "friends", root)
            SocialFollowSnapshot(
                followers = targetSnapshot.followers,
                followingCount = root.optInt("followingCount"),
                friends = root.optInt("friends"),
                isFollowing = confirmedFollowing
            )
        }.getOrNull()
    }
    fun applyFollowEvent(context:Context, userId:String, type:String, event:JSONObject):List<SocialFollowUser>? {
        if (userId.isBlank()) return null
        fun hasAlias(field:String, aliasesField:String):Boolean {
            if (event.optString(field) == userId) return true
            val aliases = event.optJSONArray(aliasesField) ?: return false
            return (0 until aliases.length()).any { aliases.optString(it) == userId }
        }
        val isTarget = hasAlias("targetUid", "targetAliases")
        val isFollower = hasAlias("followerId", "followerAliases")
        val kind = type.lowercase()
        val row = when (kind) {
            "fans" -> if (isTarget) event.optJSONObject("followerProfile") else null
            "following" -> if (isFollower) event.optJSONObject("targetProfile") else null
            "friends" -> when {
                isFollower -> event.optJSONObject("targetProfile")
                isTarget -> event.optJSONObject("followerProfile")
                else -> null
            }
            else -> null
        } ?: return null
        val relationshipExists = when (kind) {
            "friends" -> event.optBoolean("isFriend", false)
            else -> event.optString("action").equals("follow", true)
        }
        val aliases = listOf("userId", "accountId", "uid", "id")
            .map { row.optString(it).trim() }.filter { it.isNotBlank() }.toSet()
        if (aliases.isEmpty()) return null
        val key = "social_list:$userId:$kind"
        return runCatching {
            val db = NativeIndexDatabase(context)
            val record = db.loadProfile(key) ?: JSONObject().put("rows", org.json.JSONArray())
            val oldRows = record.optJSONArray("rows") ?: org.json.JSONArray()
            val kept = org.json.JSONArray()
            for (i in 0 until oldRows.length()) {
                val old = oldRows.optJSONObject(i) ?: continue
                val oldIds = listOf("userId", "accountId", "uid", "id")
                    .map { old.optString(it).trim() }.filter { it.isNotBlank() }
                if (oldIds.none { it in aliases }) kept.put(old)
            }
            if (relationshipExists) {
                val normalized = JSONObject()
                    .put("id", row.optString("id").ifBlank { row.optString("userId") })
                    .put("uid", row.optString("uid").ifBlank { row.optString("userId") })
                    .put("accountId", row.optString("accountId").ifBlank { row.optString("userId") })
                    .put("name", row.optString("name", "User"))
                    .put("image", row.optString("image"))
                    .put("gender", row.optString("gender"))
                    .put("country", row.optString("country"))
                    .put("countryFlag", row.optString("countryFlag"))
                val updated = org.json.JSONArray().put(normalized)
                for (i in 0 until kept.length()) updated.put(kept.getJSONObject(i))
                db.saveProfile(key, JSONObject().put("rows", updated).put("updatedAt", System.currentTimeMillis()).put("loadError", false))
                parseRows(updated)
            } else {
                db.saveProfile(key, JSONObject().put("rows", kept).put("updatedAt", System.currentTimeMillis()).put("loadError", false))
                parseRows(kept)
            }
        }.getOrNull()
    }
    fun invalidateList(context:Context,userId:String,type:String) {
        if (userId.isBlank()) return
        val key = "social_list:$userId:$type"
        runCatching {
            val db = NativeIndexDatabase(context)
            val cached = db.loadProfile(key) ?: JSONObject().put("rows", org.json.JSONArray())
            db.saveProfile(key, JSONObject(cached.toString()).put("updatedAt", 0L))
        }
    }
    fun listFailed(context:Context,userId:String,type:String):Boolean = runCatching {
        NativeIndexDatabase(context).loadProfile("social_list:$userId:$type")?.optBoolean("loadError", false) ?: false
    }.getOrDefault(false)
    fun cachedList(context:Context,userId:String,type:String):List<SocialFollowUser> {
        if(userId.isBlank()) return emptyList()
        val key="social_list:$userId:$type"
        val cached=runCatching{NativeIndexDatabase(context).loadProfile(key)?.optJSONArray("rows")}.getOrNull()
        return parseRows(cached)
    }
    suspend fun list(context:Context,userId:String,type:String,forceRefresh:Boolean=false):List<SocialFollowUser> = withContext(Dispatchers.IO){
        if(userId.isBlank())return@withContext emptyList()
        val key="social_list:$userId:$type"
        val cachedRows=cachedList(context,userId,type)
        val cachedRecord = runCatching { NativeIndexDatabase(context).loadProfile(key) }.getOrNull()
        val cachedAt = cachedRecord?.optLong("updatedAt", 0L) ?: 0L
        // Keep recently synchronized lists warm across navigation. The backend
        // remains authoritative; an expired or missing snapshot is refreshed below.
        if (!forceRefresh && cachedRecord != null && !cachedRecord.optBoolean("loadError", false) && cachedAt > 0L &&
            System.currentTimeMillis() - cachedAt < 60_000L) return@withContext cachedRows
        runCatching {
            // Fetch bounded pages from MongoDB-backed endpoints, then de-duplicate
            // by canonical account ID before publishing one stable local snapshot.
            val collected = linkedMapOf<String, JSONObject>()
            var offset = 0
            var hasMore = true
            var pageCount = 0
            while (hasMore && pageCount < 100) {
                val root = if (type.equals("fans", ignoreCase = true)) {
                    request("/api/follows?targetUid=${enc(userId)}&limit=100&offset=$offset")
                } else {
                    var response = request("/api/follows?targetUid=${enc(userId)}&type=${enc(type)}&limit=100&offset=$offset")
                    // Some older installs stored the Firebase UID as the follow-edge
                    // identity while the signed-in profile now prefers accountId.
                    // Retry the same Mongo-backed list with the UID only when the
                    // canonical account-number lookup has no rows.
                    if (type.equals("following", true) &&
                        (response.optJSONArray("rows")?.length() ?: 0) == 0) {
                        val prefs = context.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE)
                        val uid = prefs.getString("uid", "").orEmpty().trim()
                        if (uid.isNotBlank() && uid != userId) {
                            val uidResponse = request("/api/follows?targetUid=${enc(uid)}&type=${enc(type)}&limit=100&offset=$offset")
                            if ((uidResponse.optJSONArray("rows")?.length() ?: 0) > 0) response = uidResponse
                        }
                    }
                    response
                }
                val sourceRows = if (type.equals("fans", ignoreCase = true)) {
                    root.optJSONArray("followerList") ?: root.optJSONArray("rows") ?: org.json.JSONArray()
                } else {
                    root.optJSONArray("rows") ?: root.optJSONArray("followingList") ?: org.json.JSONArray()
                }
                for (i in 0 until sourceRows.length()) {
                    val row = sourceRows.optJSONObject(i) ?: continue
                    val id = row.optString("accountId").ifBlank { row.optString("uid").ifBlank { row.optString("id") } }
                    if (id.isBlank()) continue
                    collected.putIfAbsent(id, JSONObject()
                        .put("id", row.optString("id").ifBlank { id })
                        .put("uid", row.optString("uid").ifBlank { id })
                        .put("accountId", id)
                        .put("name", row.optString("name", "User"))
                        .put("image", row.optString("image"))
                        .put("gender", row.optString("gender"))
                        .put("country", row.optString("country"))
                        .put("countryFlag", row.optString("countryFlag")))
                }
                val next = root.optInt("nextOffset", offset + sourceRows.length())
                hasMore = root.optBoolean("hasMore", false) && next > offset
                offset = next
                pageCount++
            }
            val normalized = org.json.JSONArray()
            collected.values.forEach { normalized.put(it) }
            NativeIndexDatabase(context).saveProfile(key,JSONObject().put("rows",normalized).put("updatedAt",System.currentTimeMillis()).put("loadError",false))
            parseRows(normalized)
        }.getOrElse {
            runCatching {
                val fallback = cachedRecord ?: JSONObject().put("rows", org.json.JSONArray())
                NativeIndexDatabase(context).saveProfile(
                    key,
                    JSONObject(fallback.toString()).put("updatedAt", 0L).put("loadError", true)
                )
            }
            cachedRows
        }
    }
    private fun parseRows(array:org.json.JSONArray?):List<SocialFollowUser>{
        if(array==null)return emptyList()
        return (0 until array.length()).mapNotNull{i->array.optJSONObject(i)?.let{p->
            SocialFollowUser(p.optString("id"),p.optString("uid"),p.optString("accountId"),p.optString("name","User"),p.optString("image"),p.optString("gender"),p.optString("country"),p.optString("countryFlag"))
        }}
    }
    fun cacheSnapshot(context:Context,targetId:String,s:SocialFollowSnapshot){
        NativeIndexDatabase(context).saveProfile("social_counts:$targetId",JSONObject().put("followers",s.followers).put("followingCount",s.followingCount).put("friends",s.friends).put("isFollowing",s.isFollowing))
    }
    private fun saveSnapshot(context:Context,targetId:String,s:SocialFollowSnapshot) = cacheSnapshot(context,targetId,s)
    fun cachedSnapshot(context:Context,targetId:String):SocialFollowSnapshot?=runCatching{
        val j=NativeIndexDatabase(context).loadProfile("social_counts:$targetId")?:return null
        SocialFollowSnapshot(j.optInt("followers"),j.optInt("followingCount"),j.optInt("friends"),j.optBoolean("isFollowing"))
    }.getOrNull()
}
