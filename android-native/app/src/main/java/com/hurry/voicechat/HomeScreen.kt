package com.hurry.voicechat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.basicMarquee

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import org.json.JSONObject
import org.json.JSONArray
import io.socket.client.IO
import io.socket.client.Ack
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.awaitCancellation
import androidx.room.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first

// ═══════════════════════════════════════════════════════
// CONSTANTS
// ═══════════════════════════════════════════════════════
private const val RAW = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"
private val HONOUR_BG = R.drawable.honour_bg
private val CHARM_BG = R.drawable.charm_bg
private val ROOM_BG = R.drawable.room_bg
private val CARD_FRAME = R.drawable.home_card_frame

// Ignore generic fallback URLs from partial room snapshots; they are not a
// replacement for a room's already-confirmed custom image.
private fun isPlaceholderRoomImage(value: String): Boolean {
    val image = value.trim().substringBefore("?").lowercase()
    if (image.isBlank() || image == "null" || image == "undefined") return true
    return image == "/default-avatar.png" || image == "default-avatar.png" ||
        image.endsWith("/default-avatar.png") ||
        image.endsWith("/default-room.png") || image.endsWith("/default_room.png") ||
        image.endsWith("/room-default.png") || image.endsWith("/placeholder.png") ||
        image.endsWith("/file_00000000d0408211a5b096ee1cc2d12a.png")
}

// MePage wala exact gradient
private val MePageTopGradient = androidx.compose.ui.graphics.Brush.verticalGradient(
    0.0f  to Color(0xFF2563EB),
    0.97f to Color(0xFFEFF6FF),
    1.0f  to Color(0xFFF9FAFB)
)

// ═══════════════════════════════════════════════════════
// ROOM DB — INDEXEDDB EQUIVALENT (same file)
// ═══════════════════════════════════════════════════════
@Entity(tableName = "rooms")
data class RoomEntity(
    @PrimaryKey val id: String,
    val name: String,
    val country: String,
    val image: String,
    val accountId: String,
    val createdAt: Long,
    val isLocked: Boolean = false,
    val roomPassword: String? = null,
    val cachedAt: Long = System.currentTimeMillis()
)

@Dao
interface RoomDao {
    @Query("SELECT * FROM rooms ORDER BY createdAt DESC")
    fun getAll(): List<RoomEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(rooms: List<RoomEntity>): List<Long>

    @Query("DELETE FROM rooms")
    fun clearAll(): Int

    @Query("DELETE FROM rooms WHERE id NOT IN (:roomIds)")
    fun deleteMissing(roomIds: List<String>): Int

    @Query("DELETE FROM rooms WHERE id IN (:roomIds)")
    fun deleteRooms(roomIds: List<String>): Int
}

@Database(entities = [RoomEntity::class], version = 2, exportSchema = false)
abstract class HurryDatabase : RoomDatabase() {
    abstract fun roomDao(): RoomDao

    companion object {
        @Volatile private var INSTANCE: HurryDatabase? = null
        fun get(context: Context): HurryDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HurryDatabase::class.java,
                    "hurry_cache.db"
                ).fallbackToDestructiveMigration()
                 .build().also { INSTANCE = it }
            }
    }
}

// Process-wide fast cache: survives HomeScreen being removed during tab changes.
private object NativeRoomMemoryCache {
    var rooms by mutableStateOf<List<HurryRoom>?>(null)
    var liveRoomCounts by mutableStateOf<Map<String, Int>>(emptyMap())
    var lastRefreshAt: Long = 0L
    var refreshInFlight: Boolean = false
}

// Request an immediate server reconciliation after a room is created or its settings are saved
// by the room-management flow; Home itself does not expose pull-to-refresh.
// One process-wide Socket.IO transport shared by Home and every room feature.
// Screens own only their listeners/subscriptions; they must never close this connection.
internal object ZyoraSharedSocket {
    @Volatile private var instance: Socket? = null

    @Synchronized
    fun get(): Socket {
        instance?.let { return it }
        val options = IO.Options().apply {
            transports = arrayOf("websocket")
            reconnection = true
            reconnectionAttempts = Int.MAX_VALUE
            reconnectionDelay = 1_000
            reconnectionDelayMax = 5_000
            timeout = 20_000
        }
        return SocketIOConfig.acquireSharedSocket("core-events", options).also { instance = it }
    }
}

private object NativeRoomCatalogueSocket {
    @Volatile var socket: Socket? = null
    // A catalogue ACK is a full snapshot and may arrive after a newer live delta.
    // Keep a process-wide revision so delayed ACKs cannot roll the UI backwards.
    @Volatile var mutationRevision: Long = 0L
}
internal fun requestHomeRoomRefresh() {
    // One batched HTTP gateway read for the homepage catalogue. Existing room
    // cards stay visible from memory/Room DB while this single request refreshes
    // the canonical snapshot; Socket.IO remains responsible for live deltas.
    // Reconnects within the freshness window reuse the last snapshot instead of
    // repeating the same catalogue request.
    val now = System.currentTimeMillis()
    val shouldRefresh = synchronized(NativeRoomMemoryCache) {
        if (NativeRoomMemoryCache.refreshInFlight ||
            (NativeRoomMemoryCache.lastRefreshAt > 0L && now - NativeRoomMemoryCache.lastRefreshAt < 30_000L)
        ) {
            false
        } else {
            NativeRoomMemoryCache.refreshInFlight = true
            true
        }
    }
    if (!shouldRefresh) return
    val requestedAtRevision = NativeRoomCatalogueSocket.mutationRevision
    Thread({
        var connection: java.net.HttpURLConnection? = null
        try {
            connection = ZyoraHttpGateway.openConnection(
                java.net.URL(SocketIOConfig.BASE_URL.trimEnd('/') + "/api/rooms")
            )
            connection.requestMethod = "GET"
            connection.connectTimeout = 4000
            connection.readTimeout = 6000
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            if (code !in 200..299) throw java.io.IOException("Room catalogue HTTP $code")
            val payload = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val rows = payload.optJSONArray("rooms") ?: payload.optJSONObject("data")?.optJSONArray("rooms") ?: JSONArray()
            val parsed = buildList {
                for (index in 0 until rows.length()) {
                    val item = rows.optJSONObject(index) ?: continue
                    val id = sequenceOf("roomId", "accountId", "id", "_id").map { item.optString(it).trim() }
                        .firstOrNull { it.isNotBlank() && it != "null" } ?: continue
                    val raw = sequenceOf("dp", "roomDp", "Room dp", "image", "roomImage", "imageUrl").map { item.optString(it).trim() }
                        .firstOrNull { !isPlaceholderRoomImage(it) }.orEmpty()
                    val imageVersion = item.optLong("imageUpdatedAt", item.optLong("updatedAt", 1L)).coerceAtLeast(1L)
                    val imageRoomId = item.optString("accountId").ifBlank { id }
                    val image = when {
                        raw.startsWith("data:image/", true) || raw.isBlank() ->
                            SocketIOConfig.BASE_URL.trimEnd('/') + "/api/rooms/image?roomId=" +
                                java.net.URLEncoder.encode(imageRoomId, "UTF-8") + "&v=" + imageVersion
                        raw.startsWith("/") -> SocketIOConfig.BASE_URL.trimEnd('/') + raw
                        else -> raw
                    }
                    val country = sequenceOf("country", "countryName", "countryCode", "country_code", "flag")
                        .map { item.optString(it).trim() }.firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }.orEmpty()
                    add(HurryRoom(id, item.optString("name", item.optString("roomName", "Room")), image,
                        item.optString("announcement", item.optString("message", "")), country,
                        item.optBoolean("isLocked", false), item.optString("accountId", id).ifBlank { id }))
                }
            }.distinctBy { it.id }
            // Publish catalogue state immediately. Image warming is optional and must
            // never sit in front of the first visible Home render on a fresh install.
            Handler(Looper.getMainLooper()).post {
                if (NativeRoomCatalogueSocket.mutationRevision == requestedAtRevision) {
                    val previousById = NativeRoomMemoryCache.rooms.orEmpty().associateBy { it.id }
                    NativeRoomMemoryCache.rooms = parsed.map { incoming ->
                        val previous = previousById[incoming.id]
                        if (isPlaceholderRoomImage(incoming.image) && !previous?.image.isNullOrBlank()) {
                            incoming.copy(image = previous!!.image)
                        } else incoming
                    }
                    NativeRoomMemoryCache.lastRefreshAt = System.currentTimeMillis()
                }
                val warmContext = runCatching { ZyoraApplication.appContext }.getOrNull()
                if (warmContext != null) {
                    Thread({
                        ZyoraStartupWarm.prefetchRoomImages(warmContext, parsed.map { it.image }, limit = 6)
                    }, "zyora-home-image-warm").start()
                }
            }
        } catch (_: Throwable) {
            // Keep the last known-good room catalogue; never blank the homepage
            // because a one-shot refresh is temporarily unavailable.
        } finally {
            connection?.disconnect()
            Handler(Looper.getMainLooper()).post { NativeRoomMemoryCache.refreshInFlight = false }
        }
    }, "zyora-home-catalogue").start()
}

// Exact Leaderboard.kt jaisa avatar URL resolver (same BASE_URL + RAW + placeholder filter)
private fun resolveHomeLeaderboardAvatarUrl(image: String): String =
    image.trim().let { original ->
        val value = original.replace(
            Regex("^https?://(?:zyora-group-voice-chat|zyora-server(?:-[a-z0-9]+)?)\\.onrender\\.com", RegexOption.IGNORE_CASE),
            SocketIOConfig.BASE_URL.trimEnd('/')
        )
        when {
            value.isBlank() || value.equals("null", true) || value.equals("undefined", true) ||
                value.equals("/default-avatar.png", true) || value.equals("default-avatar.png", true) -> ""
            value.startsWith("data:", true) || value.startsWith("content:", true) || value.startsWith("file:", true) -> value
            value.startsWith("http://", true) || value.startsWith("https://", true) -> value
            value.startsWith("/") -> SocketIOConfig.BASE_URL.trimEnd('/') + value
            listOf(
                "api/", "uploads/", "storage/", "user-uploads/", "room-dp/", "user-dp/",
                "room-images/", "profile-images/", "profile-image/", "user-images/", "images/"
            ).any { value.startsWith(it, true) } -> SocketIOConfig.BASE_URL.trimEnd('/') + "/" + value
            else -> RAW + value.removePrefix("/")
        }
    }

// Process-wide avatar cache synced directly with Leaderboard (daily, weekly, monthly).
internal object NativeLeaderboardAvatarCache {
    private const val PREFS = "zyora_home_leaderboard_avatars_v1"
    internal const val LEADERBOARD_SMART_PREFS = "zyora_leaderboard_smart_cache_v1"
    private val validCategories = listOf("honour", "charm", "room")
    private val validPeriods = listOf("daily", "weekly", "monthly")
    private val mainHandler = Handler(Looper.getMainLooper())

    val avatars = mutableStateMapOf<String, List<String>>()
    val periodAvatars = mutableStateMapOf<String, List<String>>()
    var lastRefreshAt: Long = 0L
    var refreshInFlight: Boolean = false

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block()
        else mainHandler.post(block)
    }

    fun cacheKey(category: String, period: String): String =
        "${category.lowercase()}|${period.lowercase()}"

    fun get(category: String, period: String): List<String> {
        val cat = category.lowercase()
        val per = period.lowercase()
        return periodAvatars[cacheKey(cat, per)]
            ?: if (per == "daily") avatars[cat].orEmpty() else emptyList()
    }

    fun hydrate(context: Context) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            validCategories.forEach { category ->
                validPeriods.forEach { period ->
                    val key = cacheKey(category, period)
                    if (periodAvatars[key]?.size != 3) {
                        val raw = prefs.getString(key, null)
                            ?: if (period == "daily") prefs.getString(category, null) else null
                        if (raw != null) {
                            val saved = JSONArray(raw)
                            val values = (0 until saved.length()).map { saved.optString(it).trim() }
                            if (values.size == 3) {
                                runOnMain {
                                    periodAvatars[key] = values
                                    if (period == "daily") avatars[category] = values
                                }
                            }
                        }
                    }
                }
            }
            if (lastRefreshAt <= 0L) lastRefreshAt = prefs.getLong("last_refresh_at", 0L)
        }
        hydrateFromLeaderboardSmartCache(context)
    }

    fun hydrateFromLeaderboardSmartCache(context: Context) {
        validCategories.forEach { category ->
            validPeriods.forEach { period ->
                syncFromLeaderboardSmartCacheKey(context, cacheKey(category, period))
            }
        }
    }

    fun syncFromLeaderboardSmartCacheKey(context: Context, key: String) {
        val parts = key.split("|")
        if (parts.size != 2) return
        val category = parts[0].lowercase()
        val period = parts[1].lowercase()
        if (category !in validCategories || period !in validPeriods) return
        runCatching {
            val smartPrefs = context.applicationContext.getSharedPreferences(LEADERBOARD_SMART_PREFS, Context.MODE_PRIVATE)
            val rawJson = smartPrefs.getString(key, null) ?: return@runCatching
            val root = JSONObject(rawJson)
            val rows = root.optJSONArray("rows") ?: JSONArray()
            val isRoomTab = category == "room"
            val rankedImages = (0 until rows.length()).mapNotNull { index ->
                val item = rows.optJSONObject(index) ?: return@mapNotNull null
                val rank = item.optInt("rank", 0).takeIf { it > 0 } ?: (index + 1)
                if (rank !in 1..3) return@mapNotNull null
                val id = item.optString("id").trim()
                val rawImg = item.optString("image").trim()
                val finalImg = rawImg.ifBlank {
                    if (isRoomTab && id.isNotBlank()) {
                        SocketIOConfig.BASE_URL.trimEnd('/') + "/api/rooms/image?roomId=" +
                            java.net.URLEncoder.encode(id, "UTF-8")
                    } else ""
                }
                rank to finalImg
            }
            syncHomeLeaderboardAvatarCache(context, category, rankedImages, period)
        }
    }

    fun save(context: Context, category: String, values: List<String>, period: String = "daily") {
        val cat = category.lowercase()
        val per = period.lowercase()
        if (cat !in validCategories || per !in validPeriods || values.size != 3) return
        val key = cacheKey(cat, per)
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(key, JSONArray(values).toString())
                .apply {
                    if (per == "daily") putString(cat, JSONArray(values).toString())
                }
                .putLong("last_refresh_at", lastRefreshAt)
                .apply()
        }
    }

    fun saveRefreshTime(context: Context) {
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putLong("last_refresh_at", lastRefreshAt).apply()
        }
    }

    fun reset(context: Context, category: String, period: String = "daily") {
        val cat = category.lowercase()
        val per = period.lowercase()
        if (cat !in validCategories || per !in validPeriods) return
        val key = cacheKey(cat, per)
        val emptySlots = listOf("", "", "")
        runOnMain {
            periodAvatars[key] = emptySlots
            if (per == "daily") avatars[cat] = emptySlots
        }
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove(key)
                .apply {
                    if (per == "daily") remove(cat)
                }
                .apply()
        }
    }

    internal fun applyOrdered(context: Context, category: String, period: String, ordered: List<String>) {
        val cat = category.lowercase()
        val per = period.lowercase()
        val key = cacheKey(cat, per)
        runOnMain {
            if (periodAvatars[key] != ordered) {
                periodAvatars[key] = ordered
            }
            if (per == "daily" && avatars[cat] != ordered) {
                avatars[cat] = ordered
            }
        }
        save(context, cat, ordered, per)
    }
}

/**
 * Shared top-three avatar snapshot for Home cards and the full Leaderboard.
 * Jo Leaderboard me hoga (DP aaye, change ho, ya hat jaye) exact wahi Home cards me reflect hoga.
 */
internal fun syncHomeLeaderboardAvatarCache(
    context: Context,
    category: String,
    rankedImages: List<Pair<Int, String>>,
    period: String = "daily"
) {
    val cat = category.lowercase()
    val per = period.lowercase()
    if (cat !in listOf("honour", "charm", "room")) return
    if (per !in listOf("daily", "weekly", "monthly")) return
    val ranked = rankedImages.filter { it.first in 1..3 }.associate { it.first to it.second.trim() }
    val slotRanks = listOf(2, 1, 3)
    val ordered = slotRanks.map { rank ->
        resolveHomeLeaderboardAvatarUrl(ranked[rank].orEmpty())
    }
    NativeLeaderboardAvatarCache.applyOrdered(context, cat, per, ordered)
}

// Prevent repeated Daily Check-in GETs when Home is recreated during tab navigation.
private object NativeDailyCheckInSyncCache {
    private const val MIN_SYNC_INTERVAL_MS = 150_000L
    private val lastSuccessByUser = mutableMapOf<String, Long>()
    private val inFlightUsers = mutableSetOf<String>()

    @Synchronized
    fun begin(userId: String, now: Long = System.currentTimeMillis()): Boolean {
        val lastSuccess = lastSuccessByUser[userId] ?: 0L
        if (lastSuccess > 0L && now - lastSuccess in 0 until MIN_SYNC_INTERVAL_MS) return false
        if (!inFlightUsers.add(userId)) return false
        return true
    }

    @Synchronized
    fun finish(userId: String, succeeded: Boolean, now: Long = System.currentTimeMillis()) {
        if (succeeded) lastSuccessByUser[userId] = now
        inFlightUsers.remove(userId)
    }
}

// Keeps Discover callback available even when tabs like Me/Message call HurryBottomNav without onDiscover.
private object HurryBottomNavBridge {
    var onDiscover: (() -> Unit)? = null
}

// ═══════════════════════════════════════════════════════
// COUNTRY PILL DATA
// ═══════════════════════════════════════════════════════
private data class CountryPill(
    val country: String?,
    val label: String,
    val value: String
)

private val countryPills = listOf(
    CountryPill(null, "All",          "all"),
    CountryPill("India", "India",        "India"),
    CountryPill("Singapore", "Singapore",    "Singapore"),
    CountryPill("Pakistan", "Pakistan",     "Pakistan"),
    CountryPill("USA", "USA",          "USA"),
    CountryPill("South Africa", "South Africa", "South Africa"),
    CountryPill("Turkey", "Turkey",       "Turkey")
)

fun countryFlag(country: String): String {
    val value = country.trim()
    if (value.isBlank()) return ""
    if (value.length >= 4 &&
        Character.isHighSurrogate(value[0]) && Character.isLowSurrogate(value[1]) &&
        Character.isHighSurrogate(value[2]) && Character.isLowSurrogate(value[3]) &&
        Character.codePointAt(value, 0) in 0x1F1E6..0x1F1FF &&
        Character.codePointAt(value, 2) in 0x1F1E6..0x1F1FF
    ) return value.substring(0, 4)
    val aliases = mapOf(
        "usa" to "US", "us" to "US", "uk" to "GB", "u.k." to "GB",
        "uae" to "AE", "south korea" to "KR", "north korea" to "KP",
        "russia" to "RU", "turkey" to "TR", "türkiye" to "TR",
        "iran" to "IR", "syria" to "SY", "bolivia" to "BO",
        "venezuela" to "VE", "taiwan" to "TW"
    )
    val isoCodes = java.util.Locale.getISOCountries()
    val normalized = value.lowercase()
    val code = aliases[normalized] ?: if (value.length == 2 && value.uppercase() in isoCodes) {
        value.uppercase()
    } else {
        isoCodes.firstOrNull { candidate ->
            java.util.Locale("", candidate).displayCountry.equals(value, ignoreCase = true)
        }
    } ?: return ""
    return buildString {
        code.forEach { ch -> appendCodePoint(0x1F1E6 + (ch.uppercaseChar() - 'A')) }
    }
}

private fun countryMatches(roomCountry: String, selected: String): Boolean {
    if (selected == "all") return true
    return countryFlag(roomCountry) == countryFlag(selected)
}

private fun hasValidatedInternet(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

@Composable
private fun NoInternetPopup(show: Boolean, onDismiss: () -> Unit) {
    if (!show) return
    Dialog(onDismissRequest = onDismiss) {
        Box(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.70f))
                .padding(horizontal = 18.dp, vertical = 13.dp)
        ) {
            Text(
                "No Internet Connection. Please Try again later",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

// ═══════════════════════════════════════════════════════
// HOME SCREEN
// ═══════════════════════════════════════════════════════
@kotlin.OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onRoom: (HurryRoom) -> Unit,
    loadingRoomId: String? = null,
    onMine: () -> Unit = {},
    onPopular: () -> Unit = {},
    onLeaderboard: (String) -> Unit = {},
    onInviteFriends: () -> Unit = {},
    onSearch: () -> Unit = {},
    onRoomSupport: () -> Unit = {},
    onFamily: () -> Unit = {},
    onRoyalRecharge: () -> Unit = {},
    onEventCarnival: () -> Unit = {},
    onOneDollarRecharge: () -> Unit = {},
    onCreateMineRoom: () -> Unit = {},
    mineCreatedRoom: HurryRoom? = null,
    mineSelected: Boolean = false,
    languageCode: String = "en",
    selectedTab: HurryTab = HurryTab.HOME,
    onTabSelected: (HurryTab) -> Unit = {},
    unreadMessageCount: Int = 0,
    onDiscover: () -> Unit = {}
) {
    val mine = mineSelected
    val context = LocalContext.current
    var hasInternet by remember(context) { mutableStateOf(hasValidatedInternet(context)) }
    var showNoInternetPopup by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            private fun refresh() {
                Handler(Looper.getMainLooper()).post { hasInternet = hasValidatedInternet(context) }
            }
            override fun onAvailable(network: Network) = refresh()
            override fun onLost(network: Network) = refresh()
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) = refresh()
        }
        runCatching { manager.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { manager.unregisterNetworkCallback(callback) } }
    }
    // Restore the last confirmed Top-3 images directly from Leaderboard cache before first frame.
    val leaderboardAvatarCacheHydrated = remember(context) {
        NativeLeaderboardAvatarCache.hydrate(context)
        true
    }
    // Live-listen to LeaderboardSmartCache disk updates so any change inside Leaderboard
    // (Daily, Weekly, Monthly — DP add, change, ya remove) mirrors instantly in Home cards.
    DisposableEffect(context) {
        val smartPrefs = context.applicationContext.getSharedPreferences(
            NativeLeaderboardAvatarCache.LEADERBOARD_SMART_PREFS,
            Context.MODE_PRIVATE
        )
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changedKey ->
            if (!changedKey.isNullOrBlank()) {
                NativeLeaderboardAvatarCache.syncFromLeaderboardSmartCacheKey(context, changedKey)
            }
        }
        smartPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            smartPrefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }
    val dao = remember {
        runCatching { HurryDatabase.get(context).roomDao() }.getOrNull()
    }
    val roomSyncPrefs = remember { context.getSharedPreferences("native_room_sync", Context.MODE_PRIVATE) }
    val roomScope = rememberCoroutineScope()
    var leaderboardAvatarsReady by remember { mutableStateOf(false) }

    // Observe the shared snapshot itself; a copied local state becomes stale when
    // HomeScreen is disposed/recreated while another instance finishes a refresh.
    val rooms = NativeRoomMemoryCache.rooms
    var selectedCountry by remember { mutableStateOf("all") }
    var showDailyCheckIn by remember { mutableStateOf(false) }

    val authPrefs = remember { context.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE) }
    val checkInUserId = remember {
        authPrefs.getString("accountId", null)?.takeIf { it.isNotBlank() }
            ?: authPrefs.getString("uid", "").orEmpty()
    }

    // A fresh install may have no Room DB snapshot yet. Never leave the Home
    // skeleton spinning forever while the first catalogue/socket response is late.
    // The empty snapshot is only a UI fallback; later HTTP/Socket.IO snapshots
    // replace it normally as soon as they arrive.
    LaunchedEffect(checkInUserId) {
        if (NativeRoomMemoryCache.rooms == null) {
            kotlinx.coroutines.delay(6_000L)
            if (NativeRoomMemoryCache.rooms == null) {
                NativeRoomMemoryCache.rooms = emptyList()
            }
        }
    }
    var remoteBanners by remember { mutableStateOf<List<HomeBanner>>(emptyList()) }
    var followingRooms by remember { mutableStateOf<List<HurryRoom>>(emptyList()) }
    var homeAccountSnapshotVersion by remember { mutableIntStateOf(0) }
    val checkInPrefs = remember { context.getSharedPreferences("daily_checkin_cache", Context.MODE_PRIVATE) }
    val checkInToday = remember {
        java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("Asia/Kolkata")
        }.format(java.util.Date())
    }
    var checkInDay by remember(checkInUserId) { mutableIntStateOf(checkInPrefs.getInt("day:$checkInUserId", 1).coerceIn(1, 7)) }
    var claimedToday by remember(checkInUserId) { mutableStateOf(checkInPrefs.getString("date:$checkInUserId", "") == checkInToday) }
    val checkInScope = rememberCoroutineScope()
    var checkInSubmitting by remember { mutableStateOf(false) }
    var roomPresenceRevision by remember { mutableIntStateOf(0) }
    // Live active-room counts are Room presence data. Receive them on the
    // existing Room Socket.IO event channel; do not keep an HTTP/SSE stream open.
    DisposableEffect(mine, checkInUserId) {
        if (checkInUserId.isBlank()) {
            onDispose { }
        } else {
            val socket = runCatching { ZyoraSharedSocket.get() }.getOrNull()
            if (socket == null) {
                onDispose { }
            } else {
                NativeRoomCatalogueSocket.socket = socket
                // Keep an older bootstrap ACK from replacing newer live room events.
                var catalogueMutationVersion = 0L
                fun applyRoomPresenceSnapshot(payload: JSONObject) {
                    val rows = payload.optJSONArray("rooms") ?: JSONArray()
                    val counts = buildMap<String, Int> {
                        for (index in 0 until rows.length()) {
                            val item = rows.optJSONObject(index) ?: continue
                            val id = item.optString("roomId").trim()
                            if (id.isBlank()) continue
                            // Zero is a real live count; remove the old non-zero-only
                            // filter so an emptied room immediately displays zero.
                            put(id, item.optInt("activeUserCount", 0).coerceAtLeast(0))
                        }
                    }
                    NativeRoomMemoryCache.liveRoomCounts = counts
                    val metadataById = buildMap<String, JSONObject> {
                        for (index in 0 until rows.length()) {
                            val item = rows.optJSONObject(index) ?: continue
                            val id = item.optString("roomId").trim()
                            if (id.isNotBlank()) put(id, item)
                        }
                    }
                    NativeRoomMemoryCache.rooms = NativeRoomMemoryCache.rooms?.map { room ->
                        val item = metadataById[room.id] ?: metadataById[room.accountId] ?: return@map room
                        val rawImage = sequenceOf("roomImage", "dp", "roomDp", "image", "Room dp", "imageUrl")
                            .map { item.optString(it).trim() }
                            .firstOrNull { !isPlaceholderRoomImage(it) }.orEmpty()
                        val imageVersion = item.optLong("imageUpdatedAt", item.optLong("updatedAt", 1L)).coerceAtLeast(1L)
                        val image = if (rawImage.isBlank()) room.image else when {
                            rawImage.startsWith("data:image/", true) ->
                                SocketIOConfig.BASE_URL.trimEnd('/') + "/api/rooms/image?roomId=" +
                                    java.net.URLEncoder.encode(room.accountId.ifBlank { room.id }, "UTF-8") + "&v=" + imageVersion
                            rawImage.startsWith("/") -> SocketIOConfig.BASE_URL.trimEnd('/') + rawImage
                            else -> rawImage
                        }
                        room.copy(
                            name = item.optString("roomName").takeIf { it.isNotBlank() && it != "null" } ?: room.name,
                            image = image,
                            country = item.optString("country").takeIf { it.isNotBlank() && it != "null" } ?: room.country
                        )
                    }
                    roomPresenceRevision++
                }
                fun parseCatalogueRoom(item: JSONObject): HurryRoom? {
                    val id = sequenceOf("roomId", "accountId", "id", "_id")
                        .map { item.optString(it).trim() }
                        .firstOrNull { it.isNotBlank() && it != "null" } ?: return null
                    val rawImage = sequenceOf("dp", "roomDp", "Room dp", "image", "roomImage", "imageUrl")
                        .map { item.optString(it).trim() }
                        .firstOrNull { !isPlaceholderRoomImage(it) }.orEmpty()
                    val imageVersion = item.optLong("imageUpdatedAt", item.optLong("updatedAt", 1L)).coerceAtLeast(1L)
                    // A missing DP field in a catalogue payload is not proof that the
                    // room has no custom image. Ask the canonical room-image endpoint.
                    val imageRoomId = item.optString("accountId").ifBlank { id }
                    val image = when {
                        rawImage.startsWith("data:image/", true) || rawImage.isBlank() ->
                            SocketIOConfig.BASE_URL.trimEnd('/') + "/api/rooms/image?roomId=" +
                                java.net.URLEncoder.encode(imageRoomId, "UTF-8") + "&v=" + imageVersion
                        rawImage.startsWith("/") -> SocketIOConfig.BASE_URL.trimEnd('/') + rawImage
                        else -> rawImage
                    }
                    val country = sequenceOf("country", "countryName", "countryCode", "country_code", "flag")
                        .map { item.optString(it).trim() }
                        .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }.orEmpty()
                    return HurryRoom(
                        id = id,
                        name = item.optString("name", item.optString("roomName", "Room")),
                        image = image,
                        announcement = item.optString("announcement", item.optString("message", "")),
                        country = country,
                        locked = item.optBoolean("isLocked", false),
                        accountId = item.optString("accountId", id).ifBlank { id }
                    )
                }
                fun applyRoomCatalogueSnapshot(rows: JSONArray) {
                    val parsed = buildList {
                        for (index in 0 until rows.length()) {
                            val item = rows.optJSONObject(index) ?: continue
                            parseCatalogueRoom(item)?.let(::add)
                        }
                    }.distinctBy { it.id }
                    val cachedRooms = NativeRoomMemoryCache.rooms
                    val previous = cachedRooms.orEmpty()
                    // Empty/partial snapshots must never blank already-rendered cards.
                    // Deletions arrive as explicit catalogue-delete events.
                    if (parsed.isEmpty() && previous.isNotEmpty()) return
                    val previousById = previous.associateBy { it.id }
                    val stableParsed = parsed.map { incoming ->
                        val old = previousById[incoming.id]
                        if (isPlaceholderRoomImage(incoming.image) && !old?.image.isNullOrBlank()) {
                            incoming.copy(image = old!!.image)
                        } else incoming
                    }
                    ZyoraStartupWarm.prefetchRoomImages(context, stableParsed.map { it.image }, limit = 8)
                    val changed = cachedRooms == null || stableParsed != previous
                    // A successful refresh is reconciliation, not a reason to rebuild
                    // an unchanged catalogue or flash/rebind every visible room card.
                    if (changed) NativeRoomMemoryCache.rooms = stableParsed
                    NativeRoomMemoryCache.lastRefreshAt = System.currentTimeMillis()
                    roomSyncPrefs.edit().putLong("last_sync_at", NativeRoomMemoryCache.lastRefreshAt).apply()
                    if (changed) {
                        roomScope.launch(Dispatchers.IO) {
                            runCatching {
                                val database = dao ?: return@runCatching
                                if (parsed.isEmpty()) database.clearAll()
                                else {
                                    // Persist the reconciled rows, not raw partial rows that may
                                    // contain a generic fallback instead of the room's custom DP.
                                    database.insertAll(stableParsed.map {
                                        RoomEntity(it.id, it.name, it.country, it.image, it.accountId, System.currentTimeMillis(), it.locked)
                                    })
                                    database.deleteMissing(stableParsed.map { it.id })
                                }
                            }
                        }
                    }
                }
                val catalogueSnapshotListener = Emitter.Listener { args ->
                    val payload = args.firstOrNull() as? JSONObject ?: return@Listener
                    applyRoomCatalogueSnapshot(payload.optJSONArray("rooms") ?: JSONArray())
                }
                val catalogueUpsertListener = Emitter.Listener { args ->
                    val payload = args.firstOrNull() as? JSONObject ?: return@Listener
                    NativeRoomCatalogueSocket.mutationRevision += 1L
                    val item = payload.optJSONObject("room") ?: return@Listener
                    val incomingRoom = parseCatalogueRoom(item) ?: return@Listener
                    catalogueMutationVersion++
                    val previousRoom = NativeRoomMemoryCache.rooms.orEmpty().firstOrNull { it.id == incomingRoom.id }
                    val room = if (isPlaceholderRoomImage(incomingRoom.image) && !previousRoom?.image.isNullOrBlank()) {
                        incomingRoom.copy(image = previousRoom!!.image)
                    } else incomingRoom
                    val updated = (listOf(room) + NativeRoomMemoryCache.rooms.orEmpty().filterNot { it.id == room.id })
                    NativeRoomMemoryCache.rooms = updated
                    NativeRoomMemoryCache.lastRefreshAt = System.currentTimeMillis()
                    roomScope.launch(Dispatchers.IO) {
                        runCatching {
                            dao?.insertAll(listOf(RoomEntity(room.id, room.name, room.country, room.image, room.accountId, System.currentTimeMillis(), room.locked)))
                        }
                    }
                }
                val catalogueDeleteListener = Emitter.Listener { args ->
                    val payload = args.firstOrNull() as? JSONObject ?: return@Listener
                    NativeRoomCatalogueSocket.mutationRevision += 1L
                    val id = payload.optString("roomId").trim()
                    catalogueMutationVersion++
                    val aliases = payload.optJSONArray("aliases")
                    val deletedIds = buildSet {
                        if (id.isNotBlank()) add(id)
                        if (aliases != null) for (index in 0 until aliases.length()) {
                            aliases.optString(index).trim().takeIf { it.isNotBlank() }?.let(::add)
                        }
                    }
                    if (deletedIds.isEmpty()) return@Listener
                    val previous = NativeRoomMemoryCache.rooms.orEmpty()
                    val removedRoomIds = previous.filter {
                        it.id in deletedIds || it.accountId in deletedIds
                    }.map { it.id }
                    if (removedRoomIds.isEmpty()) return@Listener
                    NativeRoomMemoryCache.rooms = previous.filterNot { it.id in removedRoomIds }
                    roomScope.launch(Dispatchers.IO) {
                        runCatching { dao?.deleteRooms(removedRoomIds) }
                    }
                }
                val homeBannersListener = Emitter.Listener { args ->
                    val payload = args.firstOrNull() as? JSONObject ?: return@Listener
                    val rows = payload.optJSONArray("banners") ?: JSONArray()
                    remoteBanners = buildList {
                        for (index in 0 until rows.length()) {
                            val item = rows.optJSONObject(index) ?: continue
                            val image = item.optString("imageUrl").trim()
                            if (image.startsWith("https://")) add(HomeBanner(image, item.optString("link").trim()))
                        }
                    }
                }
                val allCategories = listOf("honour", "charm", "room")
                val allPeriods = listOf("daily", "weekly", "monthly")
                val leaderboardUpdateVersion = java.util.concurrent.ConcurrentHashMap<String, Long>().apply {
                    allCategories.forEach { cat ->
                        allPeriods.forEach { per ->
                            put(NativeLeaderboardAvatarCache.cacheKey(cat, per), 0L)
                        }
                    }
                }
                fun markLeaderboardUpdated(category: String, period: String) {
                    val key = NativeLeaderboardAvatarCache.cacheKey(category, period)
                    leaderboardUpdateVersion[key] = (leaderboardUpdateVersion[key] ?: 0L) + 1L
                }
                // Exact Leaderboard.kt parseSocketLeaderboardSnapshot jaisa logic
                fun applyLeaderboardSnapshot(payload: JSONObject, fallbackPeriod: String = "daily") {
                    val category = payload.optString("tab").lowercase()
                    if (category !in allCategories) return
                    val period = payload.optString("period").lowercase()
                        .takeIf { it in allPeriods } ?: fallbackPeriod
                    val rows = payload.optJSONArray("leaderboard") ?: return
                    val isRoomTab = category == "room"
                    val imageKeys = listOf(
                        "image", "dp", "roomImage", "roomDp", "Room dp", "cover",
                        "photoURL", "photoUrl", "avatar", "avatarUrl", "profileImage", "profileImageUrl",
                        "profilePic", "profilePicture", "picture", "userImage", "senderImage",
                        "imageUrl", "photo", "photo_url"
                    )
                    val rankedImages = (0 until minOf(rows.length(), 50)).mapNotNull { index ->
                        val item = rows.optJSONObject(index) ?: return@mapNotNull null
                        val rank = item.optInt("rank", 0).takeIf { it > 0 } ?: (index + 1)
                        if (rank !in 1..3) return@mapNotNull null
                        val profileObj = item.optJSONObject("profile") ?: item.optJSONObject("userData")
                            ?: item.optJSONObject("user") ?: item.optJSONObject("owner") ?: item.optJSONObject("host")
                        val resolvedImage = (imageKeys.map { item.optString(it).trim() } +
                            imageKeys.map { profileObj?.optString(it)?.trim().orEmpty() })
                            .firstOrNull { value ->
                                value.isNotBlank() && !value.equals("null", true) && !value.equals("undefined", true) &&
                                    !value.equals("/default-avatar.png", true) && !value.equals("default-avatar.png", true)
                            }.orEmpty()
                        val rankedId = item.optString(if (isRoomTab) "roomId" else "userId")
                            .ifBlank { item.optString("id").ifBlank { item.optString("_id") } }
                        val finalImage = resolvedImage.ifBlank {
                            item.optString("roomImage").ifBlank { item.optString("cover") }
                        }.ifBlank {
                            if (isRoomTab && rankedId.isNotBlank()) {
                                SocketIOConfig.BASE_URL.trimEnd('/') + "/api/rooms/image?roomId=" +
                                    java.net.URLEncoder.encode(rankedId, "UTF-8")
                            } else ""
                        }
                        rank to finalImage
                    }
                    syncHomeLeaderboardAvatarCache(context, category, rankedImages, period)
                    if (allCategories.all { key ->
                            NativeLeaderboardAvatarCache.get(key, "daily").size == 3
                        }) {
                        NativeLeaderboardAvatarCache.lastRefreshAt = System.currentTimeMillis()
                        NativeLeaderboardAvatarCache.saveRefreshTime(context)
                        leaderboardAvatarsReady = true
                    }
                }
                fun requestHomeLeaderboardSnapshots(
                    categories: List<String> = allCategories,
                    periods: List<String> = allPeriods
                ) {
                    categories.filter { it in allCategories }.forEach { category ->
                        periods.filter { it in allPeriods }.forEach { period ->
                            val key = NativeLeaderboardAvatarCache.cacheKey(category, period)
                            val requestedAtVersion = leaderboardUpdateVersion[key] ?: 0L
                            socket.emit(
                                "leaderboard_snapshot_request",
                                JSONObject().put("tab", category).put("period", period),
                                Ack { ackArgs ->
                                    val result = ackArgs.firstOrNull() as? JSONObject ?: return@Ack
                                    if (result.optBoolean("ok") &&
                                        (leaderboardUpdateVersion[key] ?: 0L) == requestedAtVersion) {
                                        val snapshot = result.optJSONObject("snapshot") ?: return@Ack
                                        val responseTab = snapshot.optString("tab").lowercase()
                                        val responsePeriod = snapshot.optString("period").lowercase()
                                        if (responseTab.isNotBlank() && responseTab != category) return@Ack
                                        if (responsePeriod.isNotBlank() && responsePeriod != period) return@Ack
                                        applyLeaderboardSnapshot(snapshot, period)
                                    }
                                }
                            )
                        }
                    }
                }
                val leaderboardSnapshotListener = Emitter.Listener { args ->
                    val payload = args.firstOrNull() as? JSONObject ?: return@Listener
                    val category = payload.optString("tab").lowercase()
                    val period = payload.optString("period").lowercase()
                        .takeIf { it in allPeriods } ?: "daily"
                    if (category in allCategories) {
                        markLeaderboardUpdated(category, period)
                        applyLeaderboardSnapshot(payload, period)
                    }
                }
                val leaderboardDailyResetListener = Emitter.Listener {
                    allCategories.forEach { category ->
                        NativeLeaderboardAvatarCache.reset(context, category, "daily")
                        markLeaderboardUpdated(category, "daily")
                    }
                    requestHomeLeaderboardSnapshots(allCategories, allPeriods)
                }
                fun applyHomeAccountSnapshot(payload: JSONObject, expectedVersion: Int? = null) {
                    // Ignore a delayed snapshot if a newer account event was already applied.
                    if (expectedVersion != null && homeAccountSnapshotVersion != expectedVersion) return
                    homeAccountSnapshotVersion++
                    val rows = payload.optJSONArray("follows") ?: JSONArray()
                    val normalized = JSONArray()
                    val parsed = (0 until rows.length()).mapNotNull { index ->
                        val item = rows.optJSONObject(index) ?: return@mapNotNull null
                        val id = item.optString("roomId").trim()
                        if (id.isBlank()) return@mapNotNull null
                        val name = item.optString("roomName").ifBlank { "Room" }
                        val image = item.optString("roomImage")
                        val country = item.optString("roomCountry")
                        normalized.put(JSONObject().put("roomId", id).put("roomName", name).put("roomImage", image).put("roomCountry", country))
                        HurryRoom(id, name, image, country = country, accountId = id)
                    }.distinctBy { it.id }
                    followingRooms = parsed
                    payload.optJSONObject("dailyCheckin")?.let { daily ->
                        checkInDay = daily.optInt("currentDay", 1).coerceIn(1, 7)
                        claimedToday = daily.optBoolean("claimedToday", false)
                        checkInPrefs.edit().putInt("day:$checkInUserId", checkInDay)
                            .putString("date:$checkInUserId", if (claimedToday) daily.optString("claimedDate", "") else "")
                            .putLong("sync_at:$checkInUserId", System.currentTimeMillis()).apply()
                    }
                    payload.optJSONObject("cdKey")?.let { cd ->
                        authPrefs.edit()
                            .putBoolean("cd_key_apply_used_$checkInUserId", cd.optBoolean("alreadyIssued"))
                            .putBoolean("cd_key_apply_used_${authPrefs.getString("uid", "").orEmpty()}", cd.optBoolean("alreadyIssued"))
                            .apply()
                    }
                    val visitorRows = payload.optJSONArray("visitors") ?: JSONArray()
                    val visitedRows = payload.optJSONArray("visitedProfiles") ?: JSONArray()
                    roomScope.launch(Dispatchers.IO) {
                        runCatching {
                            val cache = NativeIndexDatabase(context)
                            cache.saveProfile("home_following_rooms:$checkInUserId",
                                JSONObject().put("follows", normalized).put("updatedAt", System.currentTimeMillis()))
                            cache.saveProfile("visitor_history:$checkInUserId:received",
                                JSONObject().put("visitors", visitorRows).put("updatedAt", System.currentTimeMillis()))
                            cache.saveProfile("visitor_history:$checkInUserId:sent",
                                JSONObject().put("visitors", visitedRows).put("updatedAt", System.currentTimeMillis()))
                        }
                    }
                }
                fun requestHomeAccountSnapshot() {
                    val requestedAtVersion = homeAccountSnapshotVersion
                    roomScope.launch {
                        val token = SocketIOConfig.getFirebaseIdToken() ?: return@launch
                        socket.emit("store_inventory_subscribe", JSONObject().put("userId", checkInUserId).put("token", token))
                        socket.emit("home_account_snapshot_request", JSONObject().put("token", token), Ack { ackArgs ->
                            val result = ackArgs.firstOrNull() as? JSONObject ?: return@Ack
                            if (result.optBoolean("ok")) applyHomeAccountSnapshot(result, requestedAtVersion)
                        })
                    }
                }
                fun applyHomeBootstrap(
                    payload: JSONObject,
                    leaderboardVersionsAtRequest: Map<String, Long>? = null,
                    catalogueVersionAtRequest: Long? = null,
                    accountVersionAtRequest: Int? = null,
                    presenceVersionAtRequest: Int? = null
                ) {
                    payload.optJSONObject("account")?.let { account ->
                        applyHomeAccountSnapshot(account, accountVersionAtRequest)
                    }
                    val bannerRows = payload.optJSONArray("banners") ?: JSONArray()
                    remoteBanners = buildList {
                        for (index in 0 until bannerRows.length()) {
                            val item = bannerRows.optJSONObject(index) ?: continue
                            val image = item.optString("imageUrl").trim()
                            if (image.startsWith("https://")) add(HomeBanner(image, item.optString("link").trim()))
                        }
                    }
                    // Do not let an older bootstrap ACK overwrite room events received after request start.
                    // Room catalogue is fetched once through HTTP below; this bootstrap
                    // remains responsible for live presence, banners and account state.
                    // Avoid applying a second room-list snapshot from the Socket.IO ACK.
                    // A delayed bootstrap must not roll back newer live room occupancy.
                    if (presenceVersionAtRequest == null || roomPresenceRevision == presenceVersionAtRequest) {
                        val presenceRows = payload.optJSONArray("presence") ?: JSONArray()
                        val liveCounts = buildMap<String, Int> {
                            for (index in 0 until presenceRows.length()) {
                                val item = presenceRows.optJSONObject(index) ?: continue
                                val id = item.optString("roomId").trim()
                                val count = item.optInt("activeUserCount", 0).coerceAtLeast(0)
                                if (id.isNotBlank()) put(id, count)
                            }
                        }
                        NativeRoomMemoryCache.liveRoomCounts = liveCounts
                        roomPresenceRevision++
                    }
                    val leaderboards = payload.optJSONArray("leaderboards") ?: JSONArray()
                    for (index in 0 until leaderboards.length()) {
                        val snapshot = leaderboards.optJSONObject(index) ?: continue
                        val category = snapshot.optString("tab").lowercase()
                        val period = snapshot.optString("period").lowercase()
                            .takeIf { it in allPeriods } ?: "daily"
                        val key = NativeLeaderboardAvatarCache.cacheKey(category, period)
                        val versionAtRequest = leaderboardVersionsAtRequest?.get(key)
                        // Reconnect ACKs are fallback data. If a live update arrived
                        // after the request began, preserve that newer category.
                        if (versionAtRequest == null ||
                            (leaderboardUpdateVersion[key] ?: 0L) == versionAtRequest) {
                            applyLeaderboardSnapshot(snapshot, period)
                        }
                    }
                }
                var universalHomeBootstrapReceived = false
                var homeBootstrapLeaderboardVersions = leaderboardUpdateVersion.toMap()
                var homeBootstrapCatalogueVersion = catalogueMutationVersion
                var homeBootstrapAccountVersion = homeAccountSnapshotVersion
                var homeBootstrapPresenceVersion = roomPresenceRevision
                // All migrated realtime categories arrive through one versioned event.
                val universalEventListener = Emitter.Listener { args ->
                    val envelope = args.firstOrNull() as? JSONObject ?: return@Listener
                    if (envelope.optInt("schemaVersion", 0) != 1) return@Listener
                    when {
                        envelope.optString("category") == "leaderboard" &&
                            envelope.optString("action") == "leaderboard_updated" -> {
                            val payload = envelope.optJSONObject("payload") ?: return@Listener
                            val snapshot = payload.optJSONObject("snapshot") ?: payload
                            val explicitTab = snapshot.optString("tab").lowercase()
                                .takeIf { it in allCategories }
                                ?: payload.optString("tab").lowercase().takeIf { it in allCategories }
                            val explicitPeriod = snapshot.optString("period").lowercase()
                                .takeIf { it in allPeriods }
                                ?: payload.optString("period").lowercase().takeIf { it in allPeriods }
                            if (snapshot.has("leaderboard") && explicitTab != null) {
                                val targetPeriod = explicitPeriod ?: "daily"
                                markLeaderboardUpdated(explicitTab, targetPeriod)
                                applyLeaderboardSnapshot(snapshot, targetPeriod)
                                val otherPeriods = allPeriods.filterNot { it == targetPeriod }
                                requestHomeLeaderboardSnapshots(listOf(explicitTab), otherPeriods)
                            } else if (explicitTab != null) {
                                val targetPeriods = explicitPeriod?.let { listOf(it) } ?: allPeriods
                                targetPeriods.forEach { markLeaderboardUpdated(explicitTab, it) }
                                requestHomeLeaderboardSnapshots(listOf(explicitTab), targetPeriods)
                            }
                        }
                        envelope.optString("action") == "home_bootstrap_snapshot" -> {
                            val snapshot = envelope.optJSONObject("payload") ?: return@Listener
                            universalHomeBootstrapReceived = true
                            applyHomeBootstrap(
                                snapshot,
                                homeBootstrapLeaderboardVersions,
                                homeBootstrapCatalogueVersion,
                                homeBootstrapAccountVersion,
                                homeBootstrapPresenceVersion
                            )
                        }
                        // Room occupancy is delivered in the same universal envelope
                        // as all other app realtime updates; do not wait for a catalogue
                        // refresh or an HTTP read to update the category-card count.
                        envelope.optString("action") == "global_room_presence" -> {
                            val snapshot = envelope.optJSONObject("payload") ?: return@Listener
                            applyRoomPresenceSnapshot(snapshot)
                        }
                        envelope.optString("action") == "room_catalogue_upsert" -> {
                            val payload = envelope.optJSONObject("payload") ?: return@Listener
                            catalogueUpsertListener.call(payload)
                        }
                        envelope.optString("action") == "room_catalogue_delete" -> {
                            val payload = envelope.optJSONObject("payload") ?: return@Listener
                            catalogueDeleteListener.call(payload)
                        }
                    }
                }
                val storeInventoryListener = Emitter.Listener { args ->
                    val payload = args.firstOrNull() as? JSONObject ?: return@Listener
                    val eventUserId = payload.optString("userId")
                    if (eventUserId.isNotBlank() && eventUserId != checkInUserId &&
                        eventUserId != authPrefs.getString("uid", "").orEmpty()) return@Listener
                    val items = payload.optJSONArray("items") ?: return@Listener
                    val snapshot = JSONArray(items.toString())
                    roomScope.launch(Dispatchers.IO) {
                        runCatching { writeNativeStoreInventoryCache(context, checkInUserId, snapshot) }
                    }
                }
                val homeAccountListener = Emitter.Listener { args ->
                    val payload = args.firstOrNull() as? JSONObject ?: return@Listener
                    applyHomeAccountSnapshot(payload)
                }
                val homeFollowingChangedListener = Emitter.Listener { requestHomeAccountSnapshot() }
                val dailyCheckinUpdatedListener = Emitter.Listener { args ->
                    val payload = args.firstOrNull() as? JSONObject ?: return@Listener
                    checkInDay = payload.optInt("currentDay", checkInDay).coerceIn(1, 7)
                    claimedToday = payload.optBoolean("claimedToday", true)
                    checkInPrefs.edit().putInt("day:$checkInUserId", checkInDay)
                        .putString("date:$checkInUserId", payload.optString("claimedDate", checkInToday))
                        .putLong("sync_at:$checkInUserId", System.currentTimeMillis()).apply()
                }
                val connectListener = Emitter.Listener {
                    roomScope.launch {
                        val token = SocketIOConfig.getFirebaseIdToken() ?: return@launch
                        // One HTTP catalogue snapshot per Home connection. Existing cards stay
                        // visible from memory/Room DB; Socket.IO universal events apply live deltas.
                        requestHomeRoomRefresh()
                        // Store inventory is a live subscription, not a homepage data fetch.
                        socket.emit("store_inventory_subscribe", JSONObject().put("userId", checkInUserId).put("token", token))
                        // The ACK is a compatibility fallback if the universal push is missed.
                        universalHomeBootstrapReceived = false
                        val leaderboardVersionsAtRequest = leaderboardUpdateVersion.toMap()
                        val catalogueVersionAtRequest = catalogueMutationVersion
                        val accountVersionAtRequest = homeAccountSnapshotVersion
                        val presenceVersionAtRequest = roomPresenceRevision
                        homeBootstrapLeaderboardVersions = leaderboardVersionsAtRequest
                        homeBootstrapCatalogueVersion = catalogueVersionAtRequest
                        homeBootstrapAccountVersion = accountVersionAtRequest
                        homeBootstrapPresenceVersion = presenceVersionAtRequest
                        socket.emit("home_bootstrap_snapshot_request", JSONObject().put("token", token), Ack { ackArgs ->
                            val payload = ackArgs.firstOrNull() as? JSONObject ?: return@Ack
                            if (payload.optBoolean("ok") && !universalHomeBootstrapReceived) {
                                applyHomeBootstrap(
                                    payload,
                                    leaderboardVersionsAtRequest,
                                    catalogueVersionAtRequest,
                                    accountVersionAtRequest,
                                    presenceVersionAtRequest
                                )
                            }
                        })
                        // The single homepage bootstrap now contains all 3 categories × 3 periods.
                        // Do not fan out six more snapshot requests after the initial payload.
                    }
                }
                socket.on("zyora_universal_event", universalEventListener)
                socket.on("home_banners_updated", homeBannersListener)
                socket.on("home_account_snapshot", homeAccountListener)
                socket.on("store_inventory_snapshot", storeInventoryListener)
                socket.on("store_inventory_updated", storeInventoryListener)
                socket.on("home_following_changed", homeFollowingChangedListener)
                socket.on("daily_checkin_updated", dailyCheckinUpdatedListener)
                socket.on("leaderboard_snapshot_updated", leaderboardSnapshotListener)
                socket.on("leaderboard_daily_reset", leaderboardDailyResetListener)
                // Catalogue upserts/deletes are consumed only from zyora_universal_event.
                socket.on(Socket.EVENT_CONNECT, connectListener)
                if (socket.connected()) connectListener.call() else socket.connect()
                onDispose {
                    socket.off("zyora_universal_event", universalEventListener)
                    socket.off("home_banners_updated", homeBannersListener)
                    socket.off("home_account_snapshot", homeAccountListener)
                    socket.off("store_inventory_snapshot", storeInventoryListener)
                    socket.off("store_inventory_updated", storeInventoryListener)
                    socket.off("home_following_changed", homeFollowingChangedListener)
                    socket.off("daily_checkin_updated", dailyCheckinUpdatedListener)
                    socket.off("leaderboard_snapshot_updated", leaderboardSnapshotListener)
                    socket.off("leaderboard_daily_reset", leaderboardDailyResetListener)
                    socket.off(Socket.EVENT_CONNECT, connectListener)
                    // Keep the shared transport alive for RoomPage and other app features.
                }
            }
        }
    }
    // Warm account-scoped Home data from the durable on-device cache before the
    // authenticated snapshot arrives. A version guard prevents this disk read from
    // replacing a newer live account snapshot that arrived while SQLite was loading.
    LaunchedEffect(checkInUserId) {
        if (checkInUserId.isBlank()) return@LaunchedEffect
        val versionAtReadStart = homeAccountSnapshotVersion
        val cached = withContext(Dispatchers.IO) {
            runCatching {
                NativeIndexDatabase(context).loadProfile("home_following_rooms:$checkInUserId")
            }.getOrNull()
        } ?: return@LaunchedEffect
        if (homeAccountSnapshotVersion != versionAtReadStart) return@LaunchedEffect
        val rows = cached.optJSONArray("follows") ?: return@LaunchedEffect
        val restored = buildList {
            for (index in 0 until rows.length()) {
                val item = rows.optJSONObject(index) ?: continue
                val id = item.optString("roomId").trim()
                if (id.isBlank()) continue
                add(HurryRoom(
                    id = id,
                    name = item.optString("roomName").ifBlank { "Room" },
                    image = item.optString("roomImage"),
                    country = item.optString("roomCountry"),
                    accountId = id
                ))
            }
        }.distinctBy { it.id }
        if (homeAccountSnapshotVersion == versionAtReadStart) followingRooms = restored
    }

    // Room catalogue arrives over the Room Socket.IO connection. Warm the durable
    // on-device snapshot immediately; there is no Home room HTTP polling loop.
    LaunchedEffect(mine, checkInUserId) {
        if (mine || checkInUserId.isBlank()) return@LaunchedEffect
        if (NativeRoomMemoryCache.rooms != null || dao == null) return@LaunchedEffect
        val cached = runCatching { withContext(Dispatchers.IO) { dao.getAll() } }.getOrDefault(emptyList())
        if (NativeRoomMemoryCache.rooms == null && cached.isNotEmpty()) {
            val cachedRoomModels = cached.map { entity ->
                HurryRoom(
                    id = entity.id,
                    name = entity.name,
                    image = entity.image,
                    country = entity.country,
                    locked = entity.isLocked,
                    accountId = entity.accountId
                )
            }
            NativeRoomMemoryCache.rooms = cachedRoomModels
            ZyoraStartupWarm.prefetchRoomImages(context, cachedRoomModels.map { it.image }, limit = 8)
        }
    }

    if (mine) {
        Box(Modifier.fillMaxSize()) {
            MineNativePage(
                onBack = { if (hasInternet) onPopular() else showNoInternetPopup = true },
                createdRoom = mineCreatedRoom, followingRooms = followingRooms, onOpenRoom = onRoom,
                onCreateRoom = { if (hasInternet) onCreateMineRoom() else showNoInternetPopup = true },
                onSearch = { if (hasInternet) onSearch() else showNoInternetPopup = true },
                languageCode = languageCode
            )
            Box(Modifier.align(Alignment.BottomCenter)) {
                HurryBottomNav(HurryTab.HOME, languageCode = languageCode, unreadMessageCount = unreadMessageCount,
                    onTab = onTabSelected,
                    discoverSelected = false, onDiscover = onDiscover)
            }
            NoInternetPopup(showNoInternetPopup) { showNoInternetPopup = false }
        }
        return
    }

    val fallbackBanners = listOf(
        HomeBanner(RAW + "file_00000000733082108b77cff496257481.png", ""),
        HomeBanner("", "", R.drawable.home_banner_two),
        HomeBanner("", "", R.drawable.home_banner_three),
        HomeBanner(RAW + "file_00000000562881f4926a796225a68ada.png", "")
    )
    // Keep repository homepage banners visible; owner-uploaded banners are additional slides.
    val banners = fallbackBanners + remoteBanners
    val pager = rememberPagerState(pageCount = { banners.size })
    // Advance the homepage banner every 5 seconds while Home is visible.
    // Manual swipes remain enabled; the next advance follows the currently selected page.
    LaunchedEffect(selectedTab, banners.size) {
        if (selectedTab != HurryTab.HOME || banners.size <= 1) return@LaunchedEffect
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            kotlinx.coroutines.delay(5_000L)

            // The Home pager can briefly lose its measured viewport while the Room
            // destination is being composed or Home is leaving composition. Never
            // start an animation against an unmeasured/zero-sized Pager.
            if (selectedTab != HurryTab.HOME || pager.pageCount <= 1) continue
            val layout = pager.layoutInfo
            val viewport = layout.viewportSize
            if (layout.pageSize <= 0 || viewport.width <= 0 || viewport.height <= 0) continue
            if (pager.isScrollInProgress) continue

            val pageCount = pager.pageCount
            val currentPage = pager.currentPage.coerceIn(0, pageCount - 1)
            val nextPage = (currentPage + 1) % pageCount
            try {
                pager.animateScrollToPage(nextPage)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: IllegalArgumentException) {
                // Compose Pager can report a transient invalid offset during disposal.
                // Skip this tick; the next Home layout pass can safely resume scrolling.
                continue
            }
        }
    }
    // Homepage leaderboard avatars are synced directly from LeaderboardSmartCache + Socket.IO.
    LaunchedEffect(selectedTab, leaderboardAvatarCacheHydrated) {
        if (selectedTab != HurryTab.HOME || !leaderboardAvatarCacheHydrated) return@LaunchedEffect
        NativeLeaderboardAvatarCache.hydrateFromLeaderboardSmartCache(context)
        val categories = listOf("honour", "charm", "room")
        if (categories.all { category ->
                NativeLeaderboardAvatarCache.get(category, "daily").size == 3
            }) leaderboardAvatarsReady = true
    }

    // Har 5 second me Category Cards ka avatar frame + User DP zoom-out hoke
    // Daily -> Weekly -> Monthly -> Daily cycle me switch hoga.
    val leaderboardCardPeriods = remember { listOf("daily", "weekly", "monthly") }
    var activeCardPeriodIndex by remember { mutableIntStateOf(0) }
    val activeCardPeriod = leaderboardCardPeriods[activeCardPeriodIndex]
    val cardAvatarScale = remember { Animatable(1f) }
    LaunchedEffect(selectedTab) {
        if (selectedTab != HurryTab.HOME) return@LaunchedEffect
        cardAvatarScale.snapTo(1f)
        while (kotlinx.coroutines.currentCoroutineContext().isActive) {
            kotlinx.coroutines.delay(4_400L)
            cardAvatarScale.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing)
            )
            activeCardPeriodIndex = (activeCardPeriodIndex + 1) % leaderboardCardPeriods.size
            cardAvatarScale.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing)
            )
        }
    }

    val currentHonourAvatars = NativeLeaderboardAvatarCache.get("honour", activeCardPeriod)
    val currentCharmAvatars = NativeLeaderboardAvatarCache.get("charm", activeCardPeriod)
    val currentRoomAvatars = NativeLeaderboardAvatarCache.get("room", activeCardPeriod)

    val listState = rememberLazyListState()
    val countrySticky by remember { derivedStateOf { listState.firstVisibleItemIndex >= 3 } }

    // Official room owned by ID 100002 is permanently pinned above every other room.
    // Match both room ID and owner account ID because server payloads may use either.
    // Filtering a large room snapshot and splitting it into rows on the main
    // thread caused a short scroll hitch when the server snapshot arrived.
    // Keep the exact same ordering/UI, but prepare the visible list off the UI thread.
    var filteredRooms by remember { mutableStateOf<List<HurryRoom>>(emptyList()) }
    var filteredRoomsPrepared by remember { mutableStateOf(false) }
    // Render only six room cards initially; append another six near the list end.
    var visibleRoomCount by remember(selectedCountry) { mutableIntStateOf(6) }
    var loadingMoreRooms by remember { mutableStateOf(false) }
    LaunchedEffect(rooms, selectedCountry, roomPresenceRevision) {
        filteredRoomsPrepared = false
        val sourceRooms = rooms.orEmpty()
        val country = selectedCountry
        val preparedRooms = withContext(Dispatchers.Default) {
            // A room card is visible only while Redis-backed live presence reports
            // at least one real joined account. Durable catalogue rows alone are not live rooms.
            val activeRooms = sourceRooms.filter { room ->
                val count = NativeRoomMemoryCache.liveRoomCounts[room.id]
                    ?: NativeRoomMemoryCache.liveRoomCounts[room.accountId]
                    ?: 0
                count > 0
            }
            val officialRoom = activeRooms.firstOrNull {
                it.id.trim() == "100002" || it.accountId.trim() == "100002"
            }
            val otherRooms = activeRooms.filterNot {
                it.id.trim() == "100002" || it.accountId.trim() == "100002"
            }
            val visibleOthers = if (country == "all") otherRooms
                else otherRooms.filter { countryMatches(it.country, country) }
            if (officialRoom != null) listOf(officialRoom) + visibleOthers else visibleOthers
        }
        filteredRooms = preparedRooms
        filteredRoomsPrepared = true
    }

    LaunchedEffect(selectedTab) {
        if (selectedTab == HurryTab.HOME) {
            // Never hold the signed-in UI behind optional room/leaderboard snapshots.
            // Render cached/empty states immediately; Socket.IO fills them in as
            // acknowledgements arrive. A missing leaderboard ACK must not leave
            // the post-login three-dot splash visible indefinitely.
            ZyoraStartupSplashState.homeReady = true
        }
    }

    // Append the next six cards when the user approaches the end of the current batch.
    LaunchedEffect(listState, filteredRooms.size, visibleRoomCount) {
        androidx.compose.runtime.snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to layout.totalItemsCount
        }.collect { (lastVisible, totalItems) ->
            if (visibleRoomCount < filteredRooms.size && !loadingMoreRooms && totalItems > 0 && lastVisible >= totalItems - 2) {
                loadingMoreRooms = true
                visibleRoomCount = (visibleRoomCount + 6).coerceAtMost(filteredRooms.size)
                loadingMoreRooms = false
            }
        }
    }

    // Homepage has no pull-to-refresh gesture. Live content is reconciled
    // exclusively by Socket.IO snapshots and subsequent update events.
    Box(Modifier.fillMaxSize()) {
        
        Column(
            Modifier.fillMaxSize()
                .background(Color(0xFFF5F5F5))
        ) {
            // ═══════════ FIXED TOP HEADER ═══════════
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(MePageTopGradient)
                    .padding(top = (WindowInsets.statusBars.asPaddingValues().calculateTopPadding() - 16.dp).coerceAtLeast(0.dp))
                    .padding(top = 0.dp, start = 12.dp, end = 0.dp, bottom = 0.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(interactionSource = null, indication = null) { if (hasInternet) onPopular() else showNoInternetPopup = true }
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                        ) {
                            Text(
                                nativeText(languageCode, "popular"),
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF1E1E1E)
                            )
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(interactionSource = null, indication = null) { if (hasInternet) onMine() else showNoInternetPopup = true }
                                .padding(horizontal = 4.dp, vertical = 3.dp)
                        ) {
                            Text(
                                nativeText(languageCode, "mine"),
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Normal,
                                color = Color(0xFF6B7280)
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp) 
                    ) {
                        Box(Modifier.clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) { if (hasInternet) onSearch() else showNoInternetPopup = true }) { 
                            HurrySearchIcon() 
                        }
                        
                        Box(Modifier.clickable(interactionSource = null, indication = null) { if (hasInternet) onCreateMineRoom() else showNoInternetPopup = true }) {
                            HurryHouseIcon()
                        }
                    }
                }
            }

            // ═══════════ SCROLLABLE AREA ═══════════
            Box(Modifier.fillMaxSize()) {
                if (hasInternet) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.foundation.LocalOverscrollConfiguration provides null
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().offset(y = (-8).dp)
                            .pointerInput(selectedCountry) {
                                var horizontalDrag = 0f
                                detectHorizontalDragGestures(
                                    onHorizontalDrag = { change, dragAmount ->
                                        horizontalDrag += dragAmount
                                        change.consume()
                                    },
                                    onDragEnd = {
                                        val currentIndex = countryPills.indexOfFirst { it.value == selectedCountry }
                                            .coerceAtLeast(0)
                                        if (horizontalDrag <= -60f && currentIndex < countryPills.lastIndex) {
                                            selectedCountry = countryPills[currentIndex + 1].value
                                        } else if (horizontalDrag >= 60f && currentIndex > 0) {
                                            selectedCountry = countryPills[currentIndex - 1].value
                                        }
                                        horizontalDrag = 0f
                                    },
                                    onDragCancel = { horizontalDrag = 0f }
                                )
                            },
                        contentPadding = PaddingValues(bottom = 80.dp)
                    ) {
                        item {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFF5F5F5))
                                    .padding(top = 0.dp, start = 12.dp, end = 12.dp, bottom = 4.dp)
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .height((13.5f * LocalConfiguration.current.screenHeightDp / 100f).dp)
                                        .clip(RoundedCornerShape(6.dp))
                                ) {
                                    HorizontalPager(
                                        state = pager,
                                        modifier = Modifier.fillMaxSize(),
                                        userScrollEnabled = true,
                                        pageSpacing = 0.dp
                                    ) { page ->
                                        AsyncImage(
                                            model = banners[page].imageRes ?: banners[page].imageUrl,
                                            contentDescription = null,
                                            modifier = Modifier.fillMaxSize().clickable(
                                                indication = null,
                                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                                            ) {
                                                val banner = banners[page]
                                                when (page) {
                                                    3 -> onEventCarnival()
                                                    else -> if (remoteBanners.isNotEmpty()) {
                                                        if (banner.link.isNotBlank()) {
                                                            runCatching {
                                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(banner.link))
                                                                context.startActivity(intent)
                                                            }
                                                        }
                                                    } else {
                                                        when (page) {
                                                            0 -> onFamily()
                                                            1 -> onRoyalRecharge()
                                                            else -> onRoomSupport()
                                                        }
                                                    }
                                                }
                                            },
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                    Row(
                                        Modifier
                                            .align(Alignment.BottomCenter)
                                            .padding(bottom = 5.dp),
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        repeat(banners.size) { i ->
                                            Box(
                                                Modifier
                                                    .padding(horizontal = 1.5.dp)
                                                    .size(5.dp)
                                                    .clip(RoundedCornerShape(50))
                                                    .background(
                                                        if (i == pager.currentPage) Color.White
                                                        else Color.White.copy(alpha = 0.75f)
                                                    )
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .graphicsLayer { translationY = -4.dp.toPx() },
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                HurryCategoryCard("Honour", HONOUR_BG, currentHonourAvatars, Modifier.weight(1f), cardAvatarScale.value) { onLeaderboard("honour") }
                                HurryCategoryCard("Charm", CHARM_BG, currentCharmAvatars, Modifier.weight(1f), cardAvatarScale.value) { onLeaderboard("charm") }
                                HurryCategoryCard("Room", ROOM_BG, currentRoomAvatars, Modifier.weight(1f), cardAvatarScale.value) { onLeaderboard("room") }
                            }
                        }

                        item {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .background(Color(0xFFF5F5F5))
                            ) {
                                CountryPillRow(
                                    selected = selectedCountry,
                                    onSelect = { selectedCountry = it },
                                    languageCode = languageCode
                                )
                            }
                        }

                        if (rooms == null) {
                            item {
                                Box(
                                    Modifier.fillMaxWidth().height(180.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    ZyoraLoadingCard(
                                        loading = true,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        } else if (filteredRooms.isEmpty()) {
                            item {
                                Box(
                                    Modifier.fillMaxWidth().height(120.dp),
                                    contentAlignment = Alignment.Center
                                ) {

                                }
                            }
                        } else {
                            val roomsToRender = filteredRooms.take(visibleRoomCount)
                            items(
                                count = (roomsToRender.size + 1) / 2,
                                key = { index -> roomsToRender[index * 2].id },
                                contentType = { "room_card_row" }
                            ) { index ->
                                val firstIndex = index * 2
                                val firstRoom = roomsToRender[firstIndex]
                                val secondRoom = roomsToRender.getOrNull(firstIndex + 1)
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    RoomListCard(
                                        firstRoom, onRoom, Modifier.weight(1f),
                                        entryLoading = false,
                                        rankFrameUrl = when (firstIndex) {
                                            0 -> "https://raw.githubusercontent.com/khaiwilsan676-alt/khai_dev2/main/public/IMG_20261213_214159.png"
                                            1 -> "https://raw.githubusercontent.com/khaiwilsan676-alt/khai_dev2/main/public/IMG_20261213_214219.png"
                                            2 -> "https://raw.githubusercontent.com/khaiwilsan676-alt/khai_dev2/main/public/IMG_20261213_214233.png"
                                            else -> null
                                        }
                                    )
                                    if (secondRoom != null) {
                                        val secondIndex = firstIndex + 1
                                        RoomListCard(
                                            secondRoom, onRoom, Modifier.weight(1f),
                                            entryLoading = false,
                                            rankFrameUrl = when (secondIndex) {
                                                0 -> "https://raw.githubusercontent.com/khaiwilsan676-alt/khai_dev2/main/public/IMG_20261213_214159.png"
                                                1 -> "https://raw.githubusercontent.com/khaiwilsan676-alt/khai_dev2/main/public/IMG_20261213_214219.png"
                                                2 -> "https://raw.githubusercontent.com/khaiwilsan676-alt/khai_dev2/main/public/IMG_20261213_214233.png"
                                                else -> null
                                            }
                                        )
                                    } else {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            if (loadingMoreRooms) {
                                item(key = "room_page_loader") {
                                    Box(Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.Center) {
                                        ZyoraLoadingCard(loading = true, modifier = Modifier.fillMaxSize())
                                    }
                                }
                            }
                        }
                    }
                }
                
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AsyncImage(
                                model = RAW + "file_0000000047308211a02722299d1fda2e.png",
                                contentDescription = "No data",
                                modifier = Modifier.size(75.dp),
                                contentScale = ContentScale.Fit
                            )
                            Spacer(Modifier.height(8.dp))
                            Text("No data", color = Color(0xFF9CA3AF), fontSize = 13.sp)
                        }
                    }
                }
                if (hasInternet && countrySticky) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = (-8).dp) 
                            .fillMaxWidth()
                            .background(Color(0xFFF5F5F5))
                    ) {
                        CountryPillRow(
                            selected = selectedCountry,
                            onSelect = { selectedCountry = it },
                            languageCode = languageCode
                        )
                    }
                }
            }
        } // End of Main Column

        // 🟢 BOTTOM NAV - Ab iske BAAD red zone aayega taaki overlay ho!
        Box(Modifier.align(Alignment.BottomCenter)) {
            HurryBottomNav(HurryTab.HOME, languageCode = languageCode, unreadMessageCount = unreadMessageCount,
                onTab = onTabSelected,
                discoverSelected = false, onDiscover = onDiscover)
        }

        // Daily Sign-in decoration remains on Home; Keep Room DP is rendered globally by MainActivity.
        if (hasInternet) Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 12.dp, bottom = 110.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.home_checkin_decoration),
                contentDescription = "Right Corner Decoration",
                modifier = Modifier
                    .size(70.dp)
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    ) { showDailyCheckIn = true },
                contentScale = ContentScale.Fit
            )
        }

        // DailyCheckIn Modal bhi yahan aayega top overlay ke liye
        if (hasInternet) DailyCheckInModal(
            isOpen = showDailyCheckIn,
            onClose = { showDailyCheckIn = false },
            currentDay = checkInDay,
            onSignIn = { onResult ->
                if (!checkInSubmitting && !claimedToday && checkInUserId.isNotBlank()) {
                    checkInSubmitting = true
                    checkInScope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                val response = SocketIOConfig.requestAuthenticatedSnapshot(
                                    "daily_checkin_claim",
                                    org.json.JSONObject().put("userId", checkInUserId)
                                )
                                if (!response.optBoolean("success")) {
                                    error(response.optString("error", "Daily reward could not be claimed"))
                                }
                                val balance = response.optLong("balance", -1L)
                                if (balance >= 0L) runCatching {
                                    val walletDao = WalletDatabase.get(context).walletDao()
                                    val old = walletDao.getUserData() ?: UserDataEntity()
                                    walletDao.saveUserData(old.copy(balance = balance))
                                    val coins = response.optLong("coinsAwarded", 0L)
                                    if (coins > 0L) walletDao.insertTransaction(
                                        TransactionEntity(
                                            title = "Daily Check-in",
                                            amount = coins,
                                            date = java.text.SimpleDateFormat("yyyy.MM.dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date()),
                                            timestamp = System.currentTimeMillis(),
                                            type = "daily_checkin"
                                        )
                                    )
                                }
                                response
                            }
                        }
                        result.onSuccess { response ->
                            checkInDay = response.optInt("day", checkInDay).coerceIn(1, 7)
                            claimedToday = true
                            val claimedDate = response.optString("claimedDate", checkInToday)
                            checkInPrefs.edit()
                                .putInt("day:$checkInUserId", checkInDay)
                                .putString("date:$checkInUserId", claimedDate)
                                .putLong("sync_at:$checkInUserId", System.currentTimeMillis())
                                .apply()
                            onResult(true)
                        }.onFailure {
                            // Keep any previously cached server-confirmed claim state.
                            onResult(false)
                        }
                        checkInSubmitting = false
                    }
                } else {
                    onResult(false)
                }
            },
            claimedToday = claimedToday || checkInSubmitting
        )
        NoInternetPopup(showNoInternetPopup) { showNoInternetPopup = false }
    } // 🔥 Outermost Box Ends Here
}

// ═══════════════════════════════════════════════════════
// COUNTRY PILL ROW (Horizontal scroll — LazyRow)
// ═══════════════════════════════════════════════════════
@Composable
private fun CountryPillRow(
    selected: String,
    onSelect: (String) -> Unit,
    languageCode: String
) {
    val countryRowState = rememberLazyListState()
    val selectedIndex = countryPills.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    LaunchedEffect(selectedIndex) {
        countryRowState.animateScrollToItem(selectedIndex)
    }
    LazyRow(
        state = countryRowState,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .graphicsLayer { translationY = -3.dp.toPx() }
            .height(40.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        userScrollEnabled = true
    ) {
        items(countryPills.size) { index ->
            val pill = countryPills[index]
            val active = selected == pill.value

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (active) Color(0xFF2563EB) else Color.White)
                    .clickable(
                        interactionSource = null,
                        indication = null
                    ) { onSelect(pill.value) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (pill.country == null) {
                    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                        val stroke = Stroke(
                            width = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                        val c = if (active) Color.White else Color(0xFF1E1E1E)
                        drawCircle(
                            color = c,
                            radius = size.minDimension * 0.42f,
                            center = Offset(size.width / 2f, size.height / 2f),
                            style = stroke
                        )
                        drawLine(
                            color = c,
                            start = Offset(size.width * 0.08f, size.height / 2f),
                            end = Offset(size.width * 0.92f, size.height / 2f),
                            strokeWidth = stroke.width,
                            cap = StrokeCap.Round
                        )
                        drawOval(
                            color = c,
                            topLeft = Offset(size.width * 0.33f, size.height * 0.08f),
                            size = Size(size.width * 0.34f, size.height * 0.84f),
                            style = stroke
                        )
                    }
                } else {
                    CountryFlagImage(pill.country, Modifier.size(20.dp, 14.dp))
                }

                Text(
                    text = if (pill.value == "all") nativeText(languageCode, "all") else pill.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) Color.White else Color(0xFF374151),
                    maxLines = 1
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════
// ROOM CARD
// ═══════════════════════════════════════════════════════
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun RoomListCard(
    room: HurryRoom,
    onRoom: (HurryRoom) -> Unit,
    modifier: Modifier = Modifier,
    entryLoading: Boolean = false,
    rankFrameUrl: String? = null
) {
    // Resolve the image URL once per room identity instead of rebuilding it on
    // every scroll-driven recomposition.
    val roomImageModel = remember(room.image) {
        val rawImage = room.image.trim()
        val activeRoomApi = "https://zyora-group-voice-chat.onrender.com"
        when {
            isPlaceholderRoomImage(rawImage) -> ""
            rawImage.startsWith("http://", ignoreCase = true) ||
                rawImage.startsWith("https://", ignoreCase = true) -> rawImage
            rawImage.startsWith("data:image/", ignoreCase = true) -> rawImage
            rawImage.startsWith("/") ||
                listOf(
                    "api/", "uploads/", "storage/", "user-uploads/",
                    "room-dp/", "user-dp/", "room-images/", "profile-images/",
                    "profile-image/", "user-images/", "images/"
                ).any { rawImage.startsWith(it, ignoreCase = true) } ->
                "$activeRoomApi/${rawImage.trimStart('/')}"
            else -> RAW + rawImage.trimStart('/')
        }
    }

    Column(modifier.fillMaxWidth().clickable(
        enabled = !entryLoading,
        interactionSource = null,
        indication = null
    ) { onRoom(room) }) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFE5E7EB))
        ) {
            DefaultUserAvatarIcon(modifier = Modifier.fillMaxSize())
            FallbackAsyncImage(
                model = roomImageModel,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            if (!rankFrameUrl.isNullOrBlank()) {
                AsyncImage(
                    model = rankFrameUrl,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                    contentScale = ContentScale.FillBounds
                )
            }

            // Keep the existing live-count/equalizer appearance without per-card
            // timers or infinite animations that continuously recompose while scrolling.
            val liveCount = remember(room.id) { (1000..4999).random() }
            val barLevels = remember(room.id) { listOf(0.55f, 0.85f, 0.4f) }

            Row(
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 7.dp, bottom = 2.dp) 
                    .padding(horizontal = 5.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    liveCount.toString(),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Row(
                    modifier = Modifier.height(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    barLevels.forEach { level ->
                        Box(
                            Modifier.width(2.dp).height((3f + level * 9f).dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color.White)
                        )
                    }
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 1.dp, vertical = 0.5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            CountryFlagImage(room.country, Modifier.size(20.dp, 14.dp))
            
            val roomName = room.name.takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) && !it.equals("undefined", ignoreCase = true) } ?: "Zyora_User"
            
            Text(
                text = roomName,
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                color = Color(0xFF202124),
                maxLines = 1,
                modifier = Modifier.weight(1f).then(
                    if (roomName.length > 16) {
                        Modifier.basicMarquee(iterations = 1, velocity = 25.dp)
                    } else {
                        Modifier
                    }
                )
            )
        }
    }
}

// ═══════════════════════════════════════════════════════
// HOUSE ICON 
// ═══════════════════════════════════════════════════════
@Composable
fun HurryHouseIcon(selected: Boolean = false) {
    Image(
        painter = painterResource(id = R.drawable.home_house_icon),
        contentDescription = null,
        modifier = Modifier.size(68.dp),
        contentScale = ContentScale.Fit
    )
}

// ═══════════════════════════════════════════════════════
// CATEGORY CARD
// ═══════════════════════════════════════════════════════
@Composable
private fun KeptRoomFloatingButton(
    room: HurryRoom,
    dragging: Boolean,
    onDraggingChange: (Boolean) -> Unit,
    onOpen: () -> Unit,
    onExit: () -> Unit
) {
    var dragOffset by remember(room.id) { mutableStateOf(Offset.Zero) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val musicTransition = rememberInfiniteTransition(label = "home-kept-room-music")
    val musicPhase by musicTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "home-kept-room-wave"
    )

    Box(
        Modifier
            .offset { IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt()) }
            .size(60.dp)
            .border(2.dp, Color.White, CircleShape)
            .clip(CircleShape)
            .pointerInput(room.id) {
                detectDragGestures(
                    onDragStart = { onDraggingChange(true) },
                    onDragEnd = {
                        val exitThresholdY = with(density) { 50.dp.toPx() }
                        val exitThresholdX = with(density) { 20.dp.toPx() }
                        val shouldExit = dragOffset.y > exitThresholdY ||
                            (dragOffset.y > 20f && dragOffset.x > exitThresholdX)
                        onDraggingChange(false)
                        if (shouldExit) onExit()
                        dragOffset = Offset.Zero
                    },
                    onDragCancel = {
                        onDraggingChange(false)
                        dragOffset = Offset.Zero
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dragOffset += amount
                    }
                )
            }
            .clickable(enabled = !dragging) { onOpen() },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = room.image,
            contentDescription = "Kept room",
            modifier = Modifier.fillMaxSize().clip(CircleShape),
            contentScale = ContentScale.Crop
        )
        Canvas(Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val heights = listOf(0.30f, 0.48f, 0.36f)
            val offsets = listOf(-7f, 0f, 7f)
            heights.forEachIndexed { index, base ->
                val pulse = kotlin.math.abs(kotlin.math.sin((musicPhase * 2f * Math.PI) + index * 1.35f)).toFloat()
                val halfHeight = size.height * (base * (0.55f + pulse * 0.65f)) / 2f
                drawLine(
                    color = Color.White,
                    start = Offset(centerX + offsets[index].dp.toPx(), centerY - halfHeight),
                    end = Offset(centerX + offsets[index].dp.toPx(), centerY + halfHeight),
                    strokeWidth = 2.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

// Exact LeaderboardRealAvatar jaisa behavior: koi stale/purani DP nahi chipkegi agar DP hat jaye.
@Composable
private fun HomeLeaderboardAvatar(
    model: String,
    modifier: Modifier
) {
    val source = model.trim()
    val valid = source.isNotBlank() && !source.equals("null", true) && !source.equals("undefined", true)
    if (!valid) {
        DefaultUserAvatarIcon(modifier = modifier)
        return
    }
    val painter = coil3.compose.rememberAsyncImagePainter(model = source)
    Box(modifier = modifier) {
        DefaultUserAvatarIcon(modifier = Modifier.fillMaxSize())
        Image(
            painter = painter,
            contentDescription = "Leaderboard top avatar",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}

@Composable
private fun HurryCategoryCard(
    label: String,
    bg: Int,
    topThreeAvatars: List<String>,
    modifier: Modifier = Modifier,
    avatarFrameScale: Float = 1f,
    onClick: () -> Unit = {}
) {
    Box(modifier.height(92.dp).clip(RoundedCornerShape(16.dp)).clickable { onClick() }) {
        Image(painter = painterResource(id = bg), contentDescription = label, modifier = Modifier.fillMaxSize().offset(y = 1.dp).graphicsLayer { val s = if (label.equals("Honour", true)) 1.08f else 1.02f; scaleX = s; scaleY = s }, contentScale = ContentScale.Fit)
        Text(text = label.uppercase(), modifier = Modifier.fillMaxWidth().padding(top = 16.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center, fontSize = 11.sp, fontWeight = FontWeight.Black, color = Color.White)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 3.dp, end = 3.dp, bottom = 2.dp)
                .graphicsLayer {
                    val clamped = avatarFrameScale.coerceIn(0f, 1f)
                    scaleX = clamped
                    scaleY = clamped
                    alpha = clamped
                }
        ) {
            Row(Modifier.matchParentSize().offset(x = (-2).dp, y = 0.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                (0..2).forEach { index ->
                    val avatar = topThreeAvatars.getOrNull(index).orEmpty()
                    val avatarModifier = Modifier
                        .offset(x = if (index == 0) (-2).dp else if (index == 2) 4.dp else 0.dp, y = if (index == 1) (-1).dp else 1.dp)
                        .size(if (index == 1) 31.dp else 26.dp)
                        .clip(RoundedCornerShape(50))
                    if (avatar.isBlank()) {
                        DefaultUserAvatarIcon(modifier = avatarModifier)
                    } else {
                        HomeLeaderboardAvatar(
                            model = avatar,
                            modifier = avatarModifier
                        )
                    }
                    if (index != 2) Spacer(Modifier.width(2.dp))
                }
            }
            Image(painter = painterResource(id = CARD_FRAME), contentDescription = null, modifier = Modifier.fillMaxWidth().wrapContentHeight(), contentScale = ContentScale.FillWidth)
        }
    }
}

@Composable
fun HurryBottomNav(
    tab: HurryTab,
    languageCode: String = "en",
    unreadMessageCount: Int = 0,
    onTab: (HurryTab) -> Unit,
    discoverSelected: Boolean = false,
    onDiscover: (() -> Unit)? = null
) {
    val currentOnDiscover by rememberUpdatedState(onDiscover)
    SideEffect {
        if (onDiscover != null) {
            HurryBottomNavBridge.onDiscover = onDiscover
        }
    }
    val activeTab: HurryTab? = if (discoverSelected) null else tab

    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.White)
            .navigationBarsPadding()
            .height(72.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        NavItem(
            which = HurryTab.HOME,
            selected = activeTab,
            onTab = onTab,
            label = nativeText(languageCode, "home")
        )
        DiscoverNavItem(
            selected = discoverSelected,
            label = "Discover",
            onClick = {
                val action = currentOnDiscover ?: HurryBottomNavBridge.onDiscover
                if (tab != HurryTab.HOME) {
                    onTab(HurryTab.HOME)
                }
                action?.invoke()
            }
        )
        NavItem(
            which = HurryTab.MESSAGE,
            selected = activeTab,
            onTab = onTab,
            label = nativeText(languageCode, "message"),
            unreadMessageCount = unreadMessageCount
        )
        NavItem(
            which = HurryTab.ME,
            selected = activeTab,
            onTab = onTab,
            label = nativeText(languageCode, "me")
        )
    }
}

@Composable
private fun DiscoverNavItem(
    selected: Boolean,
    label: String,
    onClick: () -> Unit
) {
    Column(
        Modifier
            .width(72.dp)
            .clickable(
                interactionSource = null,
                indication = null
            ) { if (!selected) onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        HurryDiscoverIcon(active = selected, modifier = Modifier.size(34.dp))
        Text(
            label,
            fontSize = 12.sp,
            color = if (selected) Color.Black else Color(0xFF6B7280)
        )
    }
}

@Composable
fun HurryDiscoverIcon(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val s = size.minDimension / 36f
        val cx = 18f * s
        val cy = 18f * s
        val planetRadius = 10.6f * s
        val ringRx = 14.8f * s
        val ringRy = 6.0f * s
        val ringDy = 0.8f * s
        val ringTopLeft = Offset(cx - ringRx, cy + ringDy - ringRy)
        val ringSize = Size(ringRx * 2f, ringRy * 2f)

        val fillColor = if (active) Color(0xFF3B82F6) else Color.White
        val strokeColor = Color(0xFF1D1D1F)
        val strokeWidth = 2.4f * s

        // 1. Back + outer ears of tilted ring
        rotate(degrees = 40f, pivot = Offset(cx, cy)) {
            drawOval(
                color = strokeColor,
                topLeft = ringTopLeft,
                size = ringSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // 2. Planet fill (same blue as Home/Message/Me when active) + dark outline
        drawCircle(
            color = fillColor,
            radius = planetRadius,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = strokeColor,
            radius = planetRadius,
            center = Offset(cx, cy),
            style = Stroke(width = strokeWidth)
        )

        // 3. Front arc of tilted ring passing over planet
        rotate(degrees = 40f, pivot = Offset(cx, cy)) {
            drawArc(
                color = strokeColor,
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = ringTopLeft,
                size = ringSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
            )
        }

        // 4. Inner dot (upper-right)
        drawCircle(
            color = strokeColor,
            radius = 2.2f * s,
            center = Offset(cx + 3.8f * s, cy - 2.6f * s)
        )
    }
}

@Composable
private fun NavItem(
    which: HurryTab,
    selected: HurryTab?,
    onTab: (HurryTab) -> Unit,
    label: String,
    unreadMessageCount: Int = 0
) {
    Column(
        Modifier
            .width(72.dp)
            .clickable(
                interactionSource = null,
                indication = null
            ) { onTab(which) }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        if (which == HurryTab.MESSAGE) {
            Box(Modifier.size(34.dp)) {
                HurryMessageIcon(active = which == selected, modifier = Modifier.size(34.dp).align(Alignment.Center))
                if (unreadMessageCount > 0) {
                    Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-2).dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color.Red),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (unreadMessageCount > 9) "9+" else unreadMessageCount.toString(),
                            color = Color.White,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        } else Canvas(Modifier.size(34.dp)) {
            val s = size.minDimension / 36f
            val active = which == selected
            val fill = if (active) Color(0xFF3B82F6) else Color.White
            val stroke = Color(0xFF1D1D1F)
            fun path(block: Path.() -> Unit) = Path().apply(block)

            when (which) {
                HurryTab.HOME -> {
                    val q = path {
                        moveTo(18*s,2.8f*s)
                        cubicTo(20.2f*s,2.8f*s,30.2f*s,8.2f*s,30.2f*s,12.6f*s)
                        lineTo(30.2f*s,23.2f*s)
                        cubicTo(30.2f*s,27.8f*s,28f*s,31f*s,18f*s,31f*s)
                        cubicTo(8f*s,31f*s,5.8f*s,27.8f*s,5.8f*s,23.2f*s)
                        lineTo(5.8f*s,12.6f*s)
                        cubicTo(5.8f*s,8.2f*s,15.8f*s,2.8f*s,18f*s,2.8f*s)
                        close()
                    }
                    drawPath(path = q, color = fill)
                    drawPath(path = q, color = stroke, style = Stroke(2.4f*s, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawPath(path = path {
                        moveTo(12.2f*s,14.2f*s)
                        cubicTo(13.3f*s,12.6f*s,14.9f*s,12.1f*s,16.8f*s,13.4f*s)
                    }, stroke, style = Stroke(1.8f*s, cap = StrokeCap.Round))
                    drawPath(path = path {
                        moveTo(11.2f*s,20.8f*s)
                        cubicTo(12.5f*s,24.2f*s,21f*s,25.6f*s,24.3f*s,20.2f*s)
                    }, stroke, style = Stroke(1.8f*s, cap = StrokeCap.Round))
                }
                HurryTab.MESSAGE -> {
                    val q = path {
                        moveTo(6f*s,10.5f*s)
                        cubicTo(6f*s,7f*s,8.3f*s,5f*s,12.2f*s,5f*s)
                        lineTo(23.8f*s,5f*s)
                        cubicTo(27.7f*s,5f*s,30f*s,7f*s,30f*s,10.5f*s)
                        lineTo(30f*s,16.5f*s)
                        cubicTo(30f*s,20f*s,27.7f*s,22f*s,23.8f*s,22f*s)
                        lineTo(21f*s,22f*s)
                        lineTo(17.5f*s,27.2f*s)
                        cubicTo(17f*s,28f*s,15.8f*s,28f*s,15.2f*s,27.2f*s)
                        lineTo(12.2f*s,22f*s)
                        cubicTo(8.3f*s,22f*s,6f*s,20f*s,6f*s,16.5f*s)
                        close()
                    }
                    drawPath(path = q, color = fill)
                    drawPath(path = q, color = stroke, style = Stroke(2.4f*s))
                    drawPath(path = path {
                        moveTo(12f*s,14.5f*s)
                        cubicTo(13.5f*s,12.5f*s,15.5f*s,14.5f*s,19.5f*s,12.5f*s)
                        cubicTo(21.5f*s,14.5f*s,24f*s,14.5f*s,24f*s,14.5f*s)
                    }, stroke, style = Stroke(1.8f*s, cap = StrokeCap.Round))
                }
                HurryTab.ME -> {
                    val q = path {
                        moveTo(18f*s,4.5f*s)
                        cubicTo(23.5f*s,4.5f*s,28f*s,8.5f*s,27.2f*s,13.8f*s)
                        lineTo(26.2f*s,19.8f*s)
                        cubicTo(26f*s,21.2f*s,27.2f*s,22.5f*s,28.6f*s,23.1f*s)
                        cubicTo(30.6f*s,24f*s,31f*s,26.2f*s,29f*s,27.5f*s)
                        cubicTo(27.5f*s,28.5f*s,25f*s,28.8f*s,22f*s,28.8f*s)
                        lineTo(14f*s,28.8f*s)
                        cubicTo(11f*s,28.8f*s,8.5f*s,28.5f*s,7f*s,27.5f*s)
                        cubicTo(5f*s,26.2f*s,5.4f*s,24f*s,7.4f*s,23.1f*s)
                        cubicTo(8.8f*s,22.5f*s,10f*s,21.2f*s,9.8f*s,19.8f*s)
                        lineTo(8.8f*s,13.8f*s)
                        cubicTo(8f*s,8.5f*s,12.5f*s,4.5f*s,18f*s,4.5f*s)
                        close()
                    }
                    drawPath(path = q, color = fill)
                    drawPath(path = q, color = stroke, style = Stroke(2.4f*s))
                    drawCircle(color = stroke, radius = 1.6f*s, center = androidx.compose.ui.geometry.Offset(14f*s,15f*s))
                    drawCircle(color = stroke, radius = 1.6f*s, center = androidx.compose.ui.geometry.Offset(22f*s,15f*s))
                }
            }
        }
        Text(
            label,
            fontSize = 12.sp,
            color = if (which == selected) Color.Black else Color(0xFF6B7280)
        )
    }
}
