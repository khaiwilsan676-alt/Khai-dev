package com.hurry.voicechat

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val VISITOR_API = "https://zyora-group-voice-chat.onrender.com"
private const val VISITOR_TTL_MS = 7L * 24L * 60L * 60L * 1000L

private fun visitorValue(v: JSONObject, vararg keys: String): String = keys.asSequence()
    .map { v.optString(it, "").trim() }
    .firstOrNull { it.isNotBlank() && !it.equals("null", true) && !it.equals("undefined", true) }
    .orEmpty()

private data class VisitorData(
    val id: String,
    val name: String,
    val gender: String,
    val avatar: String,
    val lastViewedAt: Long,
    val viewCount: Int,
    val uid: String = "",
    val accountId: String = "",
    val country: String = "",
    val countryCode: String = ""
)

private fun processVisitorRows(rows: JSONArray): List<VisitorData> {
    val rawList = (0 until rows.length()).mapNotNull { i ->
        rows.optJSONObject(i)?.let { v ->
            VisitorData(
                visitorValue(v, "id", "accountId", "accountNumber", "uid", "userId"),
                visitorValue(v, "name", "displayName", "userName").ifBlank { "User" },
                visitorValue(v, "gender", "sex"),
                visitorValue(
                    v, "avatar", "image", "dp", "photo", "photoURL", "photoUrl",
                    "avatarUrl", "profileImage", "profileImageUrl", "profile_image",
                    "imageUrl", "picture", "profilePic", "profilePicture", "avatar_url"
                ),
                v.optLong("lastViewedAt", v.optLong("visitedAt", v.optLong("createdAt"))),
                v.optInt("viewCount", 1).coerceAtLeast(1),
                v.optString("uid"),
                v.optString("accountId"),
                v.optString("country", v.optString("countryName")),
                v.optString("countryCode", v.optString("country_code"))
            )
        }
    }
    val cutoff = System.currentTimeMillis() - VISITOR_TTL_MS
    return rawList.filter { it.id.isNotBlank() && it.lastViewedAt >= cutoff }
        .groupBy { it.id }.map { (_, list) ->
            val latest = list.maxByOrNull { it.lastViewedAt } ?: list.first()
            val totalViews = list.sumOf { it.viewCount }
            latest.copy(viewCount = totalViews)
        }.sortedByDescending { it.lastViewedAt }.take(20)
}

private suspend fun loadProfileVisitors(
    context: Context,
    userId: String,
    type: String
): List<VisitorData> = withContext(Dispatchers.IO) {
    if (userId.isBlank()) return@withContext emptyList()
    fun cachedVisitors(): List<VisitorData> {
        val cached = runCatching {
            NativeIndexDatabase(context).loadProfile("visitor_history:" + userId + ":" + type)
        }.getOrNull()
        return processVisitorRows(cached?.optJSONArray("visitors") ?: JSONArray())
    }
    val cached = cachedVisitors()
    runCatching {
        val token = SocketIOConfig.getFirebaseIdToken() ?: error("Please sign in again.")
        val encodedUser = java.net.URLEncoder.encode(userId, "UTF-8")
        val encodedType = java.net.URLEncoder.encode(type, "UTF-8")
        val endpoint = URL("$VISITOR_API/api/profile-visitors?userId=$encodedUser&type=$encodedType&compact=true")
        val connection = ZyoraHttpGateway.openConnection(endpoint).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 10000
            useCaches = false
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Cache-Control", "no-store")
            setRequestProperty("Pragma", "no-cache")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) error("Visitor API HTTP $code")
            val response = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val rows = response.optJSONArray("visitors") ?: JSONArray()
            NativeIndexDatabase(context).saveProfile(
                "visitor_history:" + userId + ":" + type,
                JSONObject().put("visitors", rows).put("updatedAt", System.currentTimeMillis())
            )
            processVisitorRows(rows)
        } finally {
            connection.disconnect()
        }
    }.getOrElse { cached }
}

private fun visitorDate(t: Long) =
    if (t <= 0L) "—" else SimpleDateFormat("dd/MM hh:mm a", Locale.getDefault()).format(Date(t))

private fun visitorRelativeTime(t: Long): String {
    if (t <= 0L) return "—"
    val diffMs = (System.currentTimeMillis() - t).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = diffMs / 3_600_000L
    val days = diffMs / 86_400_000L
    return when {
        mins < 1L -> "Just now"
        mins < 60L -> "$mins mins ago"
        hours < 24L -> "$hours hours ago"
        days >= 30L -> "30+ days ago"
        else -> "$days days ago"
    }
}

val topBlueGradient = Brush.verticalGradient(
    0.0f to Color(0xFF0066FF),
    0.20f to Color(0xFFE5E7EB),
    1.0f to Color(0xFFE5E7EB)
)

private val visitorsBgGradient = Brush.verticalGradient(
    0.0f to Color(0xFFFEF4D5),
    0.55f to Color(0xFFFFF8E5),
    0.85f to Color(0xFFFFFFFF),
    1.0f to Color(0xFFFFFFFF)
)

private val svipButtonGradient = Brush.horizontalGradient(
    colors = listOf(Color(0xFFF6E4B2), Color(0xFFDFBE76))
)

private fun SocialFollowUser.toRoomUser(): RoomUser {
    val identity = accountId.ifBlank { uid.ifBlank { id } }
    return RoomUser(
        id = id.ifBlank { identity },
        uid = uid.ifBlank { identity },
        accountId = identity,
        name = name,
        image = image,
        gender = gender,
        country = country
    )
}

private fun socialCountryFlagUrl(country: String, fallback: String): String {
    val raw = country.trim().ifBlank { fallback.trim() }
    if (raw.isBlank()) return ""
    val code = if (raw.length == 2 && raw.all { it.isLetter() }) raw.lowercase(Locale.ROOT)
    else Locale.getISOCountries().firstOrNull { c ->
        Locale("", c).getDisplayCountry(Locale.ENGLISH).equals(raw, true)
    }?.lowercase(Locale.ROOT).orEmpty()
    return code.takeIf { it.length == 2 }?.let { "https://flagcdn.com/w40/$it.png" }.orEmpty()
}

@Composable
fun FollowPage(
    type: String,
    onBack: () -> Unit,
    onOpenProfile: (RoomUser) -> Unit = {},
    onOpenChat: (String, String, String) -> Unit = { _, _, _ -> }
) {
    if (type.equals("Visitors", true)) {
        VisitorsPage(onBack, onOpenProfile, onOpenChat)
    } else {
        // Keep each destination isolated so switching between Fans/Friends/Following
        // cannot reuse another tab's remembered rows or render it as the default.
        key(type) { OtherSocialPages(type = type, onBack = onBack, onOpenProfile = onOpenProfile) }
    }
}

// -------------------------------------------------------------
// FANS, FRIENDS, FOLLOWING UI
// -------------------------------------------------------------
@Composable
fun OtherSocialPages(type: String, onBack: () -> Unit, onOpenProfile: (RoomUser) -> Unit = {}) {
    val socialPage = type in setOf("Followers", "Fans", "Following")
    val listType = if (type.equals("Followers", true) || type.equals("Fans", true)) "fans" else "following"

    Column(
        Modifier
            .fillMaxSize()
            .background(topBlueGradient)
            .statusBarsPadding()
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp)
        ) {
            Icon(
                imageVector = Icons.Default.ArrowBack,
                contentDescription = "Back",
                tint = Color(0xFF222222),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .clickable { onBack() }
            )

            Text(
                text = if (type.equals("Fans", true)) "Followers" else type,
                fontSize = 20.sp,
                fontWeight = FontWeight.Normal,
                color = Color(0xFF111827),
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (socialPage) {
            val context = LocalContext.current
            val prefs = remember(context) { context.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE) }
            val myId = prefs.getString("accountId", "").orEmpty().ifBlank { prefs.getString("uid", "").orEmpty() }
            var rows by remember(type, myId) { mutableStateOf(emptyList<SocialFollowUser>()) }
            var loading by remember(type, myId) { mutableStateOf(true) }
            var listError by remember(type, myId) { mutableStateOf(false) }
            LaunchedEffect(type, myId) {
                // Render a valid local snapshot immediately. Only show the centered
                // loader when there is no usable cached list for this destination.
                rows = withContext(Dispatchers.IO) {
                    SocialFollowApi.cachedList(context, myId, listType)
                }
                loading = rows.isEmpty()
                try {
                    rows = SocialFollowApi.list(
                        context, myId, listType, forceRefresh = false,
                        onRows = { pageRows ->
                            if (pageRows.isNotEmpty()) {
                                rows = pageRows
                                loading = false
                            }
                        }
                    )
                    listError = withContext(Dispatchers.IO) { SocialFollowApi.listFailed(context, myId, listType) }
                } finally {
                    loading = false
                }
            }
            val followScope = rememberCoroutineScope()
            DisposableEffect(type, myId) {
                if (myId.isBlank()) return@DisposableEffect onDispose { }
                val visitorOptions = IO.Options().apply { transports = arrayOf("websocket"); reconnection = true; reconnectionAttempts = Int.MAX_VALUE }
                val socket = SocketIOConfig.acquireSharedSocket("core-events", visitorOptions)
                val listener = Emitter.Listener { args ->
                    val event = args.firstOrNull() as? JSONObject ?: return@Listener
                    val targetMatches = event.optString("targetUid") == myId ||
                        (event.optJSONArray("targetAliases")?.let { aliases ->
                            (0 until aliases.length()).any { aliases.optString(it) == myId }
                        } ?: false)
                    val followerMatches = event.optString("followerId") == myId ||
                        (event.optJSONArray("followerAliases")?.let { aliases ->
                            (0 until aliases.length()).any { aliases.optString(it) == myId }
                        } ?: false)
                    val affected = when (listType) {
                        "fans" -> targetMatches
                        "following" -> followerMatches
                        "friends" -> targetMatches || followerMatches
                        else -> false
                    }
                    if (affected) followScope.launch {
                        // The event carries the committed relationship and profile row.
                        // Apply it to the local snapshot directly; never follow a live
                        // Socket.IO event with another HTTP list request.
                        val immediate = withContext(Dispatchers.IO) {
                            SocialFollowApi.applyFollowEvent(context, myId, listType, event)
                        }
                        if (immediate != null) {
                            rows = immediate
                            listError = false
                        }
                    }
                }
                socket.on("follow_updated", listener)
                socket.connect()
                onDispose {
                    socket.off("follow_updated", listener)
                    SocketIOConfig.releaseSharedSocket("core-events", socket)
                }
            }
            when {
                // No blocking three-dot loading card. First fetched rows appear
                // immediately; while the first page is in flight keep the list area quiet.
                loading -> Spacer(Modifier.fillMaxSize())
                listError && rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Unable to load. Tap to retry",
                        color = Color(0xFF6B7280),
                        fontSize = 14.sp,
                        modifier = Modifier.clickable {
                            followScope.launch {
                                loading = true
                                rows = SocialFollowApi.list(context, myId, listType, forceRefresh = true)
                                listError = withContext(Dispatchers.IO) { SocialFollowApi.listFailed(context, myId, listType) }
                                loading = false
                            }
                        }
                    )
                }
                rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(bottom = 48.dp)
                    ) {
                        AsyncImage(
                            model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_0000000047308211a02722299d1fda2e.png",
                            contentDescription = "No data",
                            modifier = Modifier.size(50.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("No data", fontSize = 14.sp, color = Color(0xFF9CA3AF))
                    }
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    items(rows, key = { it.id }) { person ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = person.image.takeIf { it.isNotBlank() },
                                contentDescription = person.name,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color.LightGray)
                                    .clickable { onOpenProfile(person.toRoomUser()) },
                                contentScale = ContentScale.Crop
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    person.name,
                                    color = Color(0xFF111827),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                val genderValue = person.gender.trim()
                                val isMale = genderValue.equals("male", true) ||
                                    genderValue.equals("m", true) || genderValue == "♂"
                                val isFemale = genderValue.equals("female", true) ||
                                    genderValue.equals("f", true) || genderValue == "♀"
                                val countryName = person.country.ifBlank {
                                    person.countryFlag.takeUnless { it.startsWith("http", true) }.orEmpty()
                                }
                                if (isMale || isFemale || countryName.isNotBlank() || person.countryFlag.startsWith("http", true)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(top = 4.dp)
                                    ) {
                                        if (isMale || isFemale) {
                                            Box(
                                                Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .background(if (isMale) Color(0xFF3B82F6) else Color(0xFFFF5874)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                CustomGenderIcon(isFemale = isFemale, modifier = Modifier.size(9.dp))
                                            }
                                        }
                                        if (countryName.isNotBlank()) {
                                            if (isMale || isFemale) Spacer(Modifier.width(7.dp))
                                            CountryFlagImage(countryName, Modifier.size(18.dp, 12.dp))
                                            Spacer(Modifier.width(5.dp))
                                            Text(countryName, color = Color(0xFF6B7280), fontSize = 12.sp, maxLines = 1)
                                        } else if (person.countryFlag.startsWith("http", true)) {
                                            if (isMale || isFemale) Spacer(Modifier.width(7.dp))
                                            AsyncImage(
                                                model = person.countryFlag,
                                                contentDescription = "Country flag",
                                                modifier = Modifier.size(18.dp, 12.dp),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FriendsCanvas(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val ink = Color(0xFFB0B5BD)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4.dp.toPx())
        drawCircle(
            ink,
            radius = size.minDimension * 0.12f,
            center = androidx.compose.ui.geometry.Offset(size.width * 0.35f, size.height * 0.35f),
            style = stroke
        )
        drawArc(
            ink,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.15f, size.height * 0.55f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.4f, size.height * 0.4f),
            style = stroke
        )
        drawCircle(
            ink,
            radius = size.minDimension * 0.12f,
            center = androidx.compose.ui.geometry.Offset(size.width * 0.65f, size.height * 0.35f),
            style = stroke
        )
        drawArc(
            ink,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.45f, size.height * 0.55f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.4f, size.height * 0.4f),
            style = stroke
        )
    }
}

@Composable
fun FansCanvas(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val ink = Color(0xFFB0B5BD)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4.dp.toPx())
        drawCircle(
            ink,
            radius = size.minDimension * 0.13f,
            center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 0.31f),
            style = stroke
        )
        drawArc(
            ink,
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.17f, size.height * 0.36f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.66f, size.height * 0.53f),
            style = stroke
        )
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(size.width * 0.75f, size.height * 0.20f)
            lineTo(size.width * 0.80f, size.height * 0.10f)
            lineTo(size.width * 0.85f, size.height * 0.20f)
            lineTo(size.width * 0.95f, size.height * 0.25f)
            lineTo(size.width * 0.85f, size.height * 0.30f)
            lineTo(size.width * 0.80f, size.height * 0.40f)
            lineTo(size.width * 0.75f, size.height * 0.30f)
            lineTo(size.width * 0.65f, size.height * 0.25f)
            close()
        }
        drawPath(path, ink, style = stroke)
    }
}

@Composable
fun FollowingCanvas(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val ink = Color(0xFFB0B5BD)
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4.dp.toPx())
        drawCircle(
            ink,
            radius = size.minDimension * 0.13f,
            center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height * 0.31f),
            style = stroke
        )
        drawArc(
            ink,
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.17f, size.height * 0.36f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.66f, size.height * 0.53f),
            style = stroke
        )
        drawLine(
            ink,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.75f, size.height * 0.25f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.95f, size.height * 0.25f),
            strokeWidth = 2.4.dp.toPx()
        )
        drawLine(
            ink,
            start = androidx.compose.ui.geometry.Offset(size.width * 0.85f, size.height * 0.15f),
            end = androidx.compose.ui.geometry.Offset(size.width * 0.85f, size.height * 0.35f),
            strokeWidth = 2.4.dp.toPx()
        )
    }
}

// -------------------------------------------------------------
// VISITORS UI (API + SOCKET LOGIC SAME, UPDATED DESIGN)
// -------------------------------------------------------------
@Composable
fun VisitorsPage(
    onBack: () -> Unit,
    onOpenProfile: (RoomUser) -> Unit = {},
    onOpenChat: (String, String, String) -> Unit = { _, _, _ -> },
    onEnableSvip: () -> Unit = {}
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE) }
    val myId = remember(prefs) {
        prefs.getString("accountId", "").orEmpty()
            .ifBlank { prefs.getString("uid", "").orEmpty() }
            .ifBlank { prefs.getString("id", "").orEmpty() }
    }

    var rows by remember { mutableStateOf<List<VisitorData>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val isScrolled by remember {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 8
        }
    }
    val headerBgColor by animateColorAsState(
        targetValue = if (isScrolled) Color.White else Color.Transparent,
        animationSpec = tween(durationMillis = 180),
        label = "visitorsHeaderBg"
    )

    LaunchedEffect(myId) {
        val type = "received"
        val cachedRows = withContext(Dispatchers.IO) {
            NativeIndexDatabase(context)
                .loadProfile("visitor_history:" + myId + ":" + type)
                ?.optJSONArray("visitors")
        }
        if (cachedRows != null) {
            rows = processVisitorRows(cachedRows)
        }
        loading = rows.isEmpty()
        rows = loadProfileVisitors(context, myId, type)
        loading = false
    }

    DisposableEffect(myId) {
        if (myId.isBlank()) return@DisposableEffect onDispose { }
        val visitorOptions = IO.Options().apply { transports = arrayOf("websocket"); reconnection = true; reconnectionAttempts = Int.MAX_VALUE }
        val live = SocketIOConfig.acquireSharedSocket("core-events", visitorOptions)
        val listener = Emitter.Listener { args ->
            val event = args.firstOrNull() as? JSONObject
            val visitor = event?.optJSONObject("visitor")
            val profileAliases = event?.optJSONArray("profileAliases")
            val ownIdentityAliases = setOf(
                myId,
                prefs.getString("uid", "").orEmpty(),
                prefs.getString("id", "").orEmpty()
            ).filter { it.isNotBlank() }.toSet()
            val matchesCurrentProfile = event != null && (
                ownIdentityAliases.contains(event.optString("profileId")) ||
                    (0 until (profileAliases?.length() ?: 0)).any { index ->
                        ownIdentityAliases.contains(profileAliases?.optString(index).orEmpty())
                    }
                )
            if (visitor != null && matchesCurrentProfile) scope.launch {
                withContext(Dispatchers.IO) {
                    val key = "visitor_history:" + myId + ":received"
                    val db = NativeIndexDatabase(context)
                    val root = db.loadProfile(key) ?: JSONObject().put("visitors", JSONArray())
                    val list = root.optJSONArray("visitors") ?: JSONArray()
                    val visitorId = visitorValue(visitor, "id", "accountId", "accountNumber", "uid", "userId")
                    val now = event.optLong("lastViewedAt", System.currentTimeMillis())
                    val visitorAvatar = visitorValue(
                        visitor, "avatar", "image", "dp", "photo", "photoURL", "photoUrl",
                        "avatarUrl", "profileImage", "profileImageUrl", "profile_image",
                        "imageUrl", "picture", "profilePic", "profilePicture", "avatar_url"
                    )
                    val next = JSONArray()
                    var matched = false
                    for (i in 0 until list.length()) {
                        val old = list.optJSONObject(i) ?: continue
                        if (old.optString("id") == visitorId) {
                            next.put(
                                JSONObject(old.toString())
                                    .put("name", visitor.optString("name", old.optString("name", "User")))
                                    .put("avatar", visitorAvatar.ifBlank { old.optString("avatar") })
                                    .put("gender", visitor.optString("gender", old.optString("gender")))
                                    .put("uid", visitor.optString("uid", old.optString("uid")))
                                    .put("accountId", visitor.optString("accountId", old.optString("accountId")))
                                    .put("country", visitor.optString("country", old.optString("country")))
                                    .put("countryCode", visitor.optString("countryCode", old.optString("countryCode")))
                                    .put("lastViewedAt", now)
                                    .put("viewCount", old.optInt("viewCount", 1).coerceAtLeast(1) + 1)
                            )
                            matched = true
                        } else if (next.length() < 19) next.put(old)
                    }
                    if (!matched) next.put(
                        0,
                        JSONObject()
                            .put("id", visitorId)
                            .put("name", visitor.optString("name", "User"))
                            .put("avatar", visitorAvatar)
                            .put("gender", visitorValue(visitor, "gender", "sex"))
                            .put("uid", visitor.optString("uid"))
                            .put("accountId", visitor.optString("accountId"))
                            .put("country", visitor.optString("country"))
                            .put("countryCode", visitor.optString("countryCode"))
                            .put("lastViewedAt", now)
                            .put("viewCount", 1)
                    )
                    db.saveProfile(key, JSONObject().put("visitors", next))
                    rows = processVisitorRows(next)
                }
            }
        }
        live.on("profile_visitor_updated", listener)
        live.on(Socket.EVENT_CONNECT) {
            live.emit(
                "register",
                JSONObject()
                    .put("userId", prefs.getString("uid", "").orEmpty().ifBlank { myId })
                    .put("accountId", myId)
                    .put("deviceName", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            )
        }
        live.connect()
        onDispose {
            live.off("profile_visitor_updated", listener)
            SocketIOConfig.releaseSharedSocket("core-events", live)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(visitorsBgGradient)
    ) {
        Column(Modifier.fillMaxSize()) {
            // Sticky Header: Top par cream blend, scroll hone par solid white (2nd image jaisa)
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(headerBgColor)
                    .statusBarsPadding()
                    .height(52.dp)
                    .padding(horizontal = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(40.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onBack
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowLeft,
                        contentDescription = "Back",
                        tint = Color(0xFF1F2937),
                        modifier = Modifier.size(30.dp)
                    )
                }

                Text(
                    text = "Visitors",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF1F2937),
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            when {
                loading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = 120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Color(0xFFDFBE76))
                }

                rows.isEmpty() -> Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = 120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No visitors yet",
                        color = Color(0xFF9CA3AF),
                        fontSize = 14.sp
                    )
                }

                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 135.dp
                    )
                ) {
                    items(rows, key = { it.id }) { visitor ->
                        VisitorItemRow(v = visitor)
                    }
                }
            }
        }

        // Bottom Sticky "Enable SVIP" Section (3rd image jaisa)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.28f to Color(0xE6FFFFFF),
                        1.0f to Color.White
                    )
                )
                .navigationBarsPadding()
                .padding(top = 24.dp, bottom = 18.dp, start = 24.dp, end = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(CircleShape)
                    .background(svipButtonGradient)
                    .clickable { onEnableSvip() },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Enable SVIP",
                    color = Color(0xFF5D4316),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "You can view more content after obtaining SVIP.",
                color = Color(0xFF9CA3AF),
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun VisitorItemRow(v: VisitorData) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Blurred Circular Avatar
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFFE5E7EB))
        ) {
            AsyncImage(
                model = v.avatar.takeIf { it.isNotBlank() }
                    ?: "https://zyora-group-voice-chat.onrender.com/default-avatar.png",
                contentDescription = "Avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(10.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        // Blurred Name + Gender Pill Badge (neeche, 1st image layout)
        Column(
            modifier = Modifier
                .weight(1f)
                .blur(8.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = v.name,
                color = Color(0xFF222222),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (v.gender.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                val male = v.gender.equals("male", true) ||
                    v.gender.equals("m", true) ||
                    v.gender == "♂"
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .widthIn(min = 26.dp)
                        .height(17.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (male) Color(0xFF5DA8F6) else Color(0xFFFF6CA8))
                        .padding(horizontal = 7.dp)
                ) {
                    Text(
                        text = if (male) "♂" else "♀",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        style = TextStyle(
                            platformStyle = PlatformTextStyle(
                                includeFontPadding = false
                            )
                        )
                    )
                }
            }
        }

        Spacer(Modifier.width(10.dp))

        // Right Side: Relative Time + View Count (1st & 2nd image jaisa)
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = visitorRelativeTime(v.lastViewedAt),
                color = Color(0xFF6B655B),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (v.viewCount == 1) "1 time" else "${v.viewCount} times",
                color = Color(0xFFA8A29E),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}
