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
        val c=(ZyoraHttpGateway.openConnection(URL(API+path)) as HttpURLConnection).apply {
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
            val root=request("/api/follows?targetUid=${enc(targetId)}&followerId=${enc(userId)}&stateOnly=true", "GET")
            val snap=SocialFollowSnapshot(root.optInt("followers"),root.optInt("followingCount"),root.optInt("friends"),root.optBoolean("isFollowing",root.optBoolean("following")))
            saveSnapshot(context,userId,targetId,snap)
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
            // One authenticated HTTP POST commits the relationship and returns
            // authoritative counts/state in the same response (no follow-up GET).
            val root = request("/api/follows", "POST", body)
            if (!root.optBoolean("success", false)) error("Follow update was not accepted")
            val confirmed = root.optBoolean("isFollowing", root.optBoolean("following", follow))
            if (confirmed != follow) error("Server did not confirm the requested follow state")
            val confirmedFollowing = root.optBoolean("isFollowing", root.optBoolean("following", follow))
            val previousTarget = cachedSnapshot(context, userId, targetId)
            val targetSnapshot = SocialFollowSnapshot(
                followers = root.optInt("followers"),
                followingCount = previousTarget?.followingCount ?: 0,
                friends = root.optInt("targetFriends", previousTarget?.friends ?: 0),
                isFollowing = confirmedFollowing
            )
            saveSnapshot(context, userId, targetId, targetSnapshot)
            val previousViewer = cachedSnapshot(context, userId)
            cacheSnapshot(context, userId, SocialFollowSnapshot(
                followers = previousViewer?.followers ?: 0,
                followingCount = root.optInt("followingCount"),
                friends = root.optInt("friends"),
                isFollowing = previousViewer?.isFollowing ?: false
            ))
            // Apply the committed relationship to all affected local lists now.
            // The Socket.IO acknowledgement updates this device; follow_updated fans out to peers.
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
                    .put("name", row.optString("name").trim().ifBlank { "User" })
                    .put("image", row.optString("image").trim())
                    .put("gender", row.optString("gender").trim())
                    .put("country", row.optString("country").trim())
                    .put("countryFlag", row.optString("countryFlag").trim())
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
    suspend fun list(context:Context,userId:String,type:String,forceRefresh:Boolean=false,onRows:((List<SocialFollowUser>)->Unit)?=null):List<SocialFollowUser> = withContext(Dispatchers.IO){
        if(userId.isBlank())return@withContext emptyList()
        val key="social_list:$userId:$type"
        val cachedRows=cachedList(context,userId,type)
        val cachedRecord = runCatching { NativeIndexDatabase(context).loadProfile(key) }.getOrNull()
        val cachedAt = cachedRecord?.optLong("updatedAt", 0L) ?: 0L
        // Always reconcile the list with the canonical server snapshot when a
        // page is opened. A locally fresh timestamp is not proof that a follow
        // mutation from another screen/device has reached this cache. Cached rows
        // are still rendered immediately by FollowPage while this read completes.
        // This prevents an old Following list from surviving navigation/reopen.
        runCatching {
            // Fetch bounded pages from MongoDB-backed endpoints, then de-duplicate
            // by canonical account ID before publishing one stable local snapshot.
            val collected = linkedMapOf<String, JSONObject>()
            var reportedFollowingTotal = 0
            val prefs = context.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE)
            val identities = listOf(
                userId, prefs.getString("accountId", "").orEmpty(),
                prefs.getString("uid", "").orEmpty(), prefs.getString("id", "").orEmpty()
            ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
            var resolvedIdentity = userId
            var offset = 0
            var hasMore = true
            var pageCount = 0
            while (hasMore && pageCount < 100) {
                var root = request(
                    "/api/follows?targetUid=${enc(resolvedIdentity)}&type=${enc(type)}&limit=100&offset=$offset",
                    "GET"
                )
                // Legacy edges may be keyed by Firebase UID, account number, or
                // app ID. Resolve the first identity that returns rows, then page
                // consistently with that identity instead of silently showing empty.
                if (type.equals("following", true) && offset == 0 &&
                    (root.optJSONArray("rows")?.length() ?: 0) == 0) {
                    for (candidate in identities.filter { it != resolvedIdentity }) {
                        val alternate = request(
                            "/api/follows?targetUid=${enc(candidate)}&type=${enc(type)}&limit=100&offset=0",
                            "GET"
                        )
                        if ((alternate.optJSONArray("rows")?.length() ?: 0) > 0) {
                            resolvedIdentity = candidate
                            root = alternate
                            break
                        }
                    }
                }
                if (type.equals("following", true)) {
                    reportedFollowingTotal = maxOf(
                        reportedFollowingTotal,
                        root.optInt("total", root.optInt("followingCount", 0)).coerceAtLeast(0)
                    )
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
                val partial = org.json.JSONArray()
                collected.values.forEach { partial.put(it) }
                onRows?.invoke(parseRows(partial))
                val next = root.optInt("nextOffset", offset + sourceRows.length())
                hasMore = root.optBoolean("hasMore", false) && next > offset
                offset = next
                pageCount++
            }
            // Never replace a previously working Following cache with an empty
            // page when the server reports a positive relationship count. This is
            // the count/list race that made Me show "Following 3" but the page empty.
            // Keep the confirmed cache and mark this read as failed so the next open
            // can reconcile again instead of persisting a false empty state.
            if (type.equals("following", true) && collected.isEmpty() && reportedFollowingTotal > 0) {
                error("Following count is $reportedFollowingTotal but the server returned no profile rows")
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
    // Following status belongs to a viewer-target pair, not to the target alone.
    fun cacheSnapshot(context:Context,viewerId:String,targetId:String,s:SocialFollowSnapshot) {
        if (viewerId.isBlank() || targetId.isBlank()) return
        NativeIndexDatabase(context).saveProfile("social_counts:$viewerId:$targetId",
            JSONObject().put("followers",s.followers).put("followingCount",s.followingCount)
                .put("friends",s.friends).put("isFollowing",s.isFollowing))
    }
    private fun saveSnapshot(context:Context,targetId:String,s:SocialFollowSnapshot) = cacheSnapshot(context,targetId,s)
    private fun saveSnapshot(context:Context,viewerId:String,targetId:String,s:SocialFollowSnapshot) = cacheSnapshot(context,viewerId,targetId,s)
    fun cachedSnapshot(context:Context,targetId:String):SocialFollowSnapshot?=runCatching{
        val j=NativeIndexDatabase(context).loadProfile("social_counts:$targetId")?:return null
        SocialFollowSnapshot(j.optInt("followers"),j.optInt("followingCount"),j.optInt("friends"),j.optBoolean("isFollowing"))
    }.getOrNull()
    fun cachedSnapshot(context:Context,viewerId:String,targetId:String):SocialFollowSnapshot?=runCatching{
        if (viewerId.isBlank() || targetId.isBlank()) return null
        val j=NativeIndexDatabase(context).loadProfile("social_counts:$viewerId:$targetId")?:return null
        SocialFollowSnapshot(j.optInt("followers"),j.optInt("followingCount"),j.optInt("friends"),j.optBoolean("isFollowing"))
    }.getOrNull()
}
