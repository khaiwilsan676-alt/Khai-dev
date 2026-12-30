package com.hurry.voicechat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import io.socket.client.Socket
import io.socket.emitter.Emitter

private data class CupEntry(val id:String,val name:String,val image:String,val coins:Long,val rank:Int,val level:Int=0,val gender:String="",val giftCount:Long=0L)

private suspend fun loadRoomCupHttpSnapshot(roomId: String, period: String, userId: String = ""): JSONObject =
    withContext(Dispatchers.IO) {
        val encodedRoom = java.net.URLEncoder.encode(roomId.trim(), "UTF-8")
        val encodedUser = java.net.URLEncoder.encode(userId.trim(), "UTF-8")
        val url = "${SocketIOConfig.BASE_URL}/api/rooms/$encodedRoom/contributions?period=${if (period == "weekly") "weekly" else "daily"}" +
            if (encodedUser.isNotBlank()) "&userId=$encodedUser" else ""
        val connection = ZyoraHttpGateway.openConnection(url) as java.net.HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 5_000
        connection.readTimeout = 8_000
        connection.setRequestProperty("Accept", "application/json")
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val result = stream?.bufferedReader()?.use { JSONObject(it.readText()) } ?: JSONObject()
            if (status !in 200..299) throw IllegalStateException(
                result.optString("error").ifBlank { "Room Cup unavailable" }
            )
            result.put("roomId", roomId).put("period", period)
        } finally {
            connection.disconnect()
        }
    }

// Online Users identity details are enriched from the same authoritative Public Profile
// bundle used by PublicProfileScreen. The room roster remains the source for presence,
// display name and avatar; missing gender/country fields are never treated as final.
private data class RoomCupPublicIdentity(val gender:String="", val country:String="", val image:String="")

private object RoomCupPublicIdentityCache {
    private const val PREFS = "room_cup_public_identity_v1"
    private const val TTL_MS = 30L * 60L * 1000L

    fun get(context: android.content.Context, id: String): RoomCupPublicIdentity? {
        if (id.isBlank()) return null
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val raw = prefs.getString(id, null) ?: return null
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        if (System.currentTimeMillis() - json.optLong("savedAt", 0L) > TTL_MS) return null
        // A cached empty/partial profile is still a valid short-lived result;
        // return it so roster refreshes do not refetch the same missing fields.
        return RoomCupPublicIdentity(json.optString("gender"), json.optString("country"), json.optString("image"))
    }

    fun put(context: android.content.Context, id: String, identity: RoomCupPublicIdentity) {
        if (id.isBlank()) return
        // Cache even a partial/empty resolution. Otherwise users whose profile omits
        // country or gender trigger another profile snapshot on every roster update.
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
            .putString(id, JSONObject()
                .put("gender", identity.gender)
                .put("country", identity.country)
                .put("image", identity.image)
                .put("savedAt", System.currentTimeMillis()).toString())
            .apply()
    }
}

private fun roomCupProfileField(profile: JSONObject, vararg keys: String): String {
    val objects = buildList {
        add(profile)
        listOf("user", "profile", "data", "userData").forEach { key ->
            profile.optJSONObject(key)?.let(::add)
        }
    }
    return objects.asSequence().flatMap { obj ->
        keys.asSequence().map { key -> obj.optString(key, "").trim() }
    }.firstOrNull {
        it.isNotBlank() && it != "null" && !it.equals("undefined", true)
    }.orEmpty()
}

private suspend fun loadRoomCupPublicIdentity(
    context: android.content.Context,
    user: ActiveUserNative
): RoomCupPublicIdentity = withContext(Dispatchers.IO) {
    val id = user.accountId.trim()
    val cached = RoomCupPublicIdentityCache.get(context, id)
    val rosterFallback = RoomCupPublicIdentity(
        gender = user.gender.trim(),
        country = user.country.trim(),
        image = user.image.trim()
    )
    if (cached != null && cached.gender.isNotBlank() && cached.country.isNotBlank() && cached.image.isNotBlank()) {
        return@withContext cached
    }
    val target = TargetUser(
        id = id, uid = id, accountId = id, displayAccountNumber = id,
        name = user.name, photo = user.image, image = user.image,
        gender = rosterFallback.gender, country = rosterFallback.country
    )
    val profile = runCatching { ProfilePersistence.load(target) }.getOrNull()
    val fromProfile = profile?.let {
        RoomCupPublicIdentity(
            gender = roomCupProfileField(it, "gender", "sex"),
            country = roomCupProfileField(it, "country", "countryName", "countryCode", "country_code", "flag", "nationality", "location"),
            image = roomCupProfileField(it, "image", "dp", "photo", "photoURL", "photoUrl", "avatar", "avatarUrl", "profileImage", "profileImageUrl", "profile_image", "imageUrl", "picture")
        )
    } ?: RoomCupPublicIdentity()
    val resolved = RoomCupPublicIdentity(
        gender = fromProfile.gender.ifBlank { cached?.gender ?: rosterFallback.gender },
        country = fromProfile.country.ifBlank { cached?.country ?: rosterFallback.country },
        image = fromProfile.image.ifBlank { cached?.image ?: rosterFallback.image }
    )
    RoomCupPublicIdentityCache.put(context, id, resolved)
    resolved
}

private fun formatCupCoins(value: Long): String {
    val amount = value.coerceAtLeast(0L).toDouble()
    return when {
        amount >= 1_000_000_000.0 -> String.format(Locale.US, "%.1fB", amount / 1_000_000_000.0)
        amount >= 1_000_000.0 -> String.format(Locale.US, "%.1fM", amount / 1_000_000.0)
        amount >= 1_000.0 -> String.format(Locale.US, "%.1fK", amount / 1_000.0)
        else -> value.coerceAtLeast(0L).toString()
    }
}

/** Room Cup API returns actual coin amounts; use the same K/M/B units as every leaderboard. */
private fun formatRoomCupTotal(value: Long): String = formatCupCoins(value)

/** Daily room cup total shown in the room's top cup pill. */
@Composable
fun RoomDailyCupTotal(roomId: String, roomSocket: Socket? = null) {
    var total by remember(roomId) { mutableStateOf(0L) }
    var totalDayKey by remember(roomId) {
        mutableStateOf(SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("Asia/Kolkata")
        }.format(Date()))
    }
    LaunchedEffect(roomId) {
        runCatching { loadRoomCupHttpSnapshot(roomId, "daily") }
            .onSuccess { total = it.optLong("totalRoomCoins", total).coerceAtLeast(0L) }
    }
    DisposableEffect(roomSocket, roomId) {
        val listener = Emitter.Listener { args ->
            val event = args.firstOrNull() as? JSONObject ?: return@Listener
            if (event.optInt("schemaVersion") != 1 || event.optString("action") != "room_cup_updated") return@Listener
            val payload = event.optJSONObject("payload") ?: return@Listener
            if (payload.optString("roomId") != roomId) return@Listener
            val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("Asia/Kolkata")
            }.format(Date())
            if (todayKey != totalDayKey) {
                totalDayKey = todayKey
                total = 0L
            }
            // Apply the committed gift delta locally; never issue an HTTP refresh for a live event.
            val delta = payload.optLong("amount", 0L).coerceAtLeast(0L)
            if (delta > 0L) total += delta
        }
        val snapshotListener = Emitter.Listener { args ->
            val event = args.firstOrNull() as? JSONObject ?: return@Listener
            if (event.optInt("schemaVersion") != 1 || event.optString("action") != "room_cup_snapshot") return@Listener
            val payload = event.optJSONObject("payload") ?: return@Listener
            if (payload.optString("roomId") != roomId || payload.optString("period") != "daily") return@Listener
            val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("Asia/Kolkata")
            }.format(Date())
            if (todayKey != totalDayKey) { totalDayKey = todayKey; total = 0L }
            total = payload.optLong("totalRoomCoins", total).coerceAtLeast(0L)
        }
        roomSocket?.on("zyora_universal_event", listener)
        roomSocket?.on("zyora_universal_event", snapshotListener)
        onDispose {
            roomSocket?.off("zyora_universal_event", listener)
            roomSocket?.off("zyora_universal_event", snapshotListener)
        }
    }
    Text(
        // Room header uses compact K/M/B formatting for the complete daily sent-gift coin total.
        text = formatRoomCupTotal(total),
        maxLines = 1,
        softWrap = false,
        color = Color(0xFFFFD54F),
        fontSize = 11.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.1.sp
    )
}

@Composable
fun RoomCupSheet(roomId:String,userId:String,userName:String,userImage:String,onClose:()->Unit,initialOnline:Boolean=false,roomUsers:List<ActiveUserNative> = emptyList(),roomOwnerId:String="",roomAdminIds:List<String> = emptyList(),onOpenProfile:(ActiveUserNative)->Unit={},onCopyUserId:(String)->Unit={},roomSocket:Socket?=null) {
    val context = LocalContext.current
    val profileRefreshScope = rememberCoroutineScope()
    var selectedOnline by remember(initialOnline) { mutableStateOf(initialOnline) }
    
    var period by remember { mutableStateOf("daily") }
    var entries by remember { mutableStateOf(emptyList<CupEntry>()) }
    var mine by remember { mutableStateOf<CupEntry?>(null) }
    var loading by remember { mutableStateOf(true) }
    // Every period/room request gets a bounded wait. A missed socket snapshot must
    // never leave the sheet displaying an endless spinner.
    var snapshotRevision by remember { mutableIntStateOf(0) }
    LaunchedEffect(roomId, period, roomSocket) {
        loading = true
        val requestedRevision = snapshotRevision
        kotlinx.coroutines.delay(8_000L)
        if (snapshotRevision == requestedRevision) loading = false
    }

    // The Room Cup bootstrap also returns the room roster when Online Users
    // is selected, so opening this sheet needs only one initial Socket.IO request.
    // RoomPage's existing room_presence push keeps joins/leaves live afterwards.

    
    // Swipe state handle karne ke liye
    var swipeOffset by remember { mutableFloatStateOf(0f) }
    
    // One authoritative fetch on entry/period change; subsequent contribution
    // changes are applied directly from the server's Socket.IO payload.
    DisposableEffect(roomSocket, roomId, period, userId) {
        val listener = Emitter.Listener { args ->
            val event = args.firstOrNull() as? JSONObject ?: return@Listener
            if (event.optInt("schemaVersion") != 1 || event.optString("action") != "room_cup_updated") return@Listener
            val payload = event.optJSONObject("payload") ?: return@Listener
            if (payload.optString("roomId") != roomId) return@Listener
            val senderId = payload.optString("senderId").trim()
            val amount = payload.optLong("amount", 0L).coerceAtLeast(0L)
            // Ignore incomplete legacy notifications. New contribution events carry
            // the committed sender delta and update this list directly without HTTP.
            if (senderId.isBlank() || amount <= 0L) return@Listener
            val aliasesJson = payload.optJSONArray("senderAliases")
            val aliases = buildSet {
                add(senderId)
                for (i in 0 until (aliasesJson?.length() ?: 0)) {
                    aliasesJson?.optString(i)?.trim()?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
            val giftCount = payload.optLong("giftCount", 0L).coerceAtLeast(0L)
            val existingIndex = entries.indexOfFirst { it.id in aliases }
            val updated = if (existingIndex >= 0) {
                val old = entries[existingIndex]
                old.copy(
                    name = payload.optString("senderName").ifBlank { old.name },
                    image = payload.optString("senderImage").ifBlank { old.image },
                    coins = old.coins + amount,
                    giftCount = old.giftCount + giftCount,
                    level = payload.optInt("level", old.level),
                    gender = payload.optString("gender").ifBlank { old.gender }
                )
            } else {
                CupEntry(
                    id = senderId,
                    name = payload.optString("senderName").ifBlank { "User" },
                    image = payload.optString("senderImage"),
                    coins = amount,
                    rank = 0,
                    level = payload.optInt("level").coerceAtLeast(0),
                    gender = payload.optString("gender"),
                    giftCount = giftCount
                )
            }
            val next = entries.filterNot { it.id in aliases || it.id == senderId } + updated
            entries = next.sortedWith(compareByDescending<CupEntry> { it.coins }.thenByDescending { it.giftCount })
                .take(100).mapIndexed { index, entry -> entry.copy(rank = index + 1) }
            if (userId in aliases || mine?.id?.let { it in aliases } == true) mine = updated
        }
        val snapshotListener = Emitter.Listener { args ->
            val event = args.firstOrNull() as? JSONObject ?: return@Listener
            if (event.optInt("schemaVersion") != 1 || event.optString("action") != "room_cup_snapshot") return@Listener
            val payload = event.optJSONObject("payload") ?: return@Listener
            if (payload.optString("roomId") != roomId || payload.optString("period") != period) return@Listener
            val array = payload.optJSONArray("leaderboard") ?: JSONArray()
            fun parseSnapshotEntry(o: JSONObject): CupEntry {
                fun firstNonBlank(vararg keys: String): String =
                    keys.asSequence().map { o.optString(it, "").trim() }
                        .firstOrNull { it.isNotBlank() && it != "null" && !it.equals("undefined", true) }.orEmpty()
                return CupEntry(
                    firstNonBlank("userId", "accountId", "uid", "id"),
                    firstNonBlank("name", "displayName", "userName").ifBlank { "User" },
                    firstNonBlank("image", "dp", "avatar", "avatarUrl", "photoURL", "photoUrl", "profileImage", "imageUrl"),
                    o.optLong("coins", o.optLong("amount", 0L)), o.optInt("rank"),
                    zyoraPublicLevel(o).coerceAtLeast(0), firstNonBlank("gender", "sex"),
                    o.optLong("giftCount", o.optLong("count", o.optLong("quantity", 0L)))
                )
            }
            val snapshotEntries = (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let(::parseSnapshotEntry) }
            entries = snapshotEntries
            mine = payload.optJSONObject("currentUser")?.let(::parseSnapshotEntry)
            snapshotRevision++

            // Weekly snapshots can contain an older avatar URL than the user's
            // current Public Profile. Reconcile visible leaderboard identities from
            // the authoritative Public Profile bundle, then replace only nonblank DPs.
            if (period == "weekly" && snapshotEntries.isNotEmpty()) {
                profileRefreshScope.launch {
                    val limiter = kotlinx.coroutines.sync.Semaphore(4)
                    val refreshed = kotlinx.coroutines.coroutineScope {
                        snapshotEntries.take(20).map { entry ->
                            async(Dispatchers.IO) {
                                limiter.withPermit {
                                    val target = TargetUser(
                                        id = entry.id, uid = entry.id, accountId = entry.id,
                                        displayAccountNumber = entry.id, name = entry.name,
                                        photo = entry.image, image = entry.image
                                    )
                                    val profile = runCatching {
                                        ProfilePersistence.loadPublicProfileBundle(target)
                                            ?.optJSONObject("user")
                                    }.getOrNull()
                                    val latestImage = profile?.let {
                                        roomCupProfileField(
                                            it, "image", "avatar", "photoURL", "photoUrl",
                                            "photo", "profileImage", "imageUrl", "dp"
                                        )
                                    }.orEmpty()
                                    entry.id to latestImage
                                }
                            }
                        }.awaitAll().toMap()
                    }
                    entries = entries.map { entry ->
                        val latestImage = refreshed[entry.id].orEmpty()
                        if (latestImage.isNotBlank() && latestImage != entry.image) {
                            entry.copy(image = latestImage)
                        } else entry
                    }
                    mine = mine?.let { current ->
                        val latestImage = refreshed[current.id].orEmpty()
                        if (latestImage.isNotBlank() && latestImage != current.image) current.copy(image = latestImage) else current
                    }
                }
            }
            // Share the exact Room Cup weekly total with Room Support.
            // This is a local read-through cache; no extra network request is made.
            if (period == "weekly" && payload.has("totalRoomCoins") && !payload.isNull("totalRoomCoins")) {
                context.getSharedPreferences("zyora_room_cup_weekly_cache", android.content.Context.MODE_PRIVATE)
                    .edit()
                    .putLong("weekly_room_coins_$roomId", payload.optLong("totalRoomCoins", 0L).coerceAtLeast(0L))
                    .apply()
            }
            loading = false
        }
        // Initial Room Cup data is fetched once over HTTP; live gift deltas
        // continue through the existing universal Socket.IO event below.
        profileRefreshScope.launch {
            runCatching { loadRoomCupHttpSnapshot(roomId, period, userId) }
                .onSuccess { payload ->
                    snapshotListener.call(JSONObject()
                        .put("schemaVersion", 1)
                        .put("action", "room_cup_snapshot")
                        .put("payload", payload))
                }
                .onFailure { loading = false }
        }
        roomSocket?.on("zyora_universal_event", listener)
        roomSocket?.on("zyora_universal_event", snapshotListener)
        onDispose {
            roomSocket?.off("zyora_universal_event", listener)
            roomSocket?.off("zyora_universal_event", snapshotListener)
        }
    }
    
    // Contribution rows and current-user totals arrive from room_cup_snapshot;
    // committed gift deltas are applied from room_cup_updated. No HTTP refresh.
        val clock=remember{SimpleDateFormat("HH:mm",Locale.getDefault()).apply{timeZone=TimeZone.getTimeZone("GMT+05:30")}}
    var now by remember{mutableStateOf(clock.format(Date()))}
    LaunchedEffect(Unit){while(true){now=clock.format(Date());kotlinx.coroutines.delay(30000)}}
    
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.38f)).clickable{onClose()},contentAlignment=Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .fillMaxHeight(.62f)
                .clip(RoundedCornerShape(topStart=15.dp,topEnd=15.dp))
                .background(Color(0xFF050505))
                .clickable(enabled=false){}
                // Swipe gesture yaha lagaya hai
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (swipeOffset < -40) { // Right to Left Drag
                                if (!selectedOnline) {
                                    if (period == "daily") {
                                        period = "weekly"
                                    } else if (period == "weekly") {
                                        selectedOnline = true
                                    }
                                }
                            } else if (swipeOffset > 40) { // Left to Right Drag (Wapas aane ke liye)
                                if (selectedOnline) {
                                    selectedOnline = false
                                    period = "weekly"
                                } else if (period == "weekly") {
                                    period = "daily"
                                }
                            }
                            swipeOffset = 0f
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            swipeOffset += dragAmount
                        }
                    )
                },
            horizontalAlignment=Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(13.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(34.dp),verticalAlignment=Alignment.CenterVertically) {
                CupTab("Contribution", !selectedOnline) { selectedOnline = false }
                CupTab("Online Users", selectedOnline) { selectedOnline = true }
            }
            Spacer(Modifier.height(16.dp))
            
            if (selectedOnline) {
                val visibleUsers = remember(roomUsers,roomOwnerId) { roomUsers.filter { it.accountId.isNotBlank() }.distinctBy { it.accountId }.sortedWith(compareBy<ActiveUserNative> { if(it.accountId==roomOwnerId) 0 else 1 }.thenBy { it.name.lowercase() }) }
                // Presence/name/avatar come from the live room roster. Gender and country
                // are resolved from each user's authoritative Public Profile, with a
                // short local cache so 2.5s roster updates never trigger repeated lookups.
                var publicIdentityByUser by remember(roomId) {
                    mutableStateOf<Map<String, RoomCupPublicIdentity>>(emptyMap())
                }
                LaunchedEffect(roomId, selectedOnline, visibleUsers.map { it.accountId }) {
                    if (selectedOnline) {
                        val unresolved = visibleUsers.filter { user ->
                            // A partial result is still a valid cached resolution; do not
                            // refetch it on every 2.5-second room roster update.
                            RoomCupPublicIdentityCache.get(context, user.accountId) == null
                        }
                        val resolved = kotlinx.coroutines.coroutineScope {
                            val limiter = kotlinx.coroutines.sync.Semaphore(4)
                            unresolved.map { user ->
                                async(Dispatchers.IO) {
                                    limiter.withPermit {
                                        user.accountId to loadRoomCupPublicIdentity(context, user)
                                    }
                                }
                            }.awaitAll().toMap()
                        }
                        val cached = visibleUsers.mapNotNull { user ->
                            RoomCupPublicIdentityCache.get(context, user.accountId)?.let { user.accountId to it }
                        }.toMap()
                        publicIdentityByUser = cached + resolved
                    }
                }
                val displayUsers = visibleUsers.map { incoming ->
                    val identity = publicIdentityByUser[incoming.accountId]
                    incoming.copy(
                        image = incoming.image.ifBlank {
                            identity?.image?.takeIf { it.isNotBlank() }
                                ?: if (incoming.accountId == userId) userImage else incoming.image
                        },
                        gender = identity?.gender?.ifBlank { incoming.gender } ?: incoming.gender,
                        country = identity?.country?.ifBlank { incoming.country } ?: incoming.country
                    )
                }
                LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    itemsIndexed(displayUsers,key={_,u->u.accountId}) { _,u ->
                        Row(Modifier.fillMaxWidth().clickable { onOpenProfile(u) }.padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically) {
                            if (u.image.isNotBlank()) AsyncImage(model=u.image,contentDescription=u.name,modifier=Modifier.size(38.dp).clip(CircleShape),contentScale=ContentScale.Crop) else DefaultUserAvatarIcon(modifier=Modifier.size(38.dp).clip(CircleShape))
                            Column(Modifier.weight(1f).padding(start=9.dp)) {
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                                    Text(u.name.ifBlank{"User"},color=Color.White,fontSize=13.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                                    if(u.accountId==roomOwnerId) AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_235537.png",contentDescription="Owner",modifier=Modifier.width(40.dp).height(18.dp),contentScale=ContentScale.Fit)
                                    else if(u.accountId in roomAdminIds) AsyncImage(model=ROOM_ADMIN_TAG,contentDescription="Room Admin",modifier=Modifier.width(36.dp).height(16.dp),contentScale=ContentScale.Fit)
                                }
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                    val gender = u.gender
                                    if(gender.isNotBlank()) {
                                        val isFemale = gender.equals("female", true) || gender.equals("f", true) || gender == "♀"
                                        Box(Modifier.size(18.dp).clip(CircleShape).background(if(isFemale) Color(0xFFEC4899) else Color(0xFF3B82F6)),contentAlignment=Alignment.Center) {
                                            CustomGenderIcon(isFemale=isFemale,modifier=Modifier.size(8.dp))
                                        }
                                    }
                                    val country = u.country.trim()
                                    if(country.isNotBlank()) {
                                        CountryFlagImage(country, Modifier.size(18.dp, 12.dp))
                                    }
                                }
                            }
                        }
                    }
                    if(visibleUsers.isEmpty()) item { Text("No active users",Modifier.fillMaxWidth().padding(18.dp),color=Color.White.copy(alpha=.65f),fontSize=12.sp,textAlign=TextAlign.Center) }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(horizontal=13.dp),verticalAlignment=Alignment.CenterVertically) {
                    Row(Modifier.width(150.dp).height(34.dp).clip(CircleShape).background(Color(0xFF242424)).padding(3.dp)) {
                        CupPeriod("Daily", period == "daily", Modifier.weight(1f)) { period = "daily" }
                        CupPeriod("Weekly", period == "weekly", Modifier.weight(1f)) { period = "weekly" }
                    }
                    Spacer(Modifier.weight(1f))
                    Text("$now (GMT+5:30)",color=Color.LightGray,fontSize=10.sp)
                }
                Spacer(Modifier.height(12.dp))
                
                if(loading) Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center){Text("Loading...",color=Color.Gray,fontSize=12.sp)}
                else if(entries.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(),contentAlignment=Alignment.Center) {
                    Column(horizontalAlignment=Alignment.CenterHorizontally) {
                        AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_0000000047308211a02722299d1fda2e.png",contentDescription="No data",modifier=Modifier.size(75.dp),contentScale=ContentScale.Fit)
                        Spacer(Modifier.height(8.dp))
                        Text("No data.",color=Color.Gray,fontSize=12.sp)
                    }
                } else LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(horizontal=14.dp,vertical=4.dp),verticalArrangement=Arrangement.spacedBy(13.dp)) {
                    itemsIndexed(entries.take(20),key={_,e->e.id}){index,e->
                        val avatarRequest = remember(e.id, e.image) {
                            ImageRequest.Builder(context)
                                .data(e.image)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.DISABLED)
                                .build()
                        }
                        Row(Modifier.fillMaxWidth().height(46.dp),verticalAlignment=Alignment.CenterVertically) {
                            when(index){
                                0->AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261117_190736.jpg",contentDescription="Rank 1",modifier=Modifier.size(25.dp),contentScale=ContentScale.Fit)
                                1->AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261117_190720.jpg",contentDescription="Rank 2",modifier=Modifier.size(25.dp),contentScale=ContentScale.Fit)
                                2->AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261117_190658.jpg",contentDescription="Rank 3",modifier=Modifier.size(25.dp),contentScale=ContentScale.Fit)
                                else->Text("${index+1}",Modifier.width(25.dp),color=Color.White,fontSize=14.sp,textAlign=TextAlign.Center)
                            }
                            AsyncImage(model=avatarRequest.takeIf { e.image.isNotBlank() } ?: "https://zyora-group-voice-chat.onrender.com/default-avatar.png",contentDescription=e.name,modifier=Modifier.padding(start=9.dp).size(38.dp).clip(CircleShape),contentScale=ContentScale.Crop)
                            Column(Modifier.weight(1f).padding(start=9.dp),verticalArrangement=Arrangement.Center) {
                                Text(e.name,color=Color.White,fontSize=12.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                                    val gender = e.gender.trim()
                                    if (gender.isNotBlank()) {
                                        val isFemale = gender.equals("female", true) || gender.equals("f", true) || gender == "♀"
                                        Box(Modifier.size(18.dp).clip(CircleShape).background(if(isFemale) Color(0xFFEC4899) else Color(0xFF3B82F6)),contentAlignment=Alignment.Center) {
                                            CustomGenderIcon(isFemale=isFemale,modifier=Modifier.size(8.dp))
                                        }
                                    }
                                    AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/" + zyoraLevelBadgeAsset(e.level),contentDescription="Level",modifier=Modifier.width(36.dp).height(16.dp),contentScale=ContentScale.FillBounds,colorFilter=zyoraLevelColorFilter(e.level))
                                    Text("Lv." + e.level,color=Color.White,fontSize=if(e.level >= 10) 6.sp else 7.sp,fontWeight=FontWeight.Normal,letterSpacing=if(e.level >= 10) (-0.5).sp else 0.sp,modifier=Modifier.offset(x=if(e.level >= 10) (-25).dp else (-24).dp))
                                }
                            }
                            Text(formatRoomCupTotal(e.coins),color=Color.White,fontSize=12.sp,fontWeight=FontWeight.SemiBold,maxLines=1,softWrap=false,overflow=TextOverflow.Clip,textAlign=TextAlign.End,modifier=Modifier.width(58.dp))
                            AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000e56882119c217d508b6733dc.png",contentDescription="Coins",modifier=Modifier.padding(start=4.dp).size(17.dp),contentScale=ContentScale.Fit)
                        }
                    }
                }
                
                // Ye dekh 50% (0.50f) Blue karke uske baad Black mix kar diya
                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(0.0f to Color(0xFF1E88E5), 0.50f to Color.Black, 1.0f to Color.Black)).padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
                    
                    // BOTTOM RANK LOGIC - Image for 1, 2, 3
                    val myRank = mine?.rank ?: 0
                    if (myRank in 1..3) {
                        when (myRank) {
                            1 -> AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261117_190736.jpg",contentDescription="Rank 1",modifier=Modifier.width(28.dp).padding(end=3.dp).height(25.dp),contentScale=ContentScale.Fit)
                            2 -> AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261117_190720.jpg",contentDescription="Rank 2",modifier=Modifier.width(28.dp).padding(end=3.dp).height(25.dp),contentScale=ContentScale.Fit)
                            3 -> AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261117_190658.jpg",contentDescription="Rank 3",modifier=Modifier.width(28.dp).padding(end=3.dp).height(25.dp),contentScale=ContentScale.Fit)
                        }
                    } else {
                        Text(if(myRank>0) "$myRank" else "-",color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold,modifier=Modifier.width(28.dp).padding(end=12.dp))
                    }
                    
                    AsyncImage(model=roomUsers.firstOrNull { it.accountId == userId }?.image?.takeIf { it.isNotBlank() } ?: userImage.takeIf { it.isNotBlank() } ?: ZYORA_DEFAULT_AVATAR_URL,contentDescription=userName,modifier=Modifier.size(42.dp).clip(CircleShape),contentScale=ContentScale.Crop)
                    
                    Column(Modifier.weight(1f).padding(start=10.dp),verticalArrangement=Arrangement.spacedBy(2.dp)) {
                        Text(userName.ifBlank{"User"},color=Color.White,fontSize=14.sp,fontWeight=FontWeight.SemiBold,maxLines=1)
                    }
                    
                    Text(formatRoomCupTotal(mine?.coins ?: 0L),color=Color.White,fontSize=14.sp,fontWeight=FontWeight.Bold,maxLines=1,softWrap=false,overflow=TextOverflow.Clip,modifier=Modifier.widthIn(min=24.dp))
                    AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000e56882119c217d508b6733dc.png",contentDescription="Coins",modifier=Modifier.padding(start=6.dp).size(18.dp),contentScale=ContentScale.Fit)
                }
            }
        }
    }
}

@Composable private fun CupTab(label:String,selected:Boolean,onClick:()->Unit){
    Column(Modifier.clickable{onClick()},horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Text(label,color=if(selected)Color.White else Color.Gray,fontSize=14.sp,fontWeight=if(selected)FontWeight.SemiBold else FontWeight.Normal)
        Box(Modifier.width(30.dp).height(3.dp).clip(CircleShape).background(if(selected)Color.White else Color.Transparent))
    }
}

@Composable private fun CupPeriod(label:String,selected:Boolean,modifier:Modifier,onClick:()->Unit){
    Box(modifier.fillMaxHeight().clip(CircleShape).background(if(selected)Color.White else Color.Transparent).clickable{onClick()},contentAlignment=Alignment.Center) {
        Text(label,color=if(selected)Color.Black else Color.Gray,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
    }
}
