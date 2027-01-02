package com.hurry.voicechat


import android.content.Intent
import android.net.Uri
import android.media.MediaMetadataRetriever
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.asImageBitmap
import android.os.Handler
import android.os.Looper
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import org.json.JSONArray
import org.json.JSONObject
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.basicMarquee
import coil3.compose.AsyncImage
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// Send room commands through one Socket.IO transport; the server dispatches
// the action to its existing validated handler.
private fun Socket.emitRoomAction(action: String, payload: JSONObject): Socket {
    emit("zyora_universal_event", JSONObject()
        .put("schemaVersion", 1)
        .put("action", action)
        .put("payload", payload))
    return this
}


// Copy only after a deliberate two-second hold; release/cancel before then does nothing.
internal fun Modifier.twoSecondLongPress(onLongPress: () -> Unit): Modifier = pointerInput(onLongPress) {
    detectTapGestures(
        onPress = {
            val released = withTimeoutOrNull(1_000L) { tryAwaitRelease() }
            if (released == null) onLongPress()
        }
    )
}

// Room Admin Tag image kept in code for future use
const val ROOM_ADMIN_TAG = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261107_154649.png"

// Optimized Shader-like CPU logic to prevent room hanging
@Composable
fun TransparentGreenImage(url: String, modifier: Modifier = Modifier) {
    var bitmap by remember(url) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(url) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                // This artwork is displayed in a small room control. Decode it at a
                // bounded resolution instead of allocating a full-resolution bitmap,
                // a second ARGB copy and a full IntArray at the source image size.
                val connection = (ZyoraHttpGateway.openConnection(url) as java.net.HttpURLConnection).apply {
                    connectTimeout = 7_000
                    readTimeout = 9_000
                    useCaches = true
                }
                val encoded = try {
                    connection.inputStream.use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8 * 1024)
                        var total = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            check(total <= MAX_GREEN_IMAGE_BYTES) { "Room artwork exceeds safe decode limit" }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }
                } finally {
                    connection.disconnect()
                }
                if (encoded.isEmpty()) return@runCatching null
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(encoded, 0, encoded.size, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                var sampleSize = 1
                while (
                    bounds.outWidth / sampleSize > MAX_GREEN_IMAGE_DIMENSION ||
                    bounds.outHeight / sampleSize > MAX_GREEN_IMAGE_DIMENSION ||
                    (bounds.outWidth.toLong() / sampleSize) * (bounds.outHeight.toLong() / sampleSize) > MAX_GREEN_IMAGE_PIXELS
                ) {
                    sampleSize *= 2
                }
                val decoded = android.graphics.BitmapFactory.decodeByteArray(
                    encoded, 0, encoded.size,
                    android.graphics.BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                    }
                ) ?: return@runCatching null
                val result = if (decoded.isMutable && decoded.config == android.graphics.Bitmap.Config.ARGB_8888) {
                    decoded
                } else {
                    val mutableCopy = decoded.copy(android.graphics.Bitmap.Config.ARGB_8888, true)
                    decoded.recycle()
                    mutableCopy ?: return@runCatching null
                }
                val width = result.width
                val height = result.height
                val pixels = IntArray(width * height)
                result.getPixels(pixels, 0, width, 0, 0, width, height)
                for (i in pixels.indices) {
                    val color = pixels[i]
                    val red = (color shr 16) and 0xFF
                    val green = (color shr 8) and 0xFF
                    val blue = color and 0xFF
                    if (green > 90 && green > red * 1.1 && green > blue * 1.1) {
                        pixels[i] = android.graphics.Color.TRANSPARENT
                    }
                }
                result.setPixels(pixels, 0, width, 0, 0, width, height)
                result
            }.getOrNull()
        }
    }
    bitmap?.let { Image(bitmap = it.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit) }
}

private const val MAX_GREEN_IMAGE_DIMENSION = 1024
private const val MAX_GREEN_IMAGE_PIXELS = 1_048_576L
private const val MAX_GREEN_IMAGE_BYTES = 12 * 1024 * 1024
@Composable
fun SystemBellIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val scaleX = size.width / 512f
        val scaleY = size.height / 512f
        drawCircle(color = Color(0xFF1685FF), radius = 65f * scaleX, center = Offset(256f * scaleX, 256f * scaleY))
        val bellPath = Path().apply {
            moveTo(256f * scaleX, 229f * scaleY)
            cubicTo(246f * scaleX, 229f * scaleY, 241f * scaleX, 238f * scaleY, 241f * scaleX, 249f * scaleY)
            lineTo(241f * scaleX, 258f * scaleY)
            cubicTo(241f * scaleX, 267f * scaleY, 237f * scaleX, 273f * scaleY, 232f * scaleX, 279f * scaleY)
            quadraticBezierTo(230f * scaleX, 282f * scaleY, 235f * scaleX, 282f * scaleY)
            lineTo(277f * scaleX, 282f * scaleY)
            quadraticBezierTo(282f * scaleX, 282f * scaleY, 280f * scaleX, 279f * scaleY)
            cubicTo(275f * scaleX, 273f * scaleY, 271f * scaleX, 267f * scaleY, 271f * scaleX, 258f * scaleY)
            lineTo(271f * scaleX, 249f * scaleY)
            cubicTo(271f * scaleX, 238f * scaleY, 266f * scaleX, 229f * scaleY, 256f * scaleX, 229f * scaleY)
            close()
        }
        drawPath(bellPath, color = Color.White)
        drawOval(color = Color.White, topLeft = Offset((256f - 5f) * scaleX, (288f - 3.5f) * scaleY), size = androidx.compose.ui.geometry.Size(10f * scaleX, 7f * scaleY))
    }
}

@Composable
private fun ThickBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    activeColor: Color = Color(0xFF3B82F6),
    inactiveColor: Color = Color.White.copy(alpha = 0.15f),
    onProgressChange: ((Float) -> Unit)? = null
) {
    var barWidth by remember { mutableIntStateOf(0) }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(inactiveColor)
            .onSizeChanged { barWidth = it.width }
            .then(
                if (onProgressChange != null) {
                    Modifier
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                if (barWidth > 0) onProgressChange((offset.x / barWidth).coerceIn(0f, 1f))
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, _ ->
                                if (barWidth > 0) onProgressChange((change.position.x / barWidth).coerceIn(0f, 1f))
                            }
                        }
                } else Modifier
            )
    ) {
        Box(
            Modifier
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(height / 2))
                .background(activeColor)
        )
    }
}

data class RoomPageOwner(val id:String="",val uid:String="",val accountId:String="",val name:String="Room",val image:String="",val country:String="")
data class RoomPageCurrentUser(val id:String="",val uid:String="",val accountId:String="",val name:String="User",val image:String="",val gender:String="",val country:String="",val countryCode:String="")
data class NativeRoomSeat(val number:Int,val occupied:Boolean=false,val locked:Boolean=false,val muted:Boolean=false,val selfMuted:Boolean=false,val speaking:Boolean=false,val userName:String="",val userImage:String="",val accountId:String="",val gifSrc:String="",val gifTimestamp:Long=0L,val gifDurationMs:Long=5000L,val gifScale:Float=0.8f)
data class NativeMention(val accountId: String, val name: String)
data class NativeRoomMessage(val id:String,val text:String,val sender:String,val senderImage:String,val senderAccountId:String="",val timestamp:Long=System.currentTimeMillis(),val type:String="message",val mentions: List<NativeMention> = emptyList(),val imageUrl:String="",val giftName:String="",val giftMultiplier:Int=1,val giftWinAmount:Long=0L,val senderLevel:Int=0)
data class NativeEntryToast(val id:String,val name:String,val image:String,val vehicleVideo:String="",val accountId:String="",val vehicleItemId:String="")
data class NativeRoomKickNotice(val id:String,val targetName:String,val targetImage:String,val actorName:String,val actorImage:String,val actorRole:String,val timestamp:Long=System.currentTimeMillis())

@Composable
fun RoomPage(
    roomOwner: RoomPageOwner,
    currentUser: RoomPageCurrentUser,
    onClose:()->Unit={},
    onOpenPublicProfile:(RoomProfileUser)->Unit={},
    onBack:()->Unit=onClose,
    onKeepRoom:(String,String,String)->Unit={_,_,_->},
    onFollowToggle:(String,Boolean)->Unit={_,_->},
    onRoomSupport:()->Unit={},
    onOpenEventCarnival:()->Unit={},
    onOpenOneDollarRecharge:()->Unit={},
    onJoinRoom:(String)->Unit={},
    onKickNotice:(JSONObject)->Unit={},
    isCovered: Boolean = false
) {
    val roomId=roomOwner.id.ifBlank{roomOwner.accountId.ifBlank{roomOwner.uid.ifBlank{"default-room"}}}
    val roomOwnerAccountId = roomOwner.accountId.ifBlank { roomOwner.id.ifBlank { roomOwner.uid.ifBlank { roomId } } }
    val isLogoRoom = roomOwnerAccountId in setOf("100002", "100003", "500002")
    val accountId=currentUser.accountId.ifBlank{currentUser.uid.ifBlank{currentUser.id.ifBlank{"guest"}}}
    val clipboard = LocalClipboardManager.current
    val appContext = LocalContext.current
    // Shared by room socket callbacks and the chat composer; keep these in the
    // RoomPage composition scope rather than inside DisposableEffect.
    val roomAuthPrefs = remember(appContext) {
        appContext.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE)
    }
    val cachedLevelExp = remember(accountId) {
        roomAuthPrefs.getLong("levelExp", 0L).coerceAtLeast(0L)
    }
    val canonicalOwnLevel = remember(accountId) {
        val cachedLevel = maxOf(
            roomAuthPrefs.getInt("level", 0).coerceIn(0, 100),
            zyoraLevelProgress(cachedLevelExp).level
        )
        java.util.concurrent.atomic.AtomicInteger(cachedLevel)
    }
    // Keep only the last selected room song across process/app restarts.
    // The room session itself is deliberately not restored.
    val lastMusicPrefs = remember { appContext.getSharedPreferences("zyora_last_room_music", android.content.Context.MODE_PRIVATE) }
    val lastMusicKey = "last_track_$accountId"
    // Seat occupancy is live room-session state only; never persist or restore it locally.
    val savedRoomTrack = remember(accountId) {
        runCatching {
            val saved = lastMusicPrefs.getString(lastMusicKey, null) ?: return@runCatching null
            val json = JSONObject(saved)
            NativeMusicTrack(
                id = json.optString("id"),
                name = json.optString("name"),
                url = json.optString("url"),
                duration = json.optLong("duration", 0L)
            ).takeIf { it.url.isNotBlank() && it.name.isNotBlank() }
        }.getOrNull()
    }
    fun persistLastRoomTrack(track: NativeMusicTrack?) {
        if (track == null) {
            lastMusicPrefs.edit().remove(lastMusicKey).apply()
        } else {
            lastMusicPrefs.edit().putString(lastMusicKey, JSONObject()
                .put("id", track.id)
                .put("name", track.name)
                .put("url", track.url)
                .put("duration", track.duration)
                .toString()).apply()
        }
    }
    // Use exactly the same wallet identity priority as CoinsNativePage.
    // The wallet page keys MongoDB balances by Firebase UID first, then accountId.
    // Using accountId here created a separate zero-balance wallet, so Lucky Bag
    // incorrectly rejected sends even while Mine > Wallet showed sufficient coins.
    val canonicalWalletUserId = appContext.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE)
        .getString("uid", null)?.takeIf { it.isNotBlank() }
        ?: accountId.ifBlank { currentUser.uid.ifBlank { currentUser.id } }
    // Seed the room picker from the same wallet snapshot used by Mine > Wallet.
    // Without this, RoomPage starts at zero while its asynchronous server read is pending.
    var roomWalletBalance by remember(canonicalWalletUserId) {
        mutableLongStateOf(
            appContext.getSharedPreferences("zyora_wallet_cache", android.content.Context.MODE_PRIVATE)
                .getLong("balance_$canonicalWalletUserId", 0L).coerceAtLeast(0L)
        )
    }
    var roomWalletEventAt by remember(canonicalWalletUserId) { mutableLongStateOf(0L) }
    // Ignore wallet GET responses that started before a newer wallet event or debit.
    val roomWalletEventGeneration = remember(canonicalWalletUserId) { java.util.concurrent.atomic.AtomicLong(0L) }
    // Keep the room's visible balance in step with local game/wallet writes.
    // This is a SharedPreferences observer, not a network/socket subscription.
    DisposableEffect(canonicalWalletUserId, accountId) {
        val prefs = appContext.getSharedPreferences("zyora_wallet_cache", android.content.Context.MODE_PRIVATE)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == "balance_$canonicalWalletUserId" || key == "balance_$accountId") {
                val latest = changed.getLong("balance_$canonicalWalletUserId", changed.getLong("balance_$accountId", roomWalletBalance)).coerceAtLeast(0L)
                roomWalletEventGeneration.incrementAndGet()
                roomWalletBalance = (latest + NativeWalletPending.delta(appContext, canonicalWalletUserId)).coerceAtLeast(0L)
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var showGift by remember { mutableStateOf(false) }

    // Room wallet state is hydrated and kept current through the authenticated
    // wallet_subscribe / wallet_balance_updated Socket.IO channel. Gift Picker
    // opens from the shared local snapshot and never triggers a wallet HTTP refresh.

    val currentProfileKeys = listOf(currentUser.uid, currentUser.id, currentUser.accountId, accountId).filter { it.isNotBlank() }.distinct()
    var cachedCurrentProfile by remember(currentProfileKeys) { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(currentProfileKeys) {
        val cached = withContext(Dispatchers.IO) {
            val profileDb = NativeIndexDatabase(appContext)
            currentProfileKeys.firstNotNullOfOrNull { key ->
                runCatching { profileDb.loadProfile(key) }.getOrNull()
            }
        }
        // Render the local snapshot immediately, then reconcile it with the canonical
        // MongoDB profile. Never let a placeholder "User" cache mask a real profile name.
        cachedCurrentProfile = cached
        val remote = runCatching {
            ProfilePersistence.load(
                TargetUser(
                    id = currentUser.id.ifBlank { accountId },
                    uid = currentUser.uid.ifBlank { currentUser.id.ifBlank { accountId } },
                    accountId = accountId,
                    displayAccountNumber = accountId
                )
            )
        }.getOrNull()
        if (remote != null) {
            val remoteAvatar = sequenceOf("image", "avatar", "profileImageUrl", "dp", "photoURL")
                .map { remote.optString(it, "").trim() }
                .firstOrNull { it.startsWith("http", true) }
            if (remoteAvatar != null) ZyoraStartupWarm.prefetchRoomImages(appContext, listOf(remoteAvatar), limit = 1)
            val remoteName = sequenceOf("name", "displayName", "userName", "nickname")
                .map { remote.optString(it, "").trim() }
                .firstOrNull { it.isNotBlank() && it != "null" && !it.equals("User", ignoreCase = true) }
            val remoteImage = sequenceOf("image", "avatar", "profileImageUrl", "dp", "photoURL")
                .map { remote.optString(it, "").trim() }
                .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }
            val merged = JSONObject(cached?.toString() ?: "{}")
            if (remoteName != null) merged.put("name", remoteName)
            if (remoteImage != null) merged.put("image", remoteImage)
            if (remoteName != null || remoteImage != null) {
                withContext(Dispatchers.IO) {
                    val profileDb = NativeIndexDatabase(appContext)
                    currentProfileKeys.forEach { key -> profileDb.saveProfile(key, merged) }
                }
                cachedCurrentProfile = merged
            }
        }
    }
    val roomDisplayName = cachedCurrentProfile?.let { profile ->
        val nested = profile.optJSONObject("profile") ?: profile.optJSONObject("userData") ?: profile.optJSONObject("user") ?: JSONObject()
        sequenceOf("name", "displayName", "userName", "username", "nickname", "fullName", "profileName")
            .flatMap { key -> sequenceOf(profile.optString(key, "").trim(), nested.optString(key, "").trim()) }
            .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" && !it.equals("User", ignoreCase = true) }
    } ?: currentUser.name.trim().takeIf { it.isNotBlank() && !it.equals("User", ignoreCase = true) } ?: "User"
    val roomDisplayImage = cachedCurrentProfile?.let { profile ->
        val nested = profile.optJSONObject("profile") ?: profile.optJSONObject("userData") ?: profile.optJSONObject("user") ?: JSONObject()
        sequenceOf("image", "dp", "photo", "photoURL", "photoUrl", "avatar", "avatarUrl", "profileImage", "profileImageUrl", "profile_image", "imageUrl", "picture", "profilePic", "profilePicture", "avatar_url")
            .flatMap { key -> sequenceOf(profile.optString(key, "").trim(), nested.optString(key, "").trim()) }
            .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" && !it.endsWith("/default-avatar.png", true) }
    } ?: currentUser.image.trim().takeIf { it.isNotBlank() && it != "null" && it != "undefined" && !it.endsWith("/default-avatar.png", true) }
        ?: ZYORA_DEFAULT_AVATAR_URL
    var copiedId by remember { mutableStateOf("") }
    // Room-info-only data is loaded when the sheet is opened, not during room entry.
    // This keeps non-critical member/admin lookups off the room join critical path.
    var showInfo by remember { mutableStateOf(false) }
    var showRoomShareRequest by remember { mutableStateOf(false) }
    var ownerVipId by remember(roomOwnerAccountId) { mutableStateOf("") }
    var ownerVipBadge by remember(roomOwnerAccountId) { mutableStateOf(false) }
    LaunchedEffect(roomOwnerAccountId, showInfo) {
        // Do not fetch non-critical owner profile/VIP details during room entry.
        // The information sheet is the only consumer, so defer the request until it opens.
        if (!showInfo || roomOwnerAccountId.isBlank()) return@LaunchedEffect
        val profiles = withContext(Dispatchers.IO) {
            val remote = runCatching {
                ProfilePersistence.load(TargetUser(
                    id = roomOwner.id.ifBlank { roomOwnerAccountId },
                    uid = roomOwner.uid.ifBlank { roomOwnerAccountId },
                    accountId = roomOwnerAccountId, name = roomOwner.name, image = roomOwner.image
                ))
            }.getOrNull()
            val cached = sequenceOf(roomOwnerAccountId, roomOwner.uid, roomOwner.id)
                .filter { it.isNotBlank() }
                .mapNotNull { key -> runCatching { NativeIndexDatabase(appContext).loadProfile(key) }.getOrNull() }
                .firstOrNull { it.has("vipId") }
            remote to cached
        }
        val remote = profiles.first
        val cached = profiles.second
        val candidate = sequenceOf(remote?.optString("vipId", "").orEmpty(), cached?.optString("vipId", "").orEmpty())
            .map { it.trim() }.firstOrNull { it.matches(Regex("\\d{1,20}")) }.orEmpty()
        val expiry = remote?.optLong("vipIdExpiresAt", cached?.optLong("vipIdExpiresAt", 0L) ?: 0L)
            ?: cached?.optLong("vipIdExpiresAt", 0L) ?: 0L
        val badge = (remote?.optBoolean("vipIdBadge", false) == true) ||
            remote?.optString("vipIdBadge", "").equals("true", true) ||
            (cached?.optBoolean("vipIdBadge", false) == true) ||
            cached?.optString("vipIdBadge", "").equals("true", true)
        val active = candidate.isNotBlank() && (expiry == 0L || expiry > System.currentTimeMillis()) && badge
        ownerVipId = if (active) candidate else ""
        ownerVipBadge = active
    }
    var roomName by remember{mutableStateOf(roomOwner.name.ifBlank{"Room"})}
    var roomImage by remember{mutableStateOf(roomOwner.image)}
    var announcement by remember{mutableStateOf("")}
    // One room-details HTTP read hydrates persisted room metadata on entry.
    // Seat/presence/chat/gifts remain Socket.IO live state and are not duplicated here.
    LaunchedEffect(roomId) {
        withContext(Dispatchers.IO) {
            var connection: java.net.HttpURLConnection? = null
            try {
                val url = java.net.URL(
                    SocketIOConfig.BASE_URL.trimEnd('/') + "/api/rooms?roomId=" +
                        java.net.URLEncoder.encode(roomId, "UTF-8")
                )
                connection = ZyoraHttpGateway.openConnection(url)
                connection.requestMethod = "GET"
                connection.connectTimeout = 2500
                connection.readTimeout = 3500
                connection.setRequestProperty("Accept", "application/json")
                if (connection.responseCode !in 200..299) return@withContext
                val payload = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                val room = payload.optJSONObject("room") ?: return@withContext
                withContext(Dispatchers.Main) {
                    roomName = room.optString("name").ifBlank { roomName }
                    val image = room.optString("dp").ifBlank { room.optString("image") }
                    if (image.isNotBlank() && image != "null") roomImage = image
                    announcement = room.optString("announcement").ifBlank { announcement }
                }
            } catch (_: Throwable) {
                // Keep the navigation-provided room metadata; socket join still proceeds.
            } finally {
                connection?.disconnect()
            }
        }
    }
    // Chat visibility is transient; the Room Settings announcement remains persisted.
    var showRoomSettingsAnnouncementInChat by remember(roomId) { mutableStateOf(false) }
    var roomAdminIds by remember(roomId) { mutableStateOf<List<String>>(emptyList()) }
    // Some seat snapshots identify the signed-in user by UID while admin lists use accountId.
    val currentUserSeatIds = setOf(accountId, currentUser.uid, currentUser.id).filter { it.isNotBlank() }.toSet()
    val seatAdminIds = remember(roomAdminIds, currentUserSeatIds) {
        if (roomAdminIds.any { it in currentUserSeatIds }) roomAdminIds + currentUserSeatIds else roomAdminIds
    }
    var locked by remember(roomId) { mutableStateOf(false) }
    var publicMsgOff by remember(roomId) { mutableStateOf(false) }
    var roomPassword by remember(roomId) { mutableStateOf("") }
    var roomAdminUsers by remember(roomId) { mutableStateOf<List<RoomInfoFollower>>(emptyList()) }
    var roomMicMode by remember(roomId) { mutableIntStateOf(appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).getInt("micMode_$roomId", 10)) }
    var roomTheme by remember(roomId) { mutableStateOf(appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).getString("theme_$roomId", "northern-light") ?: "northern-light") }
    var purchasedRoomThemeImage by remember(roomId) { mutableStateOf("") }
    var purchasedRoomThemeExpiresAt by remember(roomId) { mutableLongStateOf(0L) }
    var roomCustomThemeUrl by remember(roomId) {
        mutableStateOf(appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).getString("customTheme_$roomId", "").orEmpty())
    }

    // Built-in themes must never be checked against the paid Store inventory.
    // Previously every ID except Forest Night, Moon Light and Custom was treated
    // as a purchased theme. That made Lantern Tree / Northern Light / Sword Ruins
    // look "unowned" and silently overwrite the saved choice with Forest Night.
    val builtInRoomThemeIds = remember {
        setOf(
            "forest-night", "mood-light", "lantern-tree", "northern-light",
            "sword-ruins", "cornfield-portal", "deer-moonlight",
            "moon-light-new", "dark-night-flower", "custom"
        )
    }

    LaunchedEffect(roomId, roomTheme) {
        purchasedRoomThemeImage = ""
        purchasedRoomThemeExpiresAt = 0L
        if (roomTheme.isNotBlank() && roomTheme !in builtInRoomThemeIds) {
            val selectedThemeId = roomTheme
            // Distinguish a confirmed missing/expired purchase from a network or
            // server error. A temporary inventory failure must not erase a theme.
            val inventoryLookup = withContext(Dispatchers.IO) {
                runCatching {
                    val ownerId = roomOwner.accountId.ifBlank { roomOwner.id.ifBlank { roomOwner.uid } }
                    val items = loadNativeStoreInventorySnapshot(appContext, ownerId) ?: JSONArray()
                    (0 until items.length()).mapNotNull { items.optJSONObject(it) }
                        .firstOrNull { it.optString("itemId") == selectedThemeId &&
                            it.optString("tab") == "Theme" &&
                            it.optString("status", "active") != "pending" &&
                            (it.optLong("expiresAt") <= 0L || it.optLong("expiresAt") > System.currentTimeMillis()) }
                        ?.let { it.optString("image", "") to it.optLong("expiresAt") }
                }
            }
            // A cold local cache is not proof that the purchase expired. Only apply
            // a confirmed cached entitlement; never erase a theme because a GET failed.
            inventoryLookup.getOrNull()?.takeIf { it.first.isNotBlank() }?.let { purchased ->
                purchasedRoomThemeImage = purchased.first
                purchasedRoomThemeExpiresAt = purchased.second
                if (purchased.second > 0L) {
                    delay((purchased.second - System.currentTimeMillis()).coerceAtLeast(0L))
                    if (roomTheme == selectedThemeId && purchasedRoomThemeExpiresAt == purchased.second) {
                        roomTheme = "northern-light"
                        purchasedRoomThemeImage = ""
                        purchasedRoomThemeExpiresAt = 0L
                        appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE)
                            .edit().putString("theme_$roomId", "northern-light").apply()
                    }
                }
            }
        }
    }
    
    val roomSeatCachePrefs = remember(appContext) {
        appContext.getSharedPreferences("zyora_room_seat_cache", android.content.Context.MODE_PRIVATE)
    }
    val roomSeatCacheKey = "seat_${roomId}_${accountId}"
    fun saveLastRoomSeat(seat: NativeRoomSeat) {
        if (!seat.occupied || seat.accountId != accountId) return
        roomSeatCachePrefs.edit().putString(roomSeatCacheKey, JSONObject()
            .put("number", seat.number).put("accountId", accountId)
            .put("name", seat.userName).put("image", seat.userImage)
            .put("savedAt", System.currentTimeMillis()).toString()).apply()
    }
    fun clearLastRoomSeat() {
        roomSeatCachePrefs.edit().remove(roomSeatCacheKey).apply()
    }

    val luckyAnimation = rememberLuckyAnimationController(roomId)
    LuckyAnimationControllerEffects(luckyAnimation)
    var luckyGiftOrigin by luckyAnimation::origin
    val luckySeatCenters = luckyAnimation.seatCenters
    var roomRootSize by luckyAnimation::rootSize
    val luckyGiftFlights = luckyAnimation.flights
    var luckyGiftNotice by luckyAnimation::notice
    // One visible WIN only: every newer result replaces the previous badge.
    val luckyFloatingWins = remember(roomId) { mutableStateListOf<Pair<String, Long>>() }
    var luckyNoticeGeneration by luckyAnimation::noticeGeneration
    var showLuckyComboButton by luckyAnimation::showComboButton
    // Track initial Lucky sends independently so rapid sends never overwrite one transfer ID.
    val pendingLuckyInitialTransferIds = remember(roomId) { mutableStateListOf<String>() }
    // Track every rapid Combo request independently; one in-flight tap must not block the next.
    val pendingLuckyComboTransferIds = remember(roomId) {
        java.util.Collections.synchronizedSet(mutableSetOf<String>())
    }
    var luckyComboTimeLeft by luckyAnimation::comboTimeLeft
    var luckyComboGeneration by luckyAnimation::comboGeneration
    var luckyComboPending by luckyAnimation::comboPending
    var luckyComboClicksPending by remember(roomId) { mutableIntStateOf(0) }
    var lastLuckyComboPayload by luckyAnimation::lastComboPayload

    // Predict the same transfer-ID-seeded Lucky result as the server so the
    // winning badge appears on the tap frame, without waiting for MongoDB/socket.
    // The server remains authoritative for the actual persisted wallet credit.
    fun showLuckyRewardImmediately(transferId: String, spentAmount: Long) {
        if (transferId.isBlank() || spentAmount <= 0L) return
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(transferId.toByteArray(Charsets.UTF_8))
        val unsignedRoll = ((digest[0].toLong() and 0xFFL) shl 24) or
            ((digest[1].toLong() and 0xFFL) shl 16) or
            ((digest[2].toLong() and 0xFFL) shl 8) or
            (digest[3].toLong() and 0xFFL)
        val roll = unsignedRoll.toDouble() / 4294967295.0 * 10000.0
        // Keep the exact payout table used by Zyora-Server; the transfer ID
        // deterministically selects the result so it can render on the tap frame.
        // Rewards are intentionally occasional: average about one win per 8 sends.
        // The transfer-ID hash creates irregular gaps and matches the server result.
        val multiplier = when {
            roll < 8750.0 -> 0
            roll < 8897.0 -> 25
            roll < 9118.0 -> 50
            roll < 9412.0 -> 75
            roll < 9780.0 -> 100
            roll < 9927.0 -> 150
            else -> 200
        }
        if (multiplier <= 0) return
        val reward = spentAmount * multiplier.toLong() / 100L
        // Replace the previous WIN immediately; never stack reward rows.
        luckyFloatingWins.clear()
        luckyFloatingWins.add(transferId to reward)
    }
    val seenLuckyGiftTransferIds = remember(roomId) { java.util.Collections.synchronizedSet(mutableSetOf<String>()) }
    val seenRoomGiftTransferIds = remember(roomId) { java.util.Collections.synchronizedSet(mutableSetOf<String>()) }
    var showFloatingLuckyBag by remember { mutableStateOf(false) }
    var showLuckyBagCenterReveal by remember { mutableStateOf(false) }
    var showLuckyBagClaimedCard by remember { mutableStateOf(false) }
    var luckyBagSenderName by remember { mutableStateOf("") }
    var luckyBagSenderImage by remember { mutableStateOf("") }
    var luckyBagId by remember { mutableStateOf("") }
    var luckyBagExpiresAt by remember { mutableLongStateOf(0L) }
    var luckyBagSecondsLeft by remember { mutableIntStateOf(0) }
    var luckyBagClaiming by remember { mutableStateOf(false) }
    var luckyBagClaimError by remember { mutableStateOf<String?>(null) }
    var luckyBagClaimAmount by remember { mutableLongStateOf(0L) }
    // Hold Lucky Gift chat rows until the combo window closes; ordinary gifts remain immediate.
    val messages=remember{mutableStateListOf<NativeRoomMessage>()}
    var pendingLuckyChatMessages by remember(roomId) { mutableStateOf<List<NativeRoomMessage>>(emptyList()) }
    var luckyComboWindowWasVisible by remember(roomId) { mutableStateOf(false) }
    LaunchedEffect(showLuckyComboButton, pendingLuckyChatMessages) {
        if (showLuckyComboButton) {
            luckyComboWindowWasVisible = true
        } else if (luckyComboWindowWasVisible) {
            if (pendingLuckyChatMessages.isNotEmpty()) {
                pendingLuckyChatMessages.forEach { pending ->
                    val existingIndex = messages.indexOfLast { it.id == pending.id }
                    if (existingIndex >= 0) messages[existingIndex] = pending
                    else messages.add(pending)
                }
                pendingLuckyChatMessages = emptyList()
            }
            luckyComboWindowWasVisible = false
        }
    }

    LaunchedEffect(luckyBagExpiresAt) {
        while (luckyBagExpiresAt > 0L) {
            val remaining = ((luckyBagExpiresAt - System.currentTimeMillis() + 999L) / 1000L).coerceAtLeast(0L)
            luckyBagSecondsLeft = remaining.toInt()
            if (remaining <= 0L) {
                showFloatingLuckyBag = false
                break
            }
            kotlinx.coroutines.delay(1000L)
        }
    }

    LaunchedEffect(roomAdminIds, showInfo) {
        if (!showInfo) return@LaunchedEffect
        // Admin identity and permissions arrive in the authenticated room snapshot.
        // Resolve display fields from SQLite only; do not issue one /api/users search
        // request per admin whenever Room Info opens.
        roomAdminUsers = withContext(Dispatchers.IO) {
            val db = NativeIndexDatabase(appContext)
            roomAdminIds.distinct().map { adminId ->
                val saved = runCatching {
                    db.loadProfile("room_info_member:$adminId") ?: db.loadProfile(adminId)
                }.getOrNull()
                RoomInfoFollower(
                    adminId,
                    saved?.optString("name").orEmpty().takeIf { it.isNotBlank() && it != "null" } ?: "User",
                    saved?.optString("image").orEmpty().takeIf { it.isNotBlank() && it != "null" }.orEmpty(),
                    saved?.optString("country").orEmpty()
                )
            }
        }
    }

    LaunchedEffect(roomId, accountId) {
        // Restore only the locally saved lock state while the authenticated
        // room_snapshot supplies the canonical settings and admin list.
        val cachedLock = withContext(Dispatchers.IO) {
            runCatching { NativeIndexDatabase(appContext).loadRoomLock(roomId) }.getOrNull()
        }
        if (cachedLock != null) {
            locked = cachedLock.first
            if (accountId == roomOwnerAccountId) roomPassword = cachedLock.second
        }
    }
    var followed by remember{mutableStateOf(false)}
    var followedRoomUsers by remember(roomId) { mutableStateOf<List<RoomInfoFollower>>(emptyList()) }
    // Room snapshot follower entries may contain only an ID (or stale/placeholder
    // display fields). Resolve the signed-in follower from the canonical local
    // profile snapshot so their own DP/name/gender/country never render blank.
    fun roomInfoFollower(item: JSONObject): RoomInfoFollower {
        val id = sequenceOf("userId", "accountId", "uid", "id")
            .map { item.optString(it, "").trim() }
            .firstOrNull { it.isNotBlank() && it != "null" }.orEmpty()
        val ownIds = setOf(accountId, currentUser.id, currentUser.uid, currentUser.accountId)
            .map { it.trim() }.filter { it.isNotBlank() }.toSet()
        val isSelf = id.isNotBlank() && id in ownIds
        val nested = cachedCurrentProfile?.optJSONObject("profile")
            ?: cachedCurrentProfile?.optJSONObject("userData")
            ?: cachedCurrentProfile?.optJSONObject("user")
        fun valid(value: String): String = value.trim().takeIf {
            it.isNotBlank() && it != "null" && !it.equals("undefined", true) && !it.equals("User", true)
        }.orEmpty()
        fun cached(vararg keys: String): String = keys.asSequence()
            .map { key -> valid(cachedCurrentProfile?.optString(key, "").orEmpty())
                .ifBlank { valid(nested?.optString(key, "").orEmpty()) } }
            .firstOrNull { it.isNotBlank() }.orEmpty()
        val name = valid(item.optString("followerName", item.optString("name", "")))
            .ifBlank { if (isSelf) roomDisplayName else "" }
        val image = valid(item.optString("followerImage", item.optString("image", item.optString("avatar", ""))))
            .ifBlank { if (isSelf) roomDisplayImage else "" }
        val country = valid(item.optString("followerCountry", item.optString("country", "")))
            .ifBlank { if (isSelf) cached("country", "countryName", "nationality", "countryCode", "country_code")
                .ifBlank { currentUser.country.ifBlank { roomAuthPrefs.getString("country", "").orEmpty() } } else "" }
        val gender = valid(item.optString("followerGender", item.optString("gender", item.optString("sex", ""))))
            .ifBlank { if (isSelf) cached("gender", "sex").ifBlank { currentUser.gender.ifBlank { roomAuthPrefs.getString("gender", "").orEmpty() } } else "" }
        return RoomInfoFollower(id, name.ifBlank { "User" }, image, country, gender)
    }
    // Followers and this user's followed state are hydrated by room_snapshot
    // and patched by room_follow_updated. No per-open HTTP list/status reads.
    val roomEffectsPrefs = remember { appContext.getSharedPreferences("hurry_room_tools", android.content.Context.MODE_PRIVATE) }
    val entryEffectPrefKey = "entry_effect_$accountId"
    val giftEffectPrefKey = "gift_effect_$accountId"
    val speakerPrefKey = "speaker_enabled_$accountId"
    // These are device-local preferences keyed by the signed-in account.
    // Never inherit another room member's/room owner's previous room-level toggle.
    var entryEffectEnabled by remember(accountId) { mutableStateOf(roomEffectsPrefs.getBoolean(entryEffectPrefKey, true)) }
    var giftEffectEnabled by remember(accountId) { mutableStateOf(roomEffectsPrefs.getBoolean(giftEffectPrefKey, true)) }
    var speaker by remember(accountId) { mutableStateOf(roomEffectsPrefs.getBoolean(speakerPrefKey, true)) }
    var localVoiceSpeaking by remember { mutableStateOf(false) }
    // Public room messages stay ON unless the owner explicitly disables them.
    var showPublicMessageClosedToast by remember { mutableStateOf(false) }
    var roomToastText by remember { mutableStateOf("") }
    LaunchedEffect(roomToastText) {
        if (roomToastText.isNotBlank()) {
            kotlinx.coroutines.delay(1600)
            roomToastText = ""
        }
    }
    var showRoomOwnerBlockedToast by remember { mutableStateOf(false) }
    val isRoomOwner = accountId == roomOwnerAccountId || roomAdminIds.any { it.trim() in currentUserSeatIds }
    val canSendRoomPublicMessage = isRoomOwner || roomAdminIds.any { it == accountId }
    LaunchedEffect(showPublicMessageClosedToast) {
        if (showPublicMessageClosedToast) {
            kotlinx.coroutines.delay(1800)
            showPublicMessageClosedToast = false
        }
    }
    var showChat by remember{mutableStateOf(false)}
    val latestShowChat by rememberUpdatedState(showChat)
    var showMessageSheet by remember{mutableStateOf(false)}
    val roomUnreadPrefs = remember { appContext.getSharedPreferences("zyora_unread_messages", android.content.Context.MODE_PRIVATE) }
    var roomHasUnreadMessages by remember(accountId) {
        mutableStateOf(roomUnreadPrefs.getInt("unread_$accountId", 0) > 0)
    }
    DisposableEffect(accountId, roomUnreadPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key?.startsWith("unread_${accountId}_") == true) {
                val prefix = "unread_${accountId}_"
                val total = prefs.all.entries.asSequence()
                    .filter { it.key.startsWith(prefix) }
                    .sumOf { (it.value as? Int ?: 0).coerceAtLeast(0) }
                prefs.edit().putInt("unread_$accountId", total).apply()
                roomHasUnreadMessages = total > 0
            }
        }
        roomUnreadPrefs.registerOnSharedPreferenceChangeListener(listener)
        val prefix = "unread_${accountId}_"
        val total = roomUnreadPrefs.all.entries.asSequence()
            .filter { it.key.startsWith(prefix) }
            .sumOf { (it.value as? Int ?: 0).coerceAtLeast(0) }
        roomUnreadPrefs.edit().putInt("unread_$accountId", total).apply()
        roomHasUnreadMessages = total > 0
        onDispose { roomUnreadPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var selectedOfficialChat by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var pendingRoomInvitationJson by remember { mutableStateOf<String?>(null) }
    var showMenu by remember{mutableStateOf(false)}
    var showPkPage by remember { mutableStateOf(false) }
    var pkBattleMinimized by remember { mutableStateOf(false) }
    var showBag by remember { mutableStateOf(false) }
    var showExitMenu by remember{mutableStateOf(false)}
    // The room remains composed while minimized; no socket-only keep/dispose handoff is used.
    var showRoomCup by remember { mutableStateOf(false) }
    var showRoomCupOnline by remember { mutableStateOf(false) }
    var keepRoomCupMounted by remember { mutableStateOf(false) }
    LaunchedEffect(showRoomCup) { if (showRoomCup) keepRoomCupMounted = true }
    var showSettings by remember{mutableStateOf(false)}
    var selectedGiftRecipient by remember { mutableStateOf<GiftPickerRoomUser?>(null) }
    var showEmoji by remember{mutableStateOf(false)}
    var showGames by remember{mutableStateOf(false)}
    var showRoomTask by remember{mutableStateOf(false)}
    var showWildParty by remember{mutableStateOf(false)}
    var wildPartyMinimized by remember { mutableStateOf(false) }
    var showDragonBattle by remember{mutableStateOf(false)}
    var dragonBattleMinimized by remember { mutableStateOf(false) }
    var showLucky777 by remember { mutableStateOf(false) }
    var lucky777Minimized by remember { mutableStateOf(false) }
    var showFruitRottle by remember { mutableStateOf(false) }
    var showSeatSheet by remember{mutableStateOf(false)}
    var selectedChatProfile by remember { mutableStateOf<NativeRoomMessage?>(null) }

    var miniMusicTrack by remember(accountId) { mutableStateOf(savedRoomTrack) }
    // Restore the previous selection into shared controller state without auto-playing it.
    LaunchedEffect(accountId, savedRoomTrack) {
        // Room music selection is account-scoped. Never let a previous room/account's
        // process-global track override this user's saved selection on re-entry.
        MusicPlaybackState.currentTrack = savedRoomTrack
        MusicPlaybackState.currentPlayingUri = null
        MusicPlaybackState.isPlaying = false
    }
    // Controller UI is opt-in for each room visit. Restoring a saved track must not show it.
    var musicControllerVisible by remember { mutableStateOf(false) }
    var musicControllerMinimized by remember { mutableStateOf(false) }
    var musicControllerBounds by remember { mutableStateOf(Rect.Zero) }
    // Collapse the floating controller whenever an app-level screen/tab covers
    // the room. The compact music pill remains available when the room is revisited.
    LaunchedEffect(isCovered) {
        if (isCovered && musicControllerVisible) musicControllerMinimized = true
    }
    // Minimize the floating music controller whenever an in-room secondary
    // screen/sheet is opened; keep the compact pill available to restore it.
    LaunchedEffect(
        showPkPage, showBag, showGames, showLucky777, showWildParty,
        showDragonBattle, showFruitRottle, showInfo, showRoomCup,
        showRoomCupOnline, showSettings, showRoomTask, showGift, showEmoji,
        showSeatSheet, selectedOfficialChat, selectedChatProfile,
        MusicPlaybackState.isMusicPageOpen
    ) {
        val secondaryRoomScreenOpen =
            showPkPage || showBag || showGames || showLucky777 || showWildParty ||
            showDragonBattle || showFruitRottle || showInfo || showRoomCup ||
            showRoomCupOnline || showSettings || showRoomTask || showGift ||
            showEmoji || showSeatSheet || selectedOfficialChat != null ||
            selectedChatProfile != null || MusicPlaybackState.isMusicPageOpen
        if (secondaryRoomScreenOpen && musicControllerVisible) {
            musicControllerMinimized = true
        }
    }
    val musicCardDragOffset = remember { Animatable(0f) }
    val musicDragScope = rememberCoroutineScope()
    // Room UI jobs must be cancelled automatically when this room composition leaves.
    val roomUiScope = rememberCoroutineScope()
    var isMusicPlaying by remember { mutableStateOf(false) }
    var musicVolume by remember { mutableFloatStateOf(1f) }
    var repeatOneEnabled by remember { mutableStateOf(false) }
    var showMusicVolumeView by remember { mutableStateOf(false) }
    var openMusicPageFromController by remember { mutableStateOf(false) }
    var musicPlaylist by remember { mutableStateOf<List<NativeMusicTrack>>(emptyList()) }
    var currentTrackIndex by remember { mutableIntStateOf(0) }
    var musicCurrentTime by remember { mutableFloatStateOf(0f) }
    var musicDuration by remember { mutableFloatStateOf(0f) }

    var inputValue by remember { mutableStateOf(TextFieldValue("")) }
    val input = inputValue.text
    var pendingMentions by remember { mutableStateOf<List<NativeMention>>(emptyList()) }
    val chatFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var keyboardShownForChat by remember { mutableStateOf(false) }

    // Resolve the real duration for tracks whose playlist metadata is missing.
    // Never substitute a hard-coded 3:00 value in the room mini-player.
    LaunchedEffect(miniMusicTrack?.url, miniMusicTrack?.duration) {
        val track = miniMusicTrack ?: return@LaunchedEffect
        if (track.duration > 0L) {
            musicDuration = track.duration / 1000f
        } else {
            musicDuration = 0f
            musicCurrentTime = 0f
            val resolvedDuration = withContext(Dispatchers.IO) {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        val uri = Uri.parse(track.url)
                        if (uri.scheme == "http" || uri.scheme == "https") {
                            retriever.setDataSource(track.url, emptyMap<String, String>())
                        } else {
                            retriever.setDataSource(appContext, uri)
                        }
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                    } finally {
                        runCatching { retriever.release() }
                    }
                }.getOrDefault(0L)
            }
            if (miniMusicTrack?.url == track.url && resolvedDuration > 0L) {
                musicDuration = resolvedDuration / 1000f
            }
        }
    }

    LaunchedEffect(isMusicPlaying, miniMusicTrack) {
        while (isMusicPlaying && miniMusicTrack != null) {
            kotlinx.coroutines.delay(1000)
            if (musicDuration > 0f) {
                if (musicCurrentTime < musicDuration) {
                    musicCurrentTime = (musicCurrentTime + 1f).coerceAtMost(musicDuration)
                } else if (repeatOneEnabled) {
                    // MediaPlayer is already looping the same track; keep the UI timer on that track.
                    musicCurrentTime = 0f
                } else if (musicPlaylist.isNotEmpty()) {
                    currentTrackIndex = (currentTrackIndex + 1) % musicPlaylist.size
                    val nextTrack = musicPlaylist[currentTrackIndex]
                    miniMusicTrack = nextTrack
                    persistLastRoomTrack(nextTrack)
                    musicCurrentTime = 0f
                    MusicPlaybackState.currentPlayingUri = nextTrack.url
                    MusicPlaybackState.currentTrack = nextTrack
                    runCatching {
                        val intent = Intent(appContext, RoomMusicService::class.java)
                            .setAction(RoomMusicService.ACTION_PLAY)
                            .putExtra(RoomMusicService.EXTRA_URI, nextTrack.url)
                            .putExtra(RoomMusicService.EXTRA_TITLE, nextTrack.name)
                        ContextCompat.startForegroundService(appContext, intent)
                    }
                } else {
                    isMusicPlaying = false
                    MusicPlaybackState.isPlaying = false
                }
            }
        }
    }

    fun musicPlayPause() {
        val track = miniMusicTrack ?: return
        runCatching {
            if (isMusicPlaying) {
                appContext.startService(Intent(appContext, RoomMusicService::class.java).setAction(RoomMusicService.ACTION_PAUSE))
                isMusicPlaying = false
                MusicPlaybackState.isPlaying = false
            } else {
                val intent = Intent(appContext, RoomMusicService::class.java)
                    .setAction(RoomMusicService.ACTION_PLAY)
                    .putExtra(RoomMusicService.EXTRA_URI, track.url)
                    .putExtra(RoomMusicService.EXTRA_TITLE, track.name)
                ContextCompat.startForegroundService(appContext, intent)
                isMusicPlaying = true
                MusicPlaybackState.currentPlayingUri = track.url
                MusicPlaybackState.currentTrack = track
                MusicPlaybackState.isPlaying = true
            }
        }
    }

    fun musicNext() {
        val tracks = musicPlaylist.ifEmpty { MusicPlaybackState.playlist }
        if (tracks.isEmpty()) return
        val activeUri = miniMusicTrack?.url ?: MusicPlaybackState.currentPlayingUri
        val activeIndex = tracks.indexOfFirst { it.url == activeUri }.let { if (it >= 0) it else currentTrackIndex }
        currentTrackIndex = (activeIndex + 1).mod(tracks.size)
        val nextTrack = tracks[currentTrackIndex]
        miniMusicTrack = nextTrack
        musicCurrentTime = 0f
        musicDuration = if (nextTrack.duration > 0L) nextTrack.duration / 1000f else 0f
        MusicPlaybackState.currentPlayingUri = nextTrack.url
        MusicPlaybackState.currentTrack = nextTrack
        MusicPlaybackState.isPlaying = true
        runCatching {
            ContextCompat.startForegroundService(appContext, Intent(appContext, RoomMusicService::class.java)
                .setAction(RoomMusicService.ACTION_PLAY)
                .putExtra(RoomMusicService.EXTRA_URI, nextTrack.url)
                .putExtra(RoomMusicService.EXTRA_TITLE, nextTrack.name))
        }
        isMusicPlaying = true
    }

    fun musicPrev() {
        val tracks = musicPlaylist.ifEmpty { MusicPlaybackState.playlist }
        if (tracks.isEmpty()) return
        val activeUri = miniMusicTrack?.url ?: MusicPlaybackState.currentPlayingUri
        val activeIndex = tracks.indexOfFirst { it.url == activeUri }.let { if (it >= 0) it else currentTrackIndex }
        currentTrackIndex = (activeIndex - 1 + tracks.size).mod(tracks.size)
        val prevTrack = tracks[currentTrackIndex]
        miniMusicTrack = prevTrack
        musicCurrentTime = 0f
        musicDuration = if (prevTrack.duration > 0L) prevTrack.duration / 1000f else 180f
        MusicPlaybackState.currentPlayingUri = prevTrack.url
        MusicPlaybackState.currentTrack = prevTrack
        MusicPlaybackState.isPlaying = true
        runCatching {
            ContextCompat.startForegroundService(appContext, Intent(appContext, RoomMusicService::class.java)
                .setAction(RoomMusicService.ACTION_PLAY)
                .putExtra(RoomMusicService.EXTRA_URI, prevTrack.url)
                .putExtra(RoomMusicService.EXTRA_TITLE, prevTrack.name))
        }
        isMusicPlaying = true
    }

    fun musicReplayOne() {
        val track = miniMusicTrack ?: return
        repeatOneEnabled = !repeatOneEnabled
        runCatching {
            // Toggle repeat on the existing player without seeking or restarting
            // the current track. MediaPlayer loops this same URI in place.
            appContext.startService(Intent(appContext, RoomMusicService::class.java)
                .setAction(RoomMusicService.ACTION_REPEAT_ONE)
                .putExtra(RoomMusicService.EXTRA_REPEAT_ONE, repeatOneEnabled))
            if (!isMusicPlaying) {
                ContextCompat.startForegroundService(appContext, Intent(appContext, RoomMusicService::class.java)
                    .setAction(RoomMusicService.ACTION_PLAY)
                    .putExtra(RoomMusicService.EXTRA_URI, track.url)
                    .putExtra(RoomMusicService.EXTRA_TITLE, track.name))
                isMusicPlaying = true
                MusicPlaybackState.currentPlayingUri = track.url
                MusicPlaybackState.currentTrack = track
                MusicPlaybackState.isPlaying = true
            }
        }
    }

    fun musicClose() {
        runCatching {
            appContext.startService(Intent(appContext, RoomMusicService::class.java).setAction(RoomMusicService.ACTION_STOP))
        }
        miniMusicTrack = null
        musicControllerVisible = false
        musicControllerMinimized = false
        persistLastRoomTrack(null)
        isMusicPlaying = false
        MusicPlaybackState.currentPlayingUri = null
        MusicPlaybackState.currentTrack = null
        MusicPlaybackState.isPlaying = false
        musicPlaylist = emptyList()
        musicCurrentTime = 0f
        musicDuration = 0f
    }

    // Leaving a room must stop the audio immediately, but keep the last song
    // selected so the next room can restore its controller without reopening the picker.
    fun stopMusicForRoomExit() {
        runCatching {
            appContext.startService(Intent(appContext, RoomMusicService::class.java).setAction(RoomMusicService.ACTION_STOP))
        }
        isMusicPlaying = false
        musicControllerVisible = false
        musicControllerMinimized = false
        MusicPlaybackState.isPlaying = false
        MusicPlaybackState.currentPlayingUri = null
        miniMusicTrack?.let {
            MusicPlaybackState.currentTrack = it
            persistLastRoomTrack(it)
        }
    }

    BackHandler(enabled = !isCovered) {
        when {
            showLuckyBagClaimedCard -> showLuckyBagClaimedCard = false
            showLuckyBagCenterReveal -> showLuckyBagCenterReveal = false
            showExitMenu -> showExitMenu = false
            showChat -> { showChat = false; keyboardController?.hide() }
            selectedOfficialChat != null -> selectedOfficialChat = null
            showMessageSheet -> showMessageSheet = false
            showMenu -> showMenu = false
            showBag -> showBag = false
            showInfo -> showInfo = false
            showSettings -> showSettings = false
            showGift -> showGift = false
            showEmoji -> showEmoji = false
            showGames -> showGames = false
            showRoomTask -> showRoomTask = false
            showWildParty -> showWildParty = false
            showSeatSheet -> showSeatSheet = false
            else -> showExitMenu = true
        }
    }
    
    var showOfficialAnnouncement by remember { mutableStateOf(true) }
    var clearedBy by remember { mutableStateOf("") }
    // A live kick owns the acknowledgement card; do not replace it with the
    // compact restriction popup if a delayed join-block event arrives.
    val liveKickReceived = remember(roomId, accountId) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val kickNotices = remember { mutableStateListOf<NativeRoomKickNotice>() }
    
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthPx = remember(configuration, density) { with(density) { configuration.screenWidthDp.dp.roundToPx() } }
    
    // Keep room chat open while the keyboard switches between letters and emoji.
    // The IME can briefly report hidden during that transition; only the close
    // button should dismiss the chat composer.
    val roomSocketRef=remember{mutableStateOf<io.socket.client.Socket?>(null)}

    // Once the five-second combo window closes, discard taps that have not
    // reached the server. An already-emitted transfer cannot be recalled.
    LaunchedEffect(roomId, showLuckyComboButton) {
        if (!showLuckyComboButton) {
            luckyComboClicksPending = 0
        }
    }

    LaunchedEffect(showChat, roomSocketRef.value) {
        roomSocketRef.value?.takeIf { it.connected() }?.emit(
            "room_chat_view", JSONObject().put("roomId", roomId).put("userId", accountId).put("active", showChat)
        )
        if (showChat) {
            kotlinx.coroutines.delay(120)
            runCatching { chatFocusRequester.requestFocus() }
            keyboardController?.show()
        } else keyboardController?.hide()
    }
    
    var selectedSeat by remember{mutableIntStateOf(0)}
    var showInviteSheet by remember(roomId) { mutableStateOf(false) }
    var showSeatInviteUsers by remember(roomId) { mutableStateOf(false) }
    var incomingSeatInvite by remember(roomId) { mutableStateOf<JSONObject?>(null) }
     LaunchedEffect(incomingSeatInvite?.optString("inviteId")) {
        val activeInviteId = incomingSeatInvite?.optString("inviteId").orEmpty()
        if (activeInviteId.isNotBlank()) {
            kotlinx.coroutines.delay(60_000)
            if (incomingSeatInvite?.optString("inviteId") == activeInviteId) {
                incomingSeatInvite = null
            }
        }
    }

            val chatListState = androidx.compose.foundation.lazy.rememberLazyListState()
            LaunchedEffect(messages.size, kickNotices.size, imeVisible) { kotlinx.coroutines.delay(50); val lastVisibleIndex = chatListState.layoutInfo.totalItemsCount - 1; if (lastVisibleIndex >= 0) chatListState.animateScrollToItem(lastVisibleIndex, scrollOffset = 0) }
    val backendRoomUsers=remember{mutableStateListOf<ActiveUserNative>()}
    // Seed this device's own room presence as soon as RoomPage composes, not
    // after the WebSocket handshake. The server's room_presence snapshot remains
    // authoritative and replaces/reconciles this optimistic local row.
    LaunchedEffect(roomId, accountId) {
        if (accountId.isNotBlank() && accountId != "guest" &&
            backendRoomUsers.none { it.accountId == accountId }) {
            backendRoomUsers.add(
                ActiveUserNative(
                    accountId = accountId,
                    name = roomDisplayName.ifBlank { "User" },
                    image = roomDisplayImage,
                    country = "",
                    level = appContext.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE)
                        .getInt("level", 0).coerceIn(0, 100),
                    gender = ""
                )
            )
        }
    }
    val roomImagePickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val messageId = accountId + "-" + System.currentTimeMillis()
            roomUiScope.launch {
                val imageUrl = runCatching { uploadChatImage(appContext, uri, accountId, messageId, "room-chat-image") }.getOrNull()
                val activeRoomSocket = roomSocketRef.value
                if (!imageUrl.isNullOrBlank() && activeRoomSocket?.connected() == true) {
                    val createdAt = System.currentTimeMillis()
                    val imageLevel = maxOf(
                        backendRoomUsers.firstOrNull { it.accountId == accountId }?.level ?: 0,
                        appContext.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE).getInt("level", 0)
                    ).coerceIn(0, 100)
                    val imageMessage = NativeRoomMessage(
                        id = messageId, text = "📷 Image", sender = roomDisplayName,
                        senderImage = roomDisplayImage, senderAccountId = accountId,
                        timestamp = createdAt, type = "image", imageUrl = imageUrl,
                        senderLevel = imageLevel
                    )
                    activeRoomSocket.emit(
                        "room_message",
                        JSONObject().put("id", messageId).put("roomId", roomId)
                            .put("senderId", accountId).put("senderAccountId", accountId)
                            .put("senderName", roomDisplayName).put("senderAvatar", roomDisplayImage)
                            .put("senderImage", roomDisplayImage).put("text", "📷 Image")
                            .put("senderLevel", imageLevel)
                            .put("type", "image").put("imageUrl", imageUrl).put("createdAt", createdAt)
                    )
                    messages.add(imageMessage)
                } else {
                    android.widget.Toast.makeText(appContext, "Image upload failed. Try an image under 5 MB.", android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    val entryToasts=remember{mutableStateListOf<NativeEntryToast>()}
    // Keep the vehicle video as an independent room-screen preview, not inside the entry banner.
    var roomVehiclePreview by remember(roomId) { mutableStateOf("") }
    var roomVehiclePreviewItemId by remember(roomId) { mutableStateOf("") }
    // Deduplicate by the server's entry ID, not by room: every member entry
    // must play on every viewer's device.
    val seenRoomVehicleEntryIds = remember(roomId) { mutableStateListOf<String>() }
    val pendingRoomVehicleEntries = remember(roomId) { mutableStateListOf<Pair<String, String>>() }
    var roomGiftVideoPreview by remember(roomId) { mutableStateOf("") }
    var roomGiftVideoStyle by remember(roomId) { mutableStateOf("fade") }
    var roomGiftVideoGreenRemove by remember(roomId) { mutableStateOf(false) }
    // Turning an effect OFF also dismisses an already-running local preview.
    // This is local-only and does not broadcast a setting to other room members.
    LaunchedEffect(entryEffectEnabled) {
        if (!entryEffectEnabled) {
            roomVehiclePreview = ""
            roomVehiclePreviewItemId = ""
            pendingRoomVehicleEntries.clear()
        }
    }
    LaunchedEffect(giftEffectEnabled) {
        if (!giftEffectEnabled) { roomGiftVideoPreview = ""; roomGiftVideoStyle = "fade"; roomGiftVideoGreenRemove = false }
    }
    val seats=remember(roomId, accountId) {
        mutableStateListOf<NativeRoomSeat>().apply {
            for (i in 1..15) add(NativeRoomSeat(i))
            // Restore only this account's last locally cached seat as a short-lived
            // visual hint. The next authoritative room_seats universal event replaces it.
            val cached = runCatching { JSONObject(roomSeatCachePrefs.getString(roomSeatCacheKey, null) ?: "") }.getOrNull()
            val number = cached?.optInt("number", 0) ?: 0
            if (number in 1..15 && cached?.optString("accountId") == accountId) {
                this[number - 1] = NativeRoomSeat(
                    number = number, occupied = true, userName = cached.optString("name", "User"),
                    userImage = cached.optString("image", ""), accountId = accountId
                )
            }
        }
    }
    // Preserve live speaker state across room_seats snapshots.
    val activeVoiceSpeakerIds=remember(roomId){mutableStateSetOf<String>()}
    val activeMusicSpeakerIds=remember(roomId){mutableStateSetOf<String>()}
    val activeRoomUsers = backendRoomUsers.toList()
    // Keep the room socket stable while asynchronously loaded profile/settings state updates.
    // Reading a cached profile must not tear down and reconnect the live room connection.
    val latestRoomDisplayName by rememberUpdatedState(roomDisplayName)
    val latestRoomDisplayImage by rememberUpdatedState(roomDisplayImage)
    val latestRoomName by rememberUpdatedState(roomName)
    val latestRoomImage by rememberUpdatedState(roomImage)
    val latestEntryEffectEnabled by rememberUpdatedState(entryEffectEnabled)
    val latestGiftEffectEnabled by rememberUpdatedState(giftEffectEnabled)

    DisposableEffect(roomId,accountId,roomOwner.id,roomOwner.accountId) {
        // Reuse the exact Home transport. Room entry/exit changes room membership,
        // not the application's underlying Socket.IO connection.
        val roomSocket = ZyoraSharedSocket.get()
        roomSocketRef.value=roomSocket
        val mainHandler = Handler(Looper.getMainLooper())
        // Keep one monotonic level snapshot for this room session. Room presence can
        // arrive before the MongoDB profile request and may contain a default Lv.1.
        // Own room-scoped background work so requests cannot outlive this room instance.
        val roomIoScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)
        fun subscribeRoomWallet() {
            if (canonicalWalletUserId.isBlank() || canonicalWalletUserId == "guest") return
            roomIoScope.launch {
                val idToken = SocketIOConfig.getFirebaseIdToken() ?: return@launch
                if (roomSocket.connected()) {
                    roomSocket.emit("wallet_subscribe", JSONObject().put("token", idToken))
                }
            }
        }
        // Room profile/level is hydrated by the combined login snapshot and kept in
        // local preferences. Do not issue a second profile HTTP read or replay room_join
        // after entering: the initial room_join snapshot plus change-only Socket.IO
        // events are the live room source of truth.
        val presenceListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload != null && payload.optString("roomId") == roomId) {
                val usersJson = payload.optJSONArray("users") ?: JSONArray()
                val parsed = ArrayList<ActiveUserNative>()
                for (index in 0 until usersJson.length()) {
                    val user = usersJson.optJSONObject(index) ?: continue
                    val userId = user.optString("accountId", user.optString("userId"))
                    if (userId.isNotBlank()) {
                        val incomingLevel = user.optInt("level", 0).coerceIn(0, 100)
                        val liveLevel = if (userId == accountId) {
                            val preserved = maxOf(incomingLevel, canonicalOwnLevel.get(), roomAuthPrefs.getInt("level", 0))
                                .coerceIn(0, 100)
                            canonicalOwnLevel.set(preserved)
                            roomAuthPrefs.edit().putInt("level", preserved).apply()
                            preserved
                        } else incomingLevel
                        val roomCountry = if (userId.trim() == "1001") "Singapore" else sequenceOf("flag", "countryName", "country", "countryCode", "country_code")
                            .map { user.optString(it, "").trim() }
                            .firstOrNull { it.isNotBlank() && it != "null" }.orEmpty()
                        parsed.add(ActiveUserNative(
                            accountId=userId,
                            name=user.optString("name","User").ifBlank{"User"},
                            image=sequenceOf("image", "dp", "photo", "photoURL", "photoUrl", "avatar", "avatarUrl", "profileImage", "profileImageUrl", "profile_image", "imageUrl", "picture").map { user.optString(it, "").trim() }.firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }.orEmpty(),
                            country=roomCountry,
                            level=liveLevel,
                            gender=sequenceOf("gender", "sex").map { user.optString(it, "").trim() }
                                .firstOrNull { it.isNotBlank() && it != "null" && !it.equals("undefined", true) }.orEmpty()
                        ))
                    }
                }
                ZyoraStartupWarm.prefetchRoomImages(appContext, parsed.map { it.image }, limit = 12)
                mainHandler.post { backendRoomUsers.clear(); backendRoomUsers.addAll(parsed) }
            }
        }
        // Room roster snapshots are consumed from the single versioned
        // universal transport. Keep the same parser as the legacy room_presence
        // listener during the server/client rollout.
        val universalRoomPresenceListener = Emitter.Listener { args ->
            val envelope = args.firstOrNull() as? JSONObject ?: return@Listener
            if (envelope.optInt("schemaVersion", 0) != 1 ||
                envelope.optString("action") != "room_presence") return@Listener
            val payload = envelope.optJSONObject("payload") ?: return@Listener
            presenceListener.call(payload)
        }
        val messageListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload != null && payload.optString("roomId") == roomId) {
                val id=payload.optString("id", "${payload.optString("senderId","user")}-${payload.optLong("createdAt",System.currentTimeMillis())}")
                val type=payload.optString("type","message")
                val senderUid = payload.optString("senderId", "").trim()
                val senderId = payload.optString("senderAccountId", senderUid).trim().ifBlank { senderUid }
                // Never perform synchronous IndexDB/profile disk I/O on the Socket.IO
                // callback thread. Parse and publish the message immediately; persist
                // profile metadata in the room's owned IO scope in the background.
                val remoteSender = payload.optString("senderName","").takeUnless { it == "null" }.orEmpty()
                val remoteImage = payload.optString("senderAvatar",payload.optString("senderImage","")).takeUnless { it == "null" }.orEmpty()
                val sender = remoteSender.ifBlank { senderId.ifBlank { "Unknown" } }
                val image = remoteImage
                if (senderId.isNotBlank() && (remoteSender.isNotBlank() || remoteImage.isNotBlank())) {
                    roomIoScope.launch {
                        runCatching {
                            val profileDb = NativeIndexDatabase(appContext)
                            val updatedProfile = profileDb.loadProfile(senderId) ?: JSONObject()
                            if (remoteSender.isNotBlank()) updatedProfile.put("name", remoteSender)
                            if (remoteImage.isNotBlank()) updatedProfile.put("image", remoteImage)
                            profileDb.saveProfile(senderId, updatedProfile)
                        }
                    }
                }
                val mentionJson = payload.optJSONArray("mentions") ?: JSONArray()
                val parsedMentions = (0 until mentionJson.length()).mapNotNull { index -> mentionJson.optJSONObject(index)?.let { mention -> val targetId = mention.optString("accountId").trim(); val targetName = mention.optString("name").trim(); if (targetId.isNotBlank() && targetName.isNotBlank()) NativeMention(targetId, targetName) else null } }
                val rosterSenderLevel = backendRoomUsers.firstOrNull { it.accountId == senderId }?.level ?: 0
                val selfKnownLevel = if (senderId == accountId) canonicalOwnLevel.get() else 0
                val payloadSenderLevel = payload.optInt("senderLevel", 0).coerceIn(0, 100)
                // A stale senderLevel=1 in a chat event must not hide a newer
                // canonical room-roster level already loaded for this member.
                val message=NativeRoomMessage(id,payload.optString("text",""),sender,image,senderId,payload.optLong("createdAt",System.currentTimeMillis()),type,parsedMentions,payload.optString("imageUrl"), senderLevel = maxOf(payloadSenderLevel, rosterSenderLevel, selfKnownLevel).coerceIn(0, 100))
                mainHandler.post {
                    // The sender's optimistic local row may already exist with
                    // cached Lv.1. Replace it with the authoritative server echo;
                    // a simple "add if absent" leaves that stale level forever.
                    val existingMessageIndex = messages.indexOfFirst { it.id == message.id }
                    if (existingMessageIndex >= 0) {
                        val existingMessage = messages[existingMessageIndex]
                        messages[existingMessageIndex] = existingMessage.copy(
                            senderLevel = maxOf(existingMessage.senderLevel, message.senderLevel).coerceIn(1, 100)
                        )
                    } else {
                        messages.add(message)
                    }
                    // Resolve Lv.1 only AFTER the row is present in the list.
                    // Previously the background request could finish before this
                    // main-thread insertion, find no row, and silently discard Lv.16.
                    if (message.senderLevel <= 1 && senderId.isNotBlank()) {
                        roomIoScope.launch {
                            val levelProfile = ProfilePersistence.loadLevelProfile(
                                TargetUser(
                                    id = senderUid.ifBlank { senderId },
                                    uid = senderUid,
                                    accountId = senderId
                                )
                            )
                            val resolvedLevel = levelProfile?.let { zyoraPublicLevel(it) } ?: 0
                            if (resolvedLevel > 0) mainHandler.post {
                                val rowIndex = messages.indexOfFirst { it.id == id }
                                if (rowIndex >= 0) messages[rowIndex] = messages[rowIndex].copy(
                                    senderLevel = maxOf(messages[rowIndex].senderLevel, resolvedLevel).coerceIn(0, 100)
                                )
                            }
                        }
                    }
                    if(type=="join" && entryToasts.none{it.id==id}) {
                        entryToasts.add(NativeEntryToast(id,sender,image,accountId=senderId))
                        mainHandler.postDelayed({entryToasts.removeAll{it.id==id}},4000)
                    }
                }
            }
        }
        // Gift video effects arrive through the same universal room event stream.
        val giftVideoListener = Emitter.Listener { args ->
            val envelope = args.firstOrNull() as? JSONObject ?: return@Listener
            if (envelope.optInt("schemaVersion", 0) != 1) return@Listener
            if (envelope.optString("category") != "gifts" || envelope.optString("action") != "gift_video_play") return@Listener
            val payload = envelope.optJSONObject("payload") ?: return@Listener
            if (payload.optString("roomId") != roomId || !latestGiftEffectEnabled) return@Listener
            val video = payload.optString("video").trim()
            if (video.isBlank()) return@Listener
            val videoUrl = if (video.startsWith("http://", true) || video.startsWith("https://", true)) video
                else "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/" + video.trimStart('/')
            mainHandler.post {
                // Keep the sender-selected effect metadata with the remote video.
                roomGiftVideoPreview = videoUrl
                roomGiftVideoStyle = payload.optString("videoStyle", "fade").lowercase().takeIf { it in setOf("fade", "pure", "plain") } ?: "fade"
                roomGiftVideoGreenRemove = payload.optBoolean("greenRemove", false)
            }
        }
        val vehicleEntryListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") != roomId || !latestEntryEffectEnabled) return@Listener
            val user = payload.optString("userId").trim()
            val vehicle = payload.optJSONObject("vehicle") ?: return@Listener
            val video = vehicle.optString("video").trim()
            if (user.isBlank() || video.isBlank() || vehicle.optLong("expiresAt") <= System.currentTimeMillis()) return@Listener
            val entryId = payload.optString("entryId").trim()
            if (entryId.isBlank()) return@Listener
            val videoUrl = if (video.startsWith("http", true)) video else "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/" + video
            val itemId = vehicle.optString("itemId").trim()
            mainHandler.post {
                if (!seenRoomVehicleEntryIds.contains(entryId)) {
                    seenRoomVehicleEntryIds.add(entryId)
                    if (seenRoomVehicleEntryIds.size > 100) seenRoomVehicleEntryIds.removeAt(0)
                    if (roomVehiclePreview.isBlank()) {
                        roomVehiclePreview = videoUrl
                        roomVehiclePreviewItemId = itemId
                    } else if (pendingRoomVehicleEntries.size < 20) {
                        pendingRoomVehicleEntries.add(videoUrl to itemId)
                    }
                }
            }
        }
        val avatarFrameUpdatedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val updatedUserId = payload.optString("userId").trim()
            if (updatedUserId.isNotBlank()) mainHandler.post {
                nativeAvatarFrameRefreshVersions[updatedUserId] = (nativeAvatarFrameRefreshVersions[updatedUserId] ?: 0L) + 1L
            }
        }
        val clearedListener = Emitter.Listener { args ->
            val payload=args.firstOrNull() as? JSONObject
            if(payload!=null && payload.optString("roomId")==roomId) {
                mainHandler.post {
                    messages.clear()
                    kickNotices.clear()
                    showRoomSettingsAnnouncementInChat = false
                    appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).edit().putBoolean("announcement_chat_visible_$roomId", false).apply()
                    showOfficialAnnouncement = false
                    // Clearing public chat must never clear the persistent Room Settings announcement.
                    clearedBy = payload.optString("userName").ifBlank { backendRoomUsers.firstOrNull { it.accountId == payload.optString("userId") }?.name ?: "Admin" }
                }
            }
        }
        val pkStartedRoomListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") == roomId) {
                mainHandler.post { showPkPage = true }
            }
        }
        val pkSystemMessageListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") != roomId) return@Listener
            val messageId = payload.optString("id").ifBlank { "pk-system-" + payload.optLong("timestamp", System.currentTimeMillis()) }
            mainHandler.post {
                if (messages.none { it.id == messageId }) {
                    messages.add(NativeRoomMessage(
                        id = messageId,
                        text = payload.optString("text"),
                        sender = payload.optString("actorName").ifBlank { "System" },
                        senderImage = payload.optString("actorImage"),
                        senderAccountId = payload.optString("actorId"),
                        timestamp = payload.optLong("timestamp", System.currentTimeMillis()),
                        type = "pk_system"
                    ))
                }
            }
        }
        val kickAnnouncementListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") != roomId) return@Listener
            val targetId = payload.optString("targetId")
            val notice = NativeRoomKickNotice(
                id = "kick-$targetId-${payload.optLong("timestamp", System.currentTimeMillis())}",
                targetName = payload.optString("targetName").ifBlank { "User" },
                targetImage = payload.optString("targetImage"),
                actorName = payload.optString("actorName").ifBlank { "Admin" },
                actorImage = payload.optString("actorImage"),
                actorRole = if (payload.optString("actorRole") == "admin") "Room Admin" else "Room Owner",
                timestamp = payload.optLong("timestamp", System.currentTimeMillis())
            )
            // Add the system notice to the same visible chat timeline.
            mainHandler.post {
                if (kickNotices.none { it.id == notice.id }) kickNotices.add(notice)
            }
        }
        val seatInviteResultListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") == roomId &&
                payload.optString("inviterId") == accountId &&
                payload.optString("status") == "accepted") {
                roomSocket.emitRoomAction("room_seat_invite_apply", JSONObject()
                    .put("roomId", roomId).put("inviterId", accountId)
                    .put("targetId", payload.optString("targetId"))
                    .put("inviteId", payload.optString("inviteId"))
                    .put("seatNumber", payload.optInt("seatNumber"))
                    .put("userName", payload.optString("userName", "User"))
                    .put("userImage", payload.optString("userImage", "")))
            }
        }
        val seatInviteListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") == roomId && payload.optString("targetId") == accountId) {
                mainHandler.post { incomingSeatInvite = payload }
            }
        }
        val roomKickedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") == roomId && payload.optString("targetId") == accountId) {
                // Set before posting to main: a subsequent blocked event must not win this race.
                liveKickReceived.set(true)
                mainHandler.post {
                    incomingSeatInvite = null
                    onKickNotice(payload)
                    onClose()
                }
            }
        }
        val roomKickBlockedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") == roomId &&
                payload.optString("userId") == accountId && liveKickReceived.compareAndSet(false, true)) {
                // This event is sent to the user being removed from the live room.
                // Show the same acknowledgement card as room_kicked; only later
                // re-entry checks use the compact "can't join until" popup.
                mainHandler.post {
                    incomingSeatInvite = null
                    onKickNotice(JSONObject()
                        .put("roomId", roomId)
                        .put("targetId", accountId)
                        .put("expiresAt", payload.optLong("expiresAt", 0L))
                        .put("ownerId", payload.optString("ownerId", roomId))
                        .put("ownerName", payload.optString("ownerName", "Room Owner"))
                        .put("ownerImage", payload.optString("ownerImage", ""))
                        .put("blocked", false))
                    onClose()
                }
            }
        }
        val walletBalanceListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val ownAliases = setOf(canonicalWalletUserId, accountId, currentUser.uid, currentUser.id)
                .map { it.trim() }.filter { it.isNotBlank() }.toSet()
            val eventAliases = listOf(
                payload.optString("userId"), payload.optString("uid"), payload.optString("accountId")
            ).map { it.trim() }.filter { it.isNotBlank() }
            if (eventAliases.none { it in ownAliases }) return@Listener
            val balance = payload.optLong("balance", -1L)
            if (balance < 0L) return@Listener
            val updatedAt = payload.optLong("updatedAt", 0L)
            mainHandler.post {
                if (updatedAt > 0L && updatedAt < roomWalletEventAt) return@post
                if (updatedAt > 0L) roomWalletEventAt = updatedAt
                roomWalletEventGeneration.incrementAndGet()
                val visibleBalance = (balance + NativeWalletPending.delta(appContext, canonicalWalletUserId)).coerceAtLeast(0L)
                roomWalletBalance = visibleBalance
                appContext.getSharedPreferences("zyora_wallet_cache", android.content.Context.MODE_PRIVATE).edit()
                    .putLong("balance_$canonicalWalletUserId", visibleBalance)
                    .putLong("balance_$accountId", visibleBalance)
                    .apply()
            }
        }
        // Wallet balance snapshots are consumed only from the versioned universal stream.
        val universalWalletBalanceListener = Emitter.Listener { args ->
            val envelope = args.firstOrNull() as? JSONObject ?: return@Listener
            if (envelope.optInt("schemaVersion", 0) != 1 ||
                envelope.optString("category") != "wallet" ||
                envelope.optString("action") != "wallet_balance_updated") return@Listener
            val payload = envelope.optJSONObject("payload") ?: return@Listener
            walletBalanceListener.call(payload)
        }
        val luckyBagBannerListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            // Sender must receive the same room banner as every other member.
            // Excluding senderId here hid the Lucky Bag from the person who sent it.
            if (payload.optString("roomId") == roomId) {
                mainHandler.post {
                    luckyBagId = payload.optString("bagId")
                    luckyBagSenderName = payload.optString("senderName", "User")
                    luckyBagSenderImage = payload.optString("senderImage", "")
                    luckyBagClaimError = null
                    showFloatingLuckyBag = true
                }
            }
        }
        val luckyBagSnapshotListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") != roomId) return@Listener
            mainHandler.post {
                luckyBagId = payload.optString("bagId")
                luckyBagExpiresAt = payload.optLong("expiresAt", 0L)
                luckyBagSenderName = payload.optString("senderName", "User")
                luckyBagSenderImage = payload.optString("senderImage", "")
                showFloatingLuckyBag = luckyBagId.isNotBlank() && luckyBagExpiresAt > System.currentTimeMillis()
            }
        }
        val coinTransferFailedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            if (payload.optString("roomId") != roomId) return@Listener
            val reason = payload.optString("reason")
            val balance = payload.optLong("balance", -1L)
            if (balance >= 0L) roomWalletEventGeneration.incrementAndGet()
            // Restore any optimistic debit from the authenticated canonical snapshot.
            subscribeRoomWallet()
            mainHandler.post {
                val failedTransferId = payload.optString("transferId").ifBlank { payload.optString("eventId") }
                val isPendingLuckyFailure = when {
                    failedTransferId.isBlank() -> false
                    pendingLuckyComboTransferIds.remove(failedTransferId) -> {
                        luckyComboClicksPending = (luckyComboClicksPending - 1).coerceAtLeast(0)
                        true
                    }
                    pendingLuckyInitialTransferIds.remove(failedTransferId) -> {
                        luckyComboPending = pendingLuckyInitialTransferIds.isNotEmpty()
                        // One failed send must not cancel another Lucky send already in flight.
                        if (!luckyComboPending) {
                            showLuckyComboButton = false
                            lastLuckyComboPayload = null
                            luckyComboTimeLeft = 0
                            luckyAnimation.clearNotice()
                            pendingLuckyChatMessages = emptyList()
                        }
                        true
                    }
                    else -> false
                }
                // Ignore failures for other users' gifts, normal gifts, and stale
                // transfer IDs. Only the exact Lucky send that is pending may show
                // this error card; this prevents unrelated socket failures popping
                // a black "Gift failed" card over an otherwise successful send.
                if (!isPendingLuckyFailure) return@post
                if (balance >= 0L) roomWalletBalance = balance
                roomToastText = when (reason) {
                    "insufficient_coins" -> "Insufficient coins"
                    else -> "Lucky Gift failed. Please try again."
                }
            }
        }
        val luckyGiftReceivedListener = Emitter.Listener { args ->
            val incoming = args.firstOrNull() as? JSONObject ?: return@Listener
            val payload = if (incoming.optInt("schemaVersion", 0) == 1) {
                if (incoming.optString("action") != "zyora_room_live_update") return@Listener
                incoming.optJSONObject("payload") ?: return@Listener
            } else incoming
            if (payload.optString("roomId") != roomId) return@Listener
            val senderId = payload.optString("senderId").trim()
            val transferId = payload.optString("transferId").trim()
            val eventTimestamp = payload.optLong("timestamp", 0L)
            val giftImageRaw = payload.optString("giftImage").ifBlank { payload.optString("luckyImage") }.trim()
            val isLuckyEvent = payload.optBoolean("luckyGift", false)
            if (isLuckyEvent) {
                val recipientCheck = payload.optJSONArray("recipientIds") ?: JSONArray()
                val eventAge = System.currentTimeMillis() - eventTimestamp
                if (senderId.isBlank() || transferId.isBlank() || giftImageRaw.isBlank() ||
                    recipientCheck.length() == 0 || eventTimestamp <= 0L ||
                    eventAge !in -10_000L..30_000L) return@Listener
                // A sender-side combo response must match the exact in-flight tap.
                // This blocks late/duplicate success events from reopening a stale combo banner.
                if (payload.optBoolean("comboReplay", false) && senderId == accountId &&
                    !pendingLuckyComboTransferIds.contains(transferId)) return@Listener
            }
            // Gift transfer payloads can contain an empty/stale sender snapshot when
            // GiftPicker opens before the room profile finishes loading. Resolve the
            // missing fields from the live room roster (and the signed-in profile for
            // our own gifts) so the chat row keeps the real sender name and DP.
            val rosterSender = backendRoomUsers.firstOrNull { it.accountId == senderId }
            val payloadSenderName = sequenceOf("senderName", "name", "displayName")
                .map { payload.optString(it, "").trim() }
                .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }.orEmpty()
            val payloadSenderImage = sequenceOf("senderImage", "senderAvatar", "image", "avatar", "dp")
                .map { payload.optString(it, "").trim() }
                .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }.orEmpty()
            val senderName = payloadSenderName
                .ifBlank { rosterSender?.name.orEmpty() }
                .ifBlank { if (senderId == accountId) roomDisplayName else "User" }
            val senderImageRaw = payloadSenderImage
                .ifBlank { rosterSender?.image.orEmpty() }
                .ifBlank { if (senderId == accountId) roomDisplayImage else "" }
            val giftImage = when {
                giftImageRaw.isBlank() -> ""
                giftImageRaw.startsWith("http", true) -> giftImageRaw
                else -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/" + giftImageRaw.trimStart('/')
            }
            val chatTransferId = transferId.ifBlank { "gift-" + (eventTimestamp.takeIf { it > 0L } ?: System.currentTimeMillis()) }
            if (seenRoomGiftTransferIds.add(chatTransferId)) {
                if (seenRoomGiftTransferIds.size > 250) {
                    synchronized(seenRoomGiftTransferIds) {
                        while (seenRoomGiftTransferIds.size > 200) seenRoomGiftTransferIds.remove(seenRoomGiftTransferIds.first())
                    }
                }
                val chatRecipientMode = payload.optString("recipientMode").lowercase()
                val chatRecipientName = payload.optString("recipientName", "User").ifBlank { "User" }
                val chatLabel = when (chatRecipientMode) {
                    "mic" -> "Sent All mic"
                    "room" -> "Sent All in Room"
                    else -> "Sent to " + chatRecipientName
                }
                val chatGiftName = payload.optString("giftName", "Gift").ifBlank { "Gift" }
                val chatTimestamp = payload.optLong("timestamp", System.currentTimeMillis())
                val chatMultiplier = payload.optInt("multiplier", 1).coerceAtLeast(1)
                val isLuckyGiftChat = payload.optBoolean("luckyGift", false)
                val isLuckyComboChat = isLuckyGiftChat && payload.optBoolean("comboReplay", false)
                mainHandler.post {
                    if (isLuckyGiftChat) {
                        if (isLuckyComboChat) {
                            // Combo belongs to the newest visible Lucky Gift from this sender.
                            // Update the room chat row immediately; do not hold it behind the
                            // combo timer, which left the previous gift image visible.
                            val messageIndex = messages.indexOfLast {
                                it.type == "gift" &&
                                    it.senderAccountId == senderId &&
                                    it.imageUrl == giftImage
                            }
                            if (messageIndex >= 0) {
                                val previous = messages[messageIndex]
                                messages[messageIndex] = previous.copy(
                                    giftMultiplier = maxOf(previous.giftMultiplier + 1, chatMultiplier),
                                    giftWinAmount = payload.optLong("luckyReturnAmount", 0L).coerceAtLeast(0L),
                                    timestamp = chatTimestamp
                                )
                            }
                        } else {
                            // A newly selected Lucky Gift gets its own chat row immediately.
                            // Never leave the previous gift on screen while the combo window runs.
                            messages.add(
                                NativeRoomMessage(
                                    id = "gift-" + chatTransferId,
                                    text = chatLabel,
                                    sender = senderName,
                                    senderImage = senderImageRaw.ifBlank { ZYORA_DEFAULT_AVATAR_URL },
                                    senderAccountId = senderId,
                                    timestamp = chatTimestamp,
                                    type = "gift",
                                    imageUrl = giftImage,
                                    giftName = chatGiftName,
                                    giftMultiplier = chatMultiplier,
                                    giftWinAmount = payload.optLong("luckyReturnAmount", 0L).coerceAtLeast(0L)
                                )
                            )
                        }
                    } else if (messages.none { it.id == "gift-" + chatTransferId }) {
                        messages.add(
                            NativeRoomMessage(
                                id = "gift-" + chatTransferId,
                                text = chatLabel,
                                sender = senderName,
                                senderImage = senderImageRaw.ifBlank { ZYORA_DEFAULT_AVATAR_URL },
                                senderAccountId = senderId,
                                timestamp = chatTimestamp,
                                type = "gift",
                                imageUrl = giftImage,
                                giftName = chatGiftName,
                                giftMultiplier = chatMultiplier
                            )
                        )
                    }
                }
            }
            if (payload.optBoolean("avatarAnimation", false) && giftImage.isNotBlank()) {
                val avatarRecipientsJson = payload.optJSONArray("recipientIds") ?: JSONArray()
                val avatarRecipients = (0 until avatarRecipientsJson.length())
                    .map { avatarRecipientsJson.optString(it) }
                    .filter { it.isNotBlank() }
                    .toSet()
                if (avatarRecipients.isNotEmpty()) {
                    // Reuse the Lucky seat-flight animation without enabling Lucky returns or combo UI.
                    luckyAnimation.launchToRecipients(chatTransferId, giftImage, avatarRecipients)
                }
            }
            if (!payload.optBoolean("luckyGift", false)) return@Listener
            val recipientIdsJson = payload.optJSONArray("recipientIds") ?: JSONArray()
            val recipientIds = (0 until recipientIdsJson.length()).map { recipientIdsJson.optString(it) }.toSet()
            val multiplier = payload.optInt("multiplier", 1).coerceAtLeast(1)
            val isComboReplay = payload.optBoolean("comboReplay", false)
            val recipientName = payload.optString("recipientName", "User")
            val recipientMode = when (payload.optString("recipientMode").lowercase()) {
                "mic" -> RecipientMode.MIC
                "room" -> RecipientMode.ROOM
                else -> RecipientMode.SINGLE
            }
            val timestamp = payload.optLong("timestamp", System.currentTimeMillis())
            val noticeId = payload.optString("transferId").ifBlank { "lucky-$timestamp" }
            if (!seenLuckyGiftTransferIds.add(noticeId)) return@Listener
            if (seenLuckyGiftTransferIds.size > 200) {
                synchronized(seenLuckyGiftTransferIds) {
                    while (seenLuckyGiftTransferIds.size > 150) seenLuckyGiftTransferIds.remove(seenLuckyGiftTransferIds.first())
                }
            }
            mainHandler.post {
                val confirmedLuckyWin = payload.optLong("luckyReturnAmount", 0L)
                if (confirmedLuckyWin > 0L) {
                    val existingWinIndex = luckyFloatingWins.indexOfFirst { it.first == transferId }
                    if (existingWinIndex >= 0) {
                        // Update only this still-visible prediction; a late older ack
                        // must never replace a newer tap's WIN.
                        luckyFloatingWins[existingWinIndex] = transferId to confirmedLuckyWin
                    } else if (senderId != accountId) {
                        // Other room members have no local prediction: show their latest WIN.
                        luckyFloatingWins.clear()
                        luckyFloatingWins.add(transferId to confirmedLuckyWin)
                    }
                    mainHandler.postDelayed({
                        luckyFloatingWins.removeAll { it.first == transferId }
                    }, 3500L)
                }
                // Settle transfer IDs before the Stop/expiry guard. Otherwise a late
                // acknowledgement leaves a permanent pending ID after the banner closes.
                if (senderId == accountId) {
                    if (isComboReplay) {
                        pendingLuckyComboTransferIds.remove(transferId)
                        luckyComboClicksPending = (luckyComboClicksPending - 1).coerceAtLeast(0)
                    } else if (pendingLuckyInitialTransferIds.remove(transferId)) {
                        luckyComboPending = pendingLuckyInitialTransferIds.isNotEmpty()
                    }
                }

                // Ignore delayed Socket.IO echoes after Stop/expiry so they cannot
                // resurrect the banner or launch gift images automatically.
                if (senderId == accountId && !showLuckyComboButton) return@post

                // An acknowledgement for an older initial send must not replace a
                // newer gift notice when MongoDB transactions finish out of order.
                val isInitialOwnTransferAck = senderId == accountId &&
                        luckyGiftNotice?.id == transferId
                val isSameSenderCombo = (isComboReplay || isInitialOwnTransferAck) &&
                        luckyGiftNotice?.senderId == senderId &&
                        luckyGiftNotice?.giftImage == giftImage &&
                        luckyGiftNotice?.recipientMode == recipientMode
                val isStaleInitialOwnAck = senderId == accountId &&
                        !isComboReplay && pendingLuckyInitialTransferIds.none { it == transferId } &&
                        luckyGiftNotice?.id != transferId && noticeId != luckyGiftNotice?.id
                val activeNoticeId = if (isSameSenderCombo) luckyGiftNotice?.id ?: noticeId else noticeId
                if (isStaleInitialOwnAck) {
                    // Keep the newest optimistic notice; the old send still gets its
                    // own confirmed reward badge and seat-flight animation below.
                } else if (isSameSenderCombo) {
                    // A combo changes only the multiplier text; keep the same banner,
                    // sender, recipient, image, and position without replaying its entrance.
                    luckyGiftNotice = luckyGiftNotice?.copy(
                        multiplier = if (isComboReplay) {
                            maxOf(luckyGiftNotice?.multiplier ?: multiplier, multiplier)
                        } else if (isInitialOwnTransferAck) {
                            (luckyGiftNotice?.multiplier ?: multiplier)
                        } else {
                            (luckyGiftNotice?.multiplier ?: multiplier) + 1
                        },
                        // Every server-confirmed combo result must refresh win data;
                        // otherwise a genuine win during combo is silently missed.
                        totalWinAmount = payload.optLong("luckyReturnAmount", 0L),
                        maxWinTimes = payload.optInt("luckyReturnPercent", 0),
                        winEventId = transferId,
                        isExiting = false
                    )
                } else {
                    luckyGiftNotice = LuckyNotice(
                        id = activeNoticeId,
                        senderId = senderId,
                        senderName = senderName,
                        recipientName = recipientName,
                        senderImage = senderImageRaw.ifBlank { ZYORA_DEFAULT_AVATAR_URL },
                        giftImage = giftImage,
                        multiplier = multiplier,
                        totalWinAmount = payload.optLong("luckyReturnAmount", 0L),
                        maxWinTimes = payload.optInt("luckyReturnPercent", 0),
                        recipientMode = recipientMode,
                        winEventId = transferId
                    )
                }
                if (senderId == accountId) {
                    // A socket acknowledgement is NOT a new user Combo tap.
                    // The five-second window is renewed only inside optimisticCombo()
                    // on an actual tap. Late/duplicate acknowledgements must never
                    // restart the countdown when the user has not clicked.
                    if (showLuckyComboButton && !isStaleInitialOwnAck) {
                        lastLuckyComboPayload = JSONObject(payload.toString())
                    }
                }
                if (giftImage.isNotBlank()) {
                    // LuckyGiftFlightOverlay is the sole Lucky image renderer.
                    // Do not also attach the same image to the seat avatar's gifSrc,
                    // which draws a second enlarged copy over the landing avatar.
                    luckyAnimation.launchToRecipients(noticeId, giftImage, recipientIds)
                }
                // Each new send or combo replay renews the same visible notice.
                // The notice only exits after five seconds with no further combo.
                luckyAnimation.renewNotice()
            }
        }
        val seatListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload != null && payload.optString("roomId") == roomId) {
                val seatsJson = payload.optJSONArray("seats") ?: JSONArray()
                val parsed = ArrayList<NativeRoomSeat>()
                for (index in 0 until seatsJson.length()) {
                    val seat = seatsJson.optJSONObject(index) ?: continue
                    val user = seat.optJSONObject("user")
                    val gif = seat.optJSONObject("gif")
                    parsed.add(NativeRoomSeat(number=seat.optInt("number",index+1),occupied=seat.optBoolean("isOccupied",user != null),locked=seat.optBoolean("isLocked",false),muted=seat.optBoolean("isMuted",false),selfMuted=seat.optBoolean("isSelfMuted",false),speaking=seat.optBoolean("isSpeaking",false),userName=if (user == null) "" else user.optString("name","User"),userImage=if (user == null) "" else if (user.optString("accountId",user.optString("userId","")) in setOf("100002", "100003")) "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/logo.png" else sequenceOf("image", "dp", "photo", "photoURL", "photoUrl", "avatar", "avatarUrl", "profileImage", "profileImageUrl", "profile_image", "imageUrl", "picture").map { user.optString(it, "").trim() }.firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }.orEmpty(),accountId=if (user == null) "" else user.optString("accountId",user.optString("userId","")),gifSrc=gif?.optString("src","") ?: "",gifTimestamp=gif?.optLong("timestamp",0L) ?: 0L,gifDurationMs=gif?.optLong("duration",5000L) ?: 5000L,gifScale=((gif?.optDouble("scale",0.8) ?: 0.8).toFloat())))
                }
                mainHandler.post {
                    // A fast seat transfer can briefly produce a snapshot containing
                    // the same account in both its old and new seats. Keep only the
                    // newest occurrence in the payload so Compose never draws two avatars.
                    val seenOccupiedAccounts = mutableSetOf<String>()
                    val normalizedParsed = parsed.asReversed().filter { seat ->
                        !seat.occupied || seat.accountId.isBlank() || seenOccupiedAccounts.add(seat.accountId)
                    }.asReversed()
                    val byNumber = normalizedParsed.associateBy { it.number }
                    if (payload.optBoolean("patch", false)) {
                        val removed = payload.optJSONArray("removedSeatNumbers") ?: JSONArray()
                        for (index in seats.indices) {
                            val number = seats[index].number
                            if ((0 until removed.length()).any { removed.optInt(it) == number }) {
                                seats[index] = NativeRoomSeat(number = number)
                            }
                            val incoming = byNumber[number] ?: continue
                            seats[index] = incoming.copy(
                                speaking = !incoming.muted && !incoming.selfMuted &&
                                    (incoming.speaking || incoming.accountId in activeVoiceSpeakerIds)
                            )
                        }
                        normalizedParsed.filter { incoming -> seats.none { it.number == incoming.number } }.forEach { incoming ->
                            seats.add(incoming.copy(
                                speaking = !incoming.muted && (incoming.speaking || incoming.accountId in activeVoiceSpeakerIds)
                            ))
                        }
                    } else {
                        for (index in seats.indices) {
                            val number = seats[index].number
                            val incoming = byNumber[number]
                            seats[index] = incoming?.copy(
                                speaking = !incoming.muted && !incoming.selfMuted && (incoming.speaking || incoming.accountId in activeVoiceSpeakerIds)
                            ) ?: NativeRoomSeat(number=number)
                        }
                        normalizedParsed.filter { it.number !in seats.map(NativeRoomSeat::number) }.forEach { incoming ->
                            seats.add(incoming.copy(
                                speaking = !incoming.muted && (incoming.speaking || incoming.accountId in activeVoiceSpeakerIds)
                            ))
                        }
                    }
                    // Reconcile the local hint against authoritative universal seat state.
                    // A server-side leave or kick therefore removes stale local cache too.
                    val confirmedOwnSeat = seats.firstOrNull { it.occupied && it.accountId == accountId }
                    if (confirmedOwnSeat != null) saveLastRoomSeat(confirmedOwnSeat)
                    else clearLastRoomSeat()
                }
            }
        }
        // Seat snapshots are delivered only through the versioned universal stream.
        val universalSeatListener = Emitter.Listener { args ->
            val envelope = args.firstOrNull() as? JSONObject ?: return@Listener
            if (envelope.optInt("schemaVersion", 0) != 1 ||
                envelope.optString("action") != "room_seats") return@Listener
            val payload = envelope.optJSONObject("payload") ?: return@Listener
            seatListener.call(payload)
        }
        val voiceSpeakerListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload != null && payload.optString("roomId") == roomId) {
                val speakingUserId = payload.optString("userId").trim()
                if (speakingUserId.isNotBlank()) {
                    val isSpeakingNow = payload.optBoolean("speaking", false)
                    mainHandler.post {
                        if (isSpeakingNow) activeVoiceSpeakerIds.add(speakingUserId)
                        else activeVoiceSpeakerIds.remove(speakingUserId)
                        for (index in seats.indices) {
                            val seat = seats[index]
                            if (seat.accountId == speakingUserId) {
                                seats[index] = seat.copy(speaking = isSpeakingNow && !seat.muted && !seat.selfMuted)
                            }
                        }
                    }
                }
            }
        }
        val universalRoomEventListener = Emitter.Listener { args ->
            val envelope = args.firstOrNull() as? JSONObject ?: return@Listener
            if (envelope.optInt("schemaVersion", 0) != 1 ||
                envelope.optString("category") != "home_room") return@Listener
            val payload = envelope.optJSONObject("payload") ?: return@Listener
            when (envelope.optString("action")) {
                "room_entry" -> {
                    messageListener.call(payload)
                    if (payload.has("vehicle")) vehicleEntryListener.call(payload)
                }
                "room_message", "room_chat_message" -> messageListener.call(payload)
                "room_chat_cleared" -> clearedListener.call(payload)
                "room_vehicle_entry" -> vehicleEntryListener.call(payload)
                "room_voice_speaker" -> voiceSpeakerListener.call(payload)
                "room_kick_announcement" -> kickAnnouncementListener.call(payload)
            }
        }
        val roomSnapshotListener = Emitter.Listener { args ->
            val envelope = args.firstOrNull() as? JSONObject ?: return@Listener
            if (envelope.optInt("schemaVersion", 0) != 1 ||
                envelope.optString("action") != "room_snapshot") return@Listener
            val payload = envelope.optJSONObject("payload") ?: return@Listener
            if (payload.optString("roomId") != roomId) return@Listener
            presenceListener.call(arrayOf(JSONObject(payload.toString()).put("users", payload.optJSONArray("users") ?: JSONArray())))
            seatListener.call(arrayOf(JSONObject(payload.toString()).put("seats", payload.optJSONArray("seats") ?: JSONArray())))
            val roomData = payload.optJSONObject("room")
            val followersArray = payload.optJSONArray("followers")
                ?: roomData?.optJSONArray("roomFollow") ?: JSONArray()
            val resolvedFollowers = (0 until followersArray.length()).mapNotNull { index ->
                val item = followersArray.optJSONObject(index) ?: return@mapNotNull null
                roomInfoFollower(item).takeIf { it.accountId.isNotBlank() }
            }.distinctBy { it.accountId }
            mainHandler.post {
                followedRoomUsers = resolvedFollowers
                followed = payload.optBoolean("followed", resolvedFollowers.any { it.accountId == accountId })
                if (roomData != null) {
                    val name = roomData.optString("name", roomData.optString("roomName", "")).trim()
                    if (name.isNotBlank() && name != "null") roomName = name
                    val rawImage = sequenceOf("dp", "image", "roomDp", "roomImage", "imageUrl", "avatarUrl")
                        .map { roomData.optString(it, "").trim() }
                        .firstOrNull {
                            it.isNotBlank() && it != "null" && it != "undefined" &&
                                !it.substringBefore("?").lowercase().let { image ->
                                    image.endsWith("/default-avatar.png") || image == "default-avatar.png" ||
                                        image.endsWith("/default-room.png") || image.endsWith("/placeholder.png")
                                }
                        }.orEmpty()
                    if (rawImage.startsWith("data:image/", true)) {
                        roomImage = "https://zyora-group-voice-chat.onrender.com/api/rooms/image?roomId=" +
                            java.net.URLEncoder.encode(roomId, "UTF-8") + "&v=" + payload.optLong("imageUpdatedAt", payload.optLong("updatedAt", 1L))
                    } else if (rawImage.isNotBlank()) {
                        roomImage = if (rawImage.startsWith("/")) "https://zyora-group-voice-chat.onrender.com$rawImage" else rawImage
                    }
                    announcement = roomData.optString("announcement", roomData.optString("message", ""))
                    showRoomSettingsAnnouncementInChat = announcement.isNotBlank()
                    val mode = roomData.optInt("micMode", roomMicMode)
                    if (mode in listOf(5, 10, 15)) roomMicMode = mode
                    val theme = roomData.optString("theme", "").trim()
                    if (theme.isNotBlank() && theme != "null") roomTheme = theme
                    roomCustomThemeUrl = roomData.optString("customTheme", roomCustomThemeUrl)
                    publicMsgOff = roomData.optBoolean("publicMsgOff", publicMsgOff)
                    locked = roomData.optBoolean("isLocked", locked)
                    val admins = roomData.optJSONArray("admin")
                    if (admins != null) {
                        roomAdminIds = (0 until admins.length()).mapNotNull { index ->
                            val value = admins.opt(index)
                            when (value) {
                                is JSONObject -> sequenceOf("accountId", "userId", "id", "uid")
                                    .map { value.optString(it).trim() }.firstOrNull { it.isNotBlank() && it != "null" }
                                is String -> value.trim().takeIf { it.isNotBlank() && it != "null" }
                                else -> null
                            }
                        }.distinct()
                    }
                }
            }
        }
        val roomFollowListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload?.optString("roomId") == roomId) {
                val followers = payload.optJSONArray("followers")
                if (followers != null) {
                    val updated = (0 until followers.length()).mapNotNull { index ->
                        val item = followers.optJSONObject(index) ?: return@mapNotNull null
                        roomInfoFollower(item).takeIf { it.accountId.isNotBlank() }
                    }.distinctBy { it.accountId }
                    mainHandler.post { followedRoomUsers = updated }
                }
                if (payload.optString("userId") == accountId) {
                    mainHandler.post { followed = payload.optString("action") == "follow" }
                }
            }
        }
        val roomLockedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload != null && payload.optString("roomId") == roomId) {
                mainHandler.post {
                    android.widget.Toast.makeText(appContext, "This room is locked. Please reopen it to enter with the password.", android.widget.Toast.LENGTH_SHORT).show()
                    onClose()
                }
            }
        }

        val roomJoinBlockedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload != null && payload.optString("roomId") == roomId) {
                mainHandler.post { showRoomOwnerBlockedToast = true }
                mainHandler.postDelayed({ showRoomOwnerBlockedToast = false; onClose() }, 2200)
            }
        }
        val settingsListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload != null && payload.optString("roomId") == roomId) {
                val updatedMicMode = payload.optInt("micMode", roomMicMode)
                val hasAnnouncement = payload.has("announcement") || payload.has("message")
                val updatedAnnouncement = if (payload.has("announcement")) payload.optString("announcement", "")
                    else payload.optString("message", "")
                mainHandler.post {
                    if (updatedMicMode in listOf(5, 10, 15)) {
                        roomMicMode = updatedMicMode
                        appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE)
                            .edit().putInt("micMode_$roomId", updatedMicMode).apply()
                    }
                    if (payload.has("theme")) {
                        val updatedTheme = payload.optString("theme").trim()
                        if (updatedTheme.isNotBlank() && updatedTheme != "null") {
                            roomTheme = updatedTheme
                            appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE)
                                .edit().putString("theme_$roomId", updatedTheme).apply()
                        }
                    }
                    if (payload.has("customTheme")) {
                        val updatedCustomTheme = payload.optString("customTheme").trim()
                        roomCustomThemeUrl = updatedCustomTheme
                        appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE)
                            .edit().putString("customTheme_$roomId", updatedCustomTheme).apply()
                    }
                    if (payload.has("isLocked")) {
                        locked = payload.optBoolean("isLocked", locked)
                        appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE)
                            .edit().putBoolean("room_locked_$roomId", locked).apply()
                    }
                    if (hasAnnouncement) {
                        announcement = updatedAnnouncement
                        showRoomSettingsAnnouncementInChat = if (payload.has("announcementChatVisible")) payload.optBoolean("announcementChatVisible") else updatedAnnouncement.isNotBlank()
                        appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).edit().putBoolean("announcement_chat_visible_$roomId", showRoomSettingsAnnouncementInChat).apply()
                    }
                    if (payload.has("publicMsgOff")) {
                        val updatedPublicMsgOff = payload.optBoolean("publicMsgOff", true)
                        if (updatedPublicMsgOff != publicMsgOff) {
                            publicMsgOff = updatedPublicMsgOff
                            val noticeId = "public-message-setting-$roomId-${payload.optLong("publicMsgUpdatedAt", payload.optLong("updatedAt", System.currentTimeMillis()))}-$updatedPublicMsgOff"
                            if (messages.none { it.id == noticeId }) {
                                messages.add(
                                    NativeRoomMessage(
                                        id = noticeId,
                                        text = if (updatedPublicMsgOff) "Public Message OFF" else "Public Message ON",
                                        sender = "System",
                                        senderImage = "",
                                        senderAccountId = roomId,
                                        timestamp = payload.optLong("publicMsgUpdatedAt", payload.optLong("updatedAt", System.currentTimeMillis())),
                                        type = "pk_system"
                                    )
                                )
                            }
                        }
                    }
                    if (payload.has("roomName")) roomName = payload.optString("roomName", latestRoomName)
                    if (payload.has("roomDp")) {
                        val rawRoomDp = payload.optString("roomDp").trim()
                        val isRoomPlaceholder = rawRoomDp.substringBefore("?").lowercase().let { image ->
                            image.endsWith("/default-avatar.png") || image == "default-avatar.png" ||
                                image.endsWith("/default-room.png") || image.endsWith("/placeholder.png")
                        }
                        if (rawRoomDp.startsWith("data:image/", true) || rawRoomDp.isBlank() || isRoomPlaceholder) {
                            roomImage = "https://zyora-group-voice-chat.onrender.com/api/rooms/image?roomId=" + java.net.URLEncoder.encode(roomId, "UTF-8") + "&v=" + payload.optLong("imageUpdatedAt", payload.optLong("updatedAt", 1L))
                        } else if (rawRoomDp.isNotBlank() && rawRoomDp != "null" && rawRoomDp != "undefined") {
                            roomImage = if (rawRoomDp.startsWith("/")) "https://zyora-group-voice-chat.onrender.com$rawRoomDp" else rawRoomDp
                        }
                    }
                    if (payload.has("addedAdminId")) {
                        val addedAdminId = payload.optString("addedAdminId").trim()
                        val addedAdminName = payload.optString("addedAdminName").trim().ifBlank { "User" }
                        if (addedAdminId.isNotBlank()) {
                            val noticeId = "admin-added-$roomId-$addedAdminId-${payload.optLong("updatedAt")}"
                            if (messages.none { it.id == noticeId }) {
                                val ownerName = payload.optString("actorName").trim().ifBlank { latestRoomDisplayName.ifBlank { "Room Owner" } }
                                val ownerImage = payload.optString("actorImage").trim().ifBlank { latestRoomDisplayImage }
                                val ownerId = payload.optString("actorId").trim().ifBlank { roomOwner.accountId.ifBlank { roomOwner.id.ifBlank { roomId } } }
                                messages.add(NativeRoomMessage(noticeId, "Set $addedAdminName as Admin", ownerName, ownerImage, ownerId, payload.optLong("updatedAt", System.currentTimeMillis()), "message"))
                            }
                        }
                    }
                    if (payload.has("admin") && payload.optJSONArray("admin") != null) {
                        val adminsJson = payload.optJSONArray("admin")!!
                        roomAdminIds = (0 until adminsJson.length()).flatMap { index ->
                            val entry = adminsJson.opt(index)
                            when (entry) {
                                is JSONObject -> listOf("accountId", "userId", "id", "uid")
                                    .mapNotNull { key -> entry.optString(key).trim().takeIf { it.isNotBlank() && it != "null" } }
                                is String -> listOf(entry.trim()).filter { it.isNotBlank() && it != "null" }
                                else -> emptyList()
                            }
                        }.distinct()
                    }
                }
            }
        }
        val universalRoomSettingsListener = Emitter.Listener { args ->
            val envelope = args.firstOrNull() as? JSONObject ?: return@Listener
            if (envelope.optInt("schemaVersion", 0) != 1 ||
                envelope.optString("action") != "room_settings_updated") return@Listener
            val payload = envelope.optJSONObject("payload") ?: return@Listener
            settingsListener.call(payload)
        }
        var joinMessageSent = false
        // Room pages can reuse an already-connected room socket. In that path the
        // server does not emit a new room_vehicle_entry event, so resolve the current
        // user's equipped Bag vehicle directly as a reliable playback fallback.
        fun loadEquippedRoomVehicle() {
            val vehicleLookupIds = listOf(
                currentUser.uid,
                currentUser.id,
                currentUser.accountId,
                accountId,
                appContext.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE)
                    .getString("uid", "").orEmpty()
            ).filter { it.isNotBlank() && it != "guest" }.distinct()
            if (vehicleLookupIds.isEmpty()) return
            // Inventory is already kept fresh by store_inventory_updated socket events.
            // Read that confirmed local snapshot immediately; do not schedule another coroutine
            // for a disk-only lookup on the room-entry critical path.
            val equipped = vehicleLookupIds.firstNotNullOfOrNull { lookupId ->
                runCatching {
                    val items = readNativeStoreInventoryCache(appContext, lookupId)
                    (0 until items.length()).mapNotNull { items.optJSONObject(it) }
                        .firstOrNull { item ->
                            item.optString("tab") == "Vehicle" &&
                                item.optBoolean("equipped") &&
                                (item.optLong("expiresAt") <= 0L || item.optLong("expiresAt") > System.currentTimeMillis()) &&
                                item.optString("video").isNotBlank()
                        }
                }.getOrNull()
            }
            if (equipped != null && latestEntryEffectEnabled) {
                val video = equipped.optString("video").trim()
                val videoUrl = if (video.startsWith("http://", true) || video.startsWith("https://", true)) video
                    else "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/" + video
                val itemId = equipped.optString("itemId").trim()
                mainHandler.post {
                    // The server excludes the joining socket from room_vehicle_entry.
                    if (roomVehiclePreview.isBlank()) {
                        roomVehiclePreview = videoUrl
                        roomVehiclePreviewItemId = itemId
                    } else if (pendingRoomVehicleEntries.size < 20) {
                        pendingRoomVehicleEntries.add(videoUrl to itemId)
                    }
                }
            }
        }
        val connectListener = Emitter.Listener {
            // Join the room immediately after the WebSocket handshake. Profile cache
            // persistence is useful metadata work, but must never sit on the critical
            // room-entry path and delay the authoritative seat/presence snapshots.
            val joinPayload = JSONObject().put("roomId",roomId).put("userId",currentUser.uid.ifBlank{currentUser.id.ifBlank{accountId}}).put("accountId",accountId).put("roomOwnerId",roomOwner.uid.ifBlank{roomOwner.id.ifBlank{roomOwner.accountId.ifBlank{roomId}}}).put("name",latestRoomDisplayName).put("dp",latestRoomDisplayImage).put("roomName",latestRoomName).put("roomImage",latestRoomImage).put("level", maxOf(canonicalOwnLevel.get(), roomAuthPrefs.getInt("level", 0))).put("suppressEntry", joinMessageSent)
            roomSocket.emitRoomAction("room_join",joinPayload)
            subscribeRoomWallet()
            
            // Optimistically show the joining account immediately; the authoritative
            // room_presence snapshot replaces this seed as soon as the server replies.
            if (accountId.isNotBlank() && accountId != "guest") {
                mainHandler.post {
                    if (backendRoomUsers.none { it.accountId == accountId }) {
                        backendRoomUsers.add(ActiveUserNative(
                            accountId = accountId,
                            name = latestRoomDisplayName.ifBlank { "User" },
                            image = latestRoomDisplayImage,
                            country = "",
                            level = maxOf(canonicalOwnLevel.get(), roomAuthPrefs.getInt("level", 0)).coerceIn(0, 100),
                            gender = ""
                        ))
                    }
                }
            }
            roomIoScope.launch {
                runCatching {
                    val profileDb = NativeIndexDatabase(appContext)
                    val currentProfile = currentProfileKeys.firstNotNullOfOrNull { profileDb.loadProfile(it) } ?: JSONObject()
                    if (!currentProfile.has("name") && latestRoomDisplayName.isNotBlank()) currentProfile.put("name", latestRoomDisplayName)
                    if (!currentProfile.has("image") && latestRoomDisplayImage.isNotBlank()) currentProfile.put("image", latestRoomDisplayImage)
                    currentProfileKeys.forEach { profileDb.saveProfile(it, currentProfile) }
                }
            }
            // A kept-room reconnect restores the existing room session. Do not replay
            // the entry vehicle animation when silently restoring that session.
            if (!joinMessageSent && latestEntryEffectEnabled) loadEquippedRoomVehicle()
            if (latestShowChat) roomSocket.emitRoomAction("room_chat_view", JSONObject().put("roomId", roomId).put("userId", accountId).put("active", true))
            if (!joinMessageSent && accountId != "guest") {
                joinMessageSent = true
                val joinCreatedAt = System.currentTimeMillis()
                val joinId = "$accountId-$joinCreatedAt"
                val joinName = latestRoomDisplayName.ifBlank { "User" }
                val joinImage = latestRoomDisplayImage.ifBlank { ZYORA_DEFAULT_AVATAR_URL }
                val nativeJoin = NativeRoomMessage(joinId,"Enter the Room",joinName,joinImage,accountId,joinCreatedAt,"join")
                mainHandler.post {
                    if (messages.none { it.id == joinId }) messages.add(nativeJoin)
                    if (entryToasts.none { it.id == joinId }) {
                        entryToasts.add(NativeEntryToast(joinId,joinName,joinImage,accountId=accountId))
                        mainHandler.postDelayed({ entryToasts.removeAll { it.id == joinId } },4000)
                    }
                }
            }
            roomSocket.emitRoomAction("room_snapshot_request",JSONObject().put("roomId",roomId).put("includeLuckyBag",true))
        }
        roomSocket.on("zyora_universal_event", roomSnapshotListener)
        // The shared room roster is consumed only from the Universal Event envelope.
        roomSocket.on("zyora_universal_event", universalRoomPresenceListener)
        roomSocket.on("zyora_universal_event", universalRoomEventListener)
        roomSocket.on("zyora_universal_event", giftVideoListener)
        roomSocket.on("avatar_frame_updated", avatarFrameUpdatedListener)
        roomSocket.on("room_seat_invite", seatInviteListener)
        roomSocket.on("room_kicked", roomKickedListener)
        roomSocket.on("room_kick_blocked", roomKickBlockedListener)
        roomSocket.on("room_seat_invite_result", seatInviteResultListener)
        roomSocket.on("room_kick_announcement",kickAnnouncementListener)
        roomSocket.on("pk_system_message",pkSystemMessageListener)
        roomSocket.on("pk_started",pkStartedRoomListener)
        roomSocket.on("zyora_universal_event",universalSeatListener)
        roomSocket.on("zyora_universal_event", universalWalletBalanceListener)
        roomSocket.on("zyora_universal_event", luckyGiftReceivedListener)
        // Gift transfers are broadcast as their own confirmed event; listen directly so
        // Lucky Gift chat does not depend on a Universal Event adapter or wrapper.
        roomSocket.on("coin_transfer_received", luckyGiftReceivedListener)
        roomSocket.on("coin_transfer_failed", coinTransferFailedListener)
        val roomPublicMessageBlockedListener = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject
            if (payload != null && payload.optString("roomId") == roomId) {
                mainHandler.post { showPublicMessageClosedToast = true }
                mainHandler.postDelayed({ showPublicMessageClosedToast = false }, 1800)
            }
        }
        roomSocket.on("zyora_universal_event", universalRoomSettingsListener)
        roomSocket.on("room_public_message_blocked", roomPublicMessageBlockedListener)
        roomSocket.on("room_join_blocked", roomJoinBlockedListener)
        roomSocket.on("room_locked", roomLockedListener)
        roomSocket.on("room_follow_updated", roomFollowListener)
        roomSocket.on("lucky_bag_banner",luckyBagBannerListener)
        roomSocket.on("lucky_bag_snapshot", luckyBagSnapshotListener)
        roomSocket.on(Socket.EVENT_CONNECT,connectListener)
        if (roomSocket.connected()) {
            // Home may have established the shared transport before this room was
            // opened. Join exactly once for this room screen lifecycle, then request
            // its room-scoped snapshot on the same connection.
            // connectListener already performs the room_join, one room snapshot request,
            // and optional chat-view subscription for this screen lifecycle.
            connectListener.call()
        } else {
            roomSocket.connect()
        }
        onDispose {
            // A real room exit must stop the foreground music service even when navigation
            // bypasses the Exit-menu button. Keep the saved track metadata for the next visit.
            runCatching {
                appContext.startService(Intent(appContext, RoomMusicService::class.java)
                    .setAction(RoomMusicService.ACTION_STOP))
            }
            miniMusicTrack?.let { track ->
                persistLastRoomTrack(track)
                MusicPlaybackState.currentTrack = track
            }
            isMusicPlaying = false
            MusicPlaybackState.isPlaying = false
            MusicPlaybackState.currentPlayingUri = null
            // This effect is disposed only on a real room switch/exit. A minimized room
            // stays composed, so its Socket.IO listeners and voice state remain alive.
            roomIoScope.cancel()
            mainHandler.removeCallbacksAndMessages(null)
            roomSocket.emitRoomAction("room_chat_view", JSONObject().put("roomId", roomId).put("userId", accountId).put("active", false))
            roomSocket.emitRoomAction("room_leave",JSONObject().put("roomId",roomId).put("userId",accountId).put("accountId",accountId))
            // A deliberate room exit clears the local seat cache; temporary socket
            // disconnects do not dispose this room effect and therefore keep recovery state.
            clearLastRoomSeat()
            roomSocket.off("zyora_universal_event", roomSnapshotListener)
            roomSocket.off("zyora_universal_event", universalRoomPresenceListener)
                roomSocket.off("zyora_universal_event", giftVideoListener)
            roomSocket.off("avatar_frame_updated", avatarFrameUpdatedListener)
            roomSocket.off("room_seat_invite", seatInviteListener)
            roomSocket.off("room_kicked", roomKickedListener)
            roomSocket.off("room_kick_blocked", roomKickBlockedListener)
            roomSocket.off("room_seat_invite_result", seatInviteResultListener)
            roomSocket.off("room_kick_announcement",kickAnnouncementListener)
            roomSocket.off("pk_system_message",pkSystemMessageListener)
            roomSocket.off("pk_started",pkStartedRoomListener)
            roomSocket.off("zyora_universal_event",universalSeatListener)
            roomSocket.off("zyora_universal_event", universalWalletBalanceListener)
            roomSocket.off("zyora_universal_event", luckyGiftReceivedListener)
            roomSocket.off("coin_transfer_received", luckyGiftReceivedListener)
            roomSocket.off("coin_transfer_failed", coinTransferFailedListener)
            mainHandler.post { activeVoiceSpeakerIds.clear() }
            roomSocket.off("zyora_universal_event", universalRoomSettingsListener)
            roomSocket.off("room_public_message_blocked", roomPublicMessageBlockedListener)
            roomSocket.off("room_join_blocked", roomJoinBlockedListener)
            roomSocket.off("room_locked", roomLockedListener)
            roomSocket.off("room_follow_updated", roomFollowListener)
            roomSocket.off("lucky_bag_banner",luckyBagBannerListener)
            roomSocket.off("lucky_bag_snapshot", luckyBagSnapshotListener)
            roomSocket.off(Socket.EVENT_CONNECT,connectListener)
            // Keep the app-wide transport alive for Home and other realtime features.
            roomSocketRef.value=null
            mainHandler.post { backendRoomUsers.clear() }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .onGloballyPositioned { coordinates ->
                if (coordinates.isAttached) roomRootSize = coordinates.size
            }
            .pointerInput(musicControllerVisible, musicControllerMinimized, musicControllerBounds) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var up = down
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        up = event.changes.firstOrNull { it.id == down.id } ?: up
                    } while (up.pressed)
                    if (musicControllerVisible && !musicControllerMinimized &&
                        musicControllerBounds != Rect.Zero && !musicControllerBounds.contains(up.position)
                    ) {
                        musicControllerMinimized = true
                    }
                }
            }
    ){
        if (roomToastText.isNotBlank()) {
            Text(
                text = roomToastText,
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center).zIndex(102f)
                    .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.70f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        if (showRoomOwnerBlockedToast) {
            Text(
                text = "You're blocked by Room owner",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.align(Alignment.Center).zIndex(101f)
                    .clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = 0.70f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        if (showPublicMessageClosedToast) {
            Text(
                text = "Public Message are close",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .zIndex(100f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.70f))
                    .padding(horizontal = 14.dp, vertical = 9.dp)
            )
        }
        JitsiRoomAudio(roomId=roomId,userName=roomDisplayName,localAccountId=accountId,canSpeak=seats.any { it.number <= roomMicMode && it.occupied && it.accountId == accountId && !it.muted && !it.selfMuted },hasActiveSpeaker=seats.any { it.number <= roomMicMode && it.occupied && !it.muted && !it.selfMuted },roomMemberCount=activeRoomUsers.asSequence().map { it.accountId }.filter { it.isNotBlank() }.distinct().count(),canShareMusic=seats.any { it.occupied && it.accountId == accountId },playbackVoiceEnabled=speaker,roomSocket=roomSocketRef.value,musicUri=miniMusicTrack?.url ?: MusicPlaybackState.currentPlayingUri,musicPlaying=isMusicPlaying,onSpeakingChanged={localVoiceSpeaking=it},onMusicActivityChanged={publisherId,active -> if(active) activeMusicSpeakerIds.add(publisherId) else activeMusicSpeakerIds.remove(publisherId)})
        AsyncImage(model=when(roomTheme) {
            "forest-night" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/1784875884052~2.jpg"
            "mood-light" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/1784533036732~2.jpg"
            "lantern-tree" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_000000001db88211a17274a0cb143387.png"
            "northern-light" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_000000004f388211b534832cd6b1f1a2.png"
            "sword-ruins" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_0000000085a48211ae91d22ca50879e2.png"
            "cornfield-portal" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000baec8211b803a01c54381503.png"
            "deer-moonlight" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000dec082119e076cff4bc01164.png"
            "moon-light-new" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_0000000050288211aecacc1c105240c7.png"
            "dark-night-flower" -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_000000006ec4821182b483795db2d94c.png"
            "custom" -> roomCustomThemeUrl.takeIf { it.startsWith("https://") } ?: "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/1784875884052~2.jpg"
            else -> if (purchasedRoomThemeImage.isNotBlank()) "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/$purchasedRoomThemeImage" else "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/1784875884052~2.jpg"
        },contentDescription="Room theme background",modifier=Modifier.fillMaxSize(),contentScale=ContentScale.Crop)

        // Keep the existing Cup and Music pills in their original left-side row.
        Row(modifier = Modifier.align(Alignment.TopStart).padding(top = 90.dp, start = 4.dp),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.height(22.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.20f)).clickable { showRoomCupOnline = false; showRoomCup = true }.padding(horizontal = 10.dp),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Default.EmojiEvents, contentDescription = "Top Cup", tint = Color(0xFFFFD54F), modifier = Modifier.size(17.dp))
                RoomDailyCupTotal(roomId, roomSocketRef.value)
            }
            if (musicControllerVisible && miniMusicTrack != null) {
                Row(modifier = Modifier.height(26.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.30f)).clickable { musicControllerMinimized = false }.padding(start = 2.dp, end = 10.dp),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AsyncImage(model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000ee70820b9fd0dfe71739874e.png",contentDescription = "Music",modifier = Modifier.size(20.dp),contentScale = ContentScale.Fit)
                    Text(text = miniMusicTrack?.name.orEmpty(),color = Color.White,fontSize = 11.sp,fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,maxLines = 1,overflow = TextOverflow.Clip,modifier = Modifier.widthIn(max = 60.dp).basicMarquee(iterations = Int.MAX_VALUE))
                }
            }
        }
        run {
            val onlinePillUser = activeRoomUsers.firstOrNull { it.accountId.isNotBlank() }
            Row(
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 90.dp, end = 0.dp)
                    .height(27.dp).widthIn(max = 66.dp)
                    .clip(RoundedCornerShape(topStart = 100.dp, bottomStart = 100.dp, topEnd = 0.dp, bottomEnd = 0.dp))
                    .background(Color.Black.copy(alpha = 0.30f))
                    .clickable { showRoomCup = true; showRoomCupOnline = true }
                    .padding(start = 8.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AsyncImage(
                    model = onlinePillUser?.image?.trim()?.takeIf {
                        it.isNotBlank() && it != "null" && it != "undefined" && !it.endsWith("/default-avatar.png", true)
                    } ?: roomDisplayImage.takeIf { it.isNotBlank() }
                        ?: "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/default-avatar.png",
                    contentDescription = "Room user",
                    modifier = Modifier.size(17.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
                val trackWave = rememberInfiniteTransition(label = "online_user_track_wave")
                val waveOne by trackWave.animateFloat(
                    initialValue = 0.25f, targetValue = 0.95f,
                    animationSpec = infiniteRepeatable(tween(360), RepeatMode.Reverse), label = "wave_one"
                )
                val waveTwo by trackWave.animateFloat(
                    initialValue = 0.90f, targetValue = 0.30f,
                    animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "wave_two"
                )
                val waveThree by trackWave.animateFloat(
                    initialValue = 0.40f, targetValue = 1.0f,
                    animationSpec = infiniteRepeatable(tween(390), RepeatMode.Reverse), label = "wave_three"
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Canvas(modifier = Modifier.size(width = 8.dp, height = 10.dp)) {
                        val barX = listOf(1f, size.width / 2f, size.width - 1f)
                        val barHeights = listOf(waveOne, waveTwo, waveThree)
                        barX.forEachIndexed { index, x ->
                            val barHeight = size.height * barHeights[index]
                            drawLine(
                                color = Color(0xFF42A5F5),
                                start = Offset(x, size.height - barHeight),
                                end = Offset(x, size.height),
                                strokeWidth = 2.0f,
                                cap = StrokeCap.Round
                            )
                        }
                    }
                    Text(
                        activeRoomUsers.count { it.accountId.isNotBlank() }.toString(),
                        color = Color.White, fontSize = 8.sp, lineHeight = 8.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1
                    )
                }
            }
        }

        // FULL ROOM CONTENT LAYOUT
        RoomPageBlock {
Column(Modifier.fillMaxSize()) { // REMOVED imePadding() FROM HERE TO PREVENT TOP UI FROM JUMPING
            
            // --- TOP SECTION (FIXED, NO IME PADDING) ---
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    // Top Room DP card and Top Right Options
                    Row(Modifier.fillMaxWidth().padding(top=40.dp,start=0.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically){ 
                        Row(modifier = Modifier.height(44.dp).clip(RoundedCornerShape(topEnd = 50.dp, bottomEnd = 50.dp)).background(Color.Black.copy(alpha = 0.3f)).padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            FallbackAsyncImage(model = roomImage,contentDescription = "Room profile",modifier = Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).clickable { if (!showInfo) { showRoomShareRequest = false; showInfo = true } },contentScale = ContentScale.Crop)
                            Column(Modifier.padding(start = 8.dp), verticalArrangement = Arrangement.Center) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(text = roomName,color = Color.White,fontSize = 13.sp,fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,maxLines = 1,modifier = Modifier.widthIn(max = 85.dp).basicMarquee(iterations = Int.MAX_VALUE),overflow = TextOverflow.Clip)
                                    CountryFlagImage(roomOwner.country, Modifier.size(18.dp, 12.dp))
                                    if (accountId != roomOwner.accountId.ifBlank { roomOwner.id }) {
                                        if (!followed) {
                                            AsyncImage(
                                                model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261107_003419.png",
                                                contentDescription = "Follow room",
                                                modifier = Modifier.size(26.dp).clickable {
                                            val next = !followed
                                            val previousFollowers = followedRoomUsers
                                            followed = next
                                            val ownRoomFollower = RoomInfoFollower(
                                                accountId, roomDisplayName, roomDisplayImage,
                                                cachedCurrentProfile?.optString("country").orEmpty().ifBlank { currentUser.country },
                                                cachedCurrentProfile?.optString("gender").orEmpty().ifBlank { currentUser.gender }
                                            )
                                            followedRoomUsers = if (next) {
                                                followedRoomUsers.filterNot { it.accountId == accountId } + ownRoomFollower
                                            } else {
                                                followedRoomUsers.filterNot { it.accountId == accountId }
                                            }
                                            onFollowToggle(roomId, next)
                                            CoroutineScope(Dispatchers.Main).launch {
                                                val result = runCatching {
                                                    withContext(Dispatchers.IO) {
                                                        SocketIOConfig.requestAuthenticatedSnapshot(
                                                            "room_follow_toggle",
                                                            JSONObject()
                                                                .put("userId", accountId)
                                                                .put("roomId", roomId)
                                                                .put("action", if (next) "follow" else "unfollow")
                                                                .put("roomName", roomName)
                                                                .put("roomImage", roomImage)
                                                                .put("roomCountry", roomOwner.country)
                                                                .put("followerName", roomDisplayName)
                                                                .put("followerImage", roomDisplayImage)
                                                                .put("followerCountry", cachedCurrentProfile?.optString("country").orEmpty().ifBlank { currentUser.country }.ifBlank { appContext.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE).getString("country", "").orEmpty() })
                                                                .put("followerGender", cachedCurrentProfile?.optString("gender").orEmpty().ifBlank { currentUser.gender })
                                                                .put("followerCountryCode", cachedCurrentProfile?.optString("countryCode").orEmpty().ifBlank { currentUser.countryCode })
                                                        )
                                                    }
                                                }
                                                if (result.isFailure || result.getOrNull()?.optBoolean("success", true) != true) {
                                                    followed = !next
                                                    followedRoomUsers = previousFollowers
                                                }
                                            }
                                        
                                                },
                                                contentScale = ContentScale.Fit
                                            )
                                        }
                                    }
                                }
                                val roomOwnerAccountId = roomOwner.accountId.ifBlank { roomOwner.id.ifBlank { roomOwner.uid.ifBlank { roomId } } }
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(0.dp), modifier = Modifier.offset(y = (-3).dp)) {
                                    if (ownerVipBadge && ownerVipId.isNotBlank()) {
                                        AsyncImage(
                                            model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261101_125212.png",
                                            contentDescription = "VIP ID",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.height(13.dp).widthIn(min = 12.dp, max = 18.dp)
                                        )
                                        Text(ownerVipId, color = Color.White.copy(alpha = 0.9f), fontSize = 10.sp, maxLines = 1, softWrap = false)
                                    } else if (roomOwnerAccountId in setOf("1000", "1001", "1002", "1003", "100002", "100003", "500001", "500002", "500003", "500004", "500005")) {
                                        AsyncImage(
                                            model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261101_125212.png",
                                            contentDescription = "Purple ID Badge",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.height(13.dp).widthIn(min = 12.dp, max = 18.dp)
                                        )
                                        Text(roomOwnerAccountId, color = Color.White.copy(alpha = 0.9f), fontSize = 10.sp, maxLines = 1, softWrap = false)
                                    } else {
                                        Text("ID: $roomOwnerAccountId", color = Color.White.copy(alpha = 0.9f), fontSize = 10.sp, maxLines = 1, softWrap = false)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        // Right aligned Top Icons
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                            val isRoomOwner = accountId.isNotBlank() && accountId == roomOwner.accountId.ifBlank { roomOwner.id }
                            if (isRoomOwner) {
                                Box(Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha=.30f)).clickable { showSettings = true },contentAlignment=Alignment.Center){Image(painterResource(R.drawable.ic_hurry_settings),contentDescription="Room settings",modifier=Modifier.size(18.dp))}
                            }
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha=.30f)).clickable { showInfo = false; showRoomShareRequest = true },contentAlignment=Alignment.Center) {
                                Canvas(Modifier.size(17.dp)) {
                                    val p = Path().apply {
                                        moveTo(size.width*.18f,size.height*.82f)
                                        quadraticTo(size.width*.18f,size.height*.35f,size.width*.52f,size.height*.35f)
                                        lineTo(size.width*.52f,size.height*.14f)
                                        lineTo(size.width*.94f,size.height*.50f)
                                        lineTo(size.width*.52f,size.height*.86f)
                                        lineTo(size.width*.52f,size.height*.65f)
                                        quadraticTo(size.width*.30f,size.height*.65f,size.width*.18f,size.height*.82f)
                                    }
                                    drawPath(p,Color.White,style=Stroke(width=1.8.dp.toPx(),join=StrokeJoin.Round,cap=StrokeCap.Round))
                                }
                            }
                            Box(Modifier.size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha=.30f)).clickable{showExitMenu=true},contentAlignment=Alignment.Center){Image(painterResource(R.drawable.ic_hurry_power),contentDescription="Exit room",modifier=Modifier.size(18.dp))}
                        }
                    }
                    
                    // FIXED HEIGHT ROW TO PREVENT JUMPING
                    Spacer(Modifier.height(0.2.dp))
                    Row(modifier = Modifier.padding(start = 4.dp).height(26.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {}
                    
                    // Seat tap policy: only owner/admin opens the seat action sheet; regular users take an available seat directly.
                    val seatActorIds = setOf(accountId, currentUser.uid, currentUser.id, currentUser.accountId)
                        .map { it.trim() }.filter { it.isNotBlank() }.toSet()
                    val canManageRoomSeats = seatActorIds.isNotEmpty() && (
                        seatActorIds.any { it in setOf(roomOwner.accountId, roomOwner.id, roomOwner.uid, roomId).map(String::trim).filter(String::isNotBlank).toSet() } ||
                        roomAdminIds.any { it.trim() in seatActorIds }
                    )
                    val handleSeatTap: (NativeRoomSeat) -> Unit = { tappedSeat ->
                        selectedSeat = tappedSeat.number
                        if (tappedSeat.occupied) {
                            showSeatSheet = false
                        } else if (canManageRoomSeats) {
                            showSeatSheet = true
                        } else if (accountId.isNotBlank() && accountId != "guest") {
                            val displayName = roomDisplayName.ifBlank { "User" }
                            val displayImage = roomDisplayImage.ifBlank { ZYORA_DEFAULT_AVATAR_URL }
                            val user = JSONObject().put("name", displayName).put("image", displayImage).put("accountId", accountId)
                            val targetIndex = seats.indexOfFirst { it.number == tappedSeat.number }
                            if (targetIndex >= 0 && !seats[targetIndex].occupied) {
                                // Move this account off its previous seat immediately.
                                // Previously only the destination was painted optimistically,
                                // leaving the old avatar visible until the server snapshot.
                                seats.indices.filter { index ->
                                    index != targetIndex && seats[index].occupied &&
                                        (seats[index].accountId.trim() in seatActorIds ||
                                            seats[index].accountId.trim() == accountId.trim())
                                }.forEach { index ->
                                    val previousSeat = seats[index]
                                    seats[index] = NativeRoomSeat(
                                        number = previousSeat.number,
                                        locked = previousSeat.locked
                                    )
                                }
                                seats[targetIndex] = seats[targetIndex].copy(
                                    occupied = true, userName = displayName, userImage = displayImage,
                                    accountId = accountId, muted = tappedSeat.muted, locked = false
                                )
                                saveLastRoomSeat(seats[targetIndex])
                                roomSocketRef.value?.emit(
                                    "room_seat_action",
                                    JSONObject().put("roomId", roomId).put("userId", accountId)
                                        .put("action", "take").put("seatNumber", tappedSeat.number).put("user", user)
                                )
                            }
                            showSeatSheet = false
                            selectedSeat = 0
                        } else {
                            showSeatSheet = false
                            selectedSeat = 0
                        }
                    }
                    // SEAT LAYOUT WITH REDUCED TOP PADDING TO SHIFT UP (5% ouper shift kiya gaya hai)
                    val topPadding = when (roomMicMode) { 5 -> 20.dp; 10 -> 25.dp; 15 -> 27.dp; else -> 25.dp }
                    Column(Modifier.fillMaxWidth().padding(horizontal=10.dp).padding(top=topPadding, bottom=8.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                        val micSize = when (roomMicMode) { 15 -> 57.dp; 5 -> 68.dp; else -> 66.dp } // 5-mic seats 68dp; 15-mic seats 57dp
                        
                        if (roomMicMode == 5) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                seats.take(1).forEach { seat -> NativeSeat(seat, roomOwner.accountId.ifBlank{roomOwner.id}, roomAdminIds = seatAdminIds, isSpeaking = seat.occupied && (seat.accountId in activeMusicSpeakerIds || (!seat.muted && !seat.selfMuted && (seat.accountId in activeVoiceSpeakerIds || (seat.accountId == accountId && localVoiceSpeaking))) || (seat.accountId == accountId && isMusicPlaying)), seatSize = micSize, onBoundsChanged = { id, center -> luckySeatCenters[id] = center }) { handleSeatTap(seat) } }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                seats.drop(1).take(4).forEach { seat -> NativeSeat(seat, roomOwner.accountId.ifBlank{roomOwner.id}, roomAdminIds = seatAdminIds, isSpeaking = seat.occupied && (seat.accountId in activeMusicSpeakerIds || (!seat.muted && !seat.selfMuted && (seat.accountId in activeVoiceSpeakerIds || (seat.accountId == accountId && localVoiceSpeaking))) || (seat.accountId == accountId && isMusicPlaying)), seatSize = micSize, onBoundsChanged = { id, center -> luckySeatCenters[id] = center }) { handleSeatTap(seat) } }
                            }
                        } else {
                            val rowSizes = when (roomMicMode) {
                                10 -> listOf(2, 4, 4)
                                15 -> listOf(5, 5, 5) // 15 mic mode: Total 3 rows, har mein 5 seats
                                else -> listOf(1, 4, 4, 4)
                            }
                            var seatOffset = 0
                            rowSizes.forEach { rowSize ->
                                val rowSeats = seats.drop(seatOffset).take(rowSize)
                                seatOffset += rowSize
                                val arrangement = if (rowSize == 1) Arrangement.Center else Arrangement.SpaceBetween
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = arrangement) {
                                    if (roomMicMode == 10 && rowSize == 2) {
                                        Spacer(modifier = Modifier.width(micSize)) 
                                        rowSeats.forEach { seat -> NativeSeat(seat, roomOwner.accountId.ifBlank{roomOwner.id}, roomAdminIds = seatAdminIds, isSpeaking = seat.occupied && (seat.accountId in activeMusicSpeakerIds || (!seat.muted && !seat.selfMuted && (seat.accountId in activeVoiceSpeakerIds || (seat.accountId == accountId && localVoiceSpeaking))) || (seat.accountId == accountId && isMusicPlaying)), seatSize = micSize, onBoundsChanged = { id, center -> luckySeatCenters[id] = center }) { handleSeatTap(seat) } }
                                        Spacer(modifier = Modifier.width(micSize))
                                    } else {
                                        rowSeats.forEach { seat -> NativeSeat(seat, roomOwner.accountId.ifBlank{roomOwner.id}, roomAdminIds = seatAdminIds, isSpeaking = seat.occupied && (seat.accountId in activeMusicSpeakerIds || (!seat.muted && !seat.selfMuted && (seat.accountId in activeVoiceSpeakerIds || (seat.accountId == accountId && localVoiceSpeaking))) || (seat.accountId == accountId && isMusicPlaying)), seatSize = micSize, onBoundsChanged = { id, center -> luckySeatCenters[id] = center }) { handleSeatTap(seat) } }
                                    }
                                }
                            }
                        }
                    }
                }
                

                // Chat page is rendered once at the root so seat-mode height changes
                // cannot resize or clip its scrolling region.

            }
            // --- END TOP SECTION ---

            
            // --- BOTTOM SECTION (MESSAGES + INPUT/FOOTER, WITH IME PADDING) ---
            Column(Modifier.fillMaxWidth().weight(1f).imePadding()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    
                    if (!showChat) {
                        RoomChatMessages(
                            state = chatListState,
                            messages = messages,
                            kickNotices = kickNotices,
                            showOfficialAnnouncement = showOfficialAnnouncement,
                            clearedBy = clearedBy,
                            announcement = announcement,
                            showRoomSettingsAnnouncementInChat = showRoomSettingsAnnouncementInChat,
                            roomOwnerId = roomOwner.accountId.ifBlank { roomOwner.id },
                            roomAdminIds = roomAdminIds,
                            isCovered = isCovered,
                            onSelectMessage = { message ->
                                // If the chat sender is currently seated, open the exact
                                // same RoomProfile path as tapping that seat's avatar.
                                // This also keeps seat mute/moderation actions identical.
                                val senderId = message.senderAccountId.trim()
                                val matchingSeat = seats.firstOrNull {
                                    it.occupied && senderId.isNotBlank() &&
                                        it.accountId.trim().equals(senderId, ignoreCase = true)
                                } ?: if (senderId.isBlank()) {
                                    seats.singleOrNull {
                                        it.occupied && it.userName.trim().equals(message.sender.trim(), ignoreCase = true)
                                    }
                                } else null
                                if (matchingSeat != null) {
                                    selectedChatProfile = null
                                    selectedSeat = matchingSeat.number
                                    showSeatSheet = false
                                } else {
                                    selectedChatProfile = message
                                }
                            },
                            onSelectMention = { mention -> selectedChatProfile = NativeRoomMessage("mention-profile-${mention.accountId}", "", mention.name, "", mention.accountId) },
                            onCopyMessage = { text ->
                                clipboard.setText(AnnotatedString(text))
                                roomToastText = "Copy to clipboard"
                            }
                        )
                    }
                }
                
                if(showChat) {
                    Row(
                        Modifier.fillMaxWidth()
                            .background(Color.White)
                            .navigationBarsPadding()
                            .padding(horizontal=16.dp, vertical=12.dp),
                        verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(
                            onClick={roomImagePickerLauncher.launch("image/*")},
                            modifier=Modifier.size(28.dp)
                        ) {
                            Image(
                                painterResource(R.drawable.ic_hurry_chat_image),
                                contentDescription="Image",
                                modifier=Modifier.size(26.dp)
                            )
                        }
                        Row(
                            Modifier.weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFFF3F4F6))
                                .padding(start=16.dp, end=6.dp),
                            verticalAlignment=Alignment.CenterVertically
                        ) {
                            androidx.compose.foundation.text.BasicTextField(
                                value=inputValue,
                                onValueChange={ inputValue=it },
                                singleLine=true,
                                keyboardOptions=KeyboardOptions(
                                    capitalization=KeyboardCapitalization.None,
                                    keyboardType=KeyboardType.Text,
                                    autoCorrect=false
                                ),
                                textStyle=androidx.compose.ui.text.TextStyle(color=Color.Black,fontSize=15.sp),
                                cursorBrush=SolidColor(Color(0xFF3B82F6)),
                                modifier=Modifier.weight(1f).fillMaxHeight().focusRequester(chatFocusRequester),
                                decorationBox={innerTextField ->
                                    Box(Modifier.fillMaxSize(), contentAlignment=Alignment.CenterStart) {
                                        if(input.isEmpty()) Text("Type a message...",color=Color(0xFF8A8F98),fontSize=15.sp)
                                        innerTextField()
                                    }
                                }
                            )
                            val isRoomInputBlank = input.isBlank()
                            Box(
                                Modifier.size(36.dp)
                                    .clip(CircleShape)
                                    .background(if(isRoomInputBlank) Color(0xFF9CA3AF) else Color(0xFF3B82F6))
                                    .clickable(enabled=!isRoomInputBlank) {
                                        if (publicMsgOff && !canSendRoomPublicMessage) {
                                            showPublicMessageClosedToast = true
                                        } else {
                                        val text=input.trim()
                                        val createdAt=System.currentTimeMillis()
                                        val messageId="$accountId-$createdAt"
                                        val mentions=pendingMentions.filter { text.contains("@${it.name}") }
                                        val liveOwnLevel = backendRoomUsers.firstOrNull { it.accountId == accountId }?.level ?: 0
                                        val cachedOwnLevel = roomAuthPrefs.getInt("level", 0)
                                        val outgoingLevel = maxOf(liveOwnLevel, cachedOwnLevel, canonicalOwnLevel.get()).coerceIn(1, 100)
                                        val outgoing=NativeRoomMessage(messageId,text,roomDisplayName,roomDisplayImage,accountId,createdAt,"message",mentions,senderLevel = outgoingLevel)
                                        messages.add(outgoing)
                                        val mentionsJson=JSONArray().apply { mentions.forEach { put(JSONObject().put("accountId",it.accountId).put("name",it.name)) } }
                                        roomSocketRef.value?.takeIf{it.connected()}?.emit(
                                            "room_message",
                                            JSONObject().put("id",messageId).put("roomId",roomId).put("senderId",accountId)
                                                .put("senderAccountId",accountId).put("senderName",roomDisplayName)
                                                .put("senderAvatar",roomDisplayImage).put("senderImage",roomDisplayImage)
                                                .put("text",text).put("senderLevel",outgoingLevel).put("mentions",mentionsJson).put("type","message").put("createdAt",createdAt)
                                        )
                                        inputValue=TextFieldValue("")
                                        pendingMentions=emptyList()
                                        }
                                    },
                                contentAlignment=Alignment.Center
                            ) {
                                Icon(Icons.Default.Send,null,tint=Color.White,modifier=Modifier.size(18.dp).padding(start=2.dp))
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=8.dp, vertical=6.dp).height(44.dp),verticalAlignment=Alignment.CenterVertically){
                        Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp)){
                            RoomFooterButton(onClick={showChat=true},description="Say Hi Chat",icon=R.drawable.ic_hurry_chat)
                            val selfSeatIndex=seats.indexOfFirst{it.occupied && it.accountId==accountId}
                            if(selfSeatIndex>=0) {
                                val seat = seats[selfSeatIndex]
                                Box(Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha=.30f)).clickable(enabled = !seat.muted){ val nextMuted = !seat.selfMuted; seats[selfSeatIndex]=seat.copy(selfMuted=nextMuted); roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject().put("roomId", roomId).put("userId", accountId).put("action", "self_mute").put("seatNumber", seat.number).put("isMuted", nextMuted)) },contentAlignment=Alignment.Center) {
                                    Icon(imageVector = if (seat.muted || seat.selfMuted) Icons.Default.MicOff else Icons.Default.Mic,contentDescription = "Microphone",tint = if (seat.muted) Color.LightGray else Color.White,modifier = Modifier.size(28.dp))
                                }
                            }
                            if(selfSeatIndex>=0) RoomFooterButton(onClick={showEmoji=true},description="Emoji",icon=R.drawable.ic_hurry_emoji)
                        }
                        AsyncImage(
                            model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_0000000019c4821180028eebae10dbfc.png",
                            contentDescription="Gift",
                            modifier=Modifier.size(56.dp).onGloballyPositioned { coordinates ->
                                if (coordinates.isAttached) {
                                    luckyGiftOrigin = coordinates.positionInRoot() + Offset(coordinates.size.width / 2f, coordinates.size.height / 2f)
                                }
                            }.clickable{showGift=true}.scale(1.1f), 
                            contentScale=ContentScale.Fit
                        )
                        Row(Modifier.weight(1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp,Alignment.End)){
                            RoomFooterButton(onClick={showMessageSheet=true},description="Message Box Menu",icon=R.drawable.ic_hurry_mail,hasUnread=roomHasUnreadMessages)
                            RoomFooterButton(onClick={showMenu=true},description="Apps Menu",icon=R.drawable.ic_hurry_apps)
                        }
                    }
                }
            }
        }
        }

        // Full-page Black/50 chat layer. It is independent of the seat layout:
        // arrow stays at the top, messages use all space down to the composer,
        // and the transparent reserved composer slot leaves the original input
        // row (48dp field + original padding/width) completely untouched.
        if (showChat) {
            Column(
                Modifier.fillMaxSize().imePadding().zIndex(50f)
            ) {
                Column(
                    Modifier.weight(1f).fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.50f))
                        .clickable { showChat = false; keyboardController?.hide() }
                ) {
                    Box(Modifier.fillMaxWidth().height(80.dp)) {
                        IconButton(
                            onClick = { showChat = false; keyboardController?.hide() },
                            modifier = Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 12.dp).size(36.dp)
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "Close room chat",
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        RoomChatMessages(
                            state = chatListState,
                            messages = messages,
                            kickNotices = kickNotices,
                            showOfficialAnnouncement = showOfficialAnnouncement,
                            clearedBy = clearedBy,
                            announcement = announcement,
                            showRoomSettingsAnnouncementInChat = showRoomSettingsAnnouncementInChat,
                            roomOwnerId = roomOwner.accountId.ifBlank { roomOwner.id },
                            roomAdminIds = roomAdminIds,
                            isCovered = isCovered,
                            onSelectMessage = { message ->
                                // If the chat sender is currently seated, open the exact
                                // same RoomProfile path as tapping that seat's avatar.
                                // This also keeps seat mute/moderation actions identical.
                                val senderId = message.senderAccountId.trim()
                                val matchingSeat = seats.firstOrNull {
                                    it.occupied && senderId.isNotBlank() &&
                                        it.accountId.trim().equals(senderId, ignoreCase = true)
                                } ?: if (senderId.isBlank()) {
                                    seats.singleOrNull {
                                        it.occupied && it.userName.trim().equals(message.sender.trim(), ignoreCase = true)
                                    }
                                } else null
                                if (matchingSeat != null) {
                                    selectedChatProfile = null
                                    selectedSeat = matchingSeat.number
                                    showSeatSheet = false
                                } else {
                                    selectedChatProfile = message
                                }
                            },
                            onSelectMention = { mention -> selectedChatProfile = NativeRoomMessage("mention-profile-${mention.accountId}", "", mention.name, "", mention.accountId) },
                            onCopyMessage = { text ->
                                clipboard.setText(AnnotatedString(text))
                                roomToastText = "Copy to clipboard"
                            }
                        )
                    }
                }
                // Keep the room chat composer above the black/50 chat layer.
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding()
                        .background(Color.White)
                        .padding(horizontal=16.dp, vertical=12.dp)
                        .zIndex(51f),
                    verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.spacedBy(10.dp)
                ) {
                    IconButton(onClick={roomImagePickerLauncher.launch("image/*")}, modifier=Modifier.size(28.dp)) {
                        Image(painterResource(R.drawable.ic_hurry_chat_image), contentDescription="Image", modifier=Modifier.size(26.dp))
                    }
                    Row(
                        Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFFF3F4F6)).padding(start=16.dp, end=6.dp),
                        verticalAlignment=Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.text.BasicTextField(
                            value=inputValue,
                                onValueChange={ inputValue=it },
                            singleLine=true,
                            keyboardOptions=KeyboardOptions(
                                capitalization=KeyboardCapitalization.None,
                                    keyboardType=KeyboardType.Text,
                                    autoCorrect=false
                            ),
                            textStyle=androidx.compose.ui.text.TextStyle(color=Color.Black,fontSize=15.sp),
                            cursorBrush=SolidColor(Color(0xFF3B82F6)),
                            modifier=Modifier.weight(1f).fillMaxHeight().focusRequester(chatFocusRequester),
                            decorationBox={innerTextField ->
                                Box(Modifier.fillMaxSize(), contentAlignment=Alignment.CenterStart) {
                                    if(input.isEmpty()) Text("Type a message...",color=Color(0xFF8A8F98),fontSize=15.sp)
                                    innerTextField()
                                }
                            }
                        )
                        val isRoomInputBlank = input.isBlank()
                        Box(
                            Modifier.size(36.dp).clip(CircleShape)
                                .background(if(isRoomInputBlank) Color(0xFF9CA3AF) else Color(0xFF3B82F6))
                                .clickable(enabled=!isRoomInputBlank) {
                                    if (publicMsgOff && !canSendRoomPublicMessage) {
                                        showPublicMessageClosedToast = true
                                    } else {
                                        val text=input.trim()
                                        val createdAt=System.currentTimeMillis()
                                        val messageId="$accountId-$createdAt"
                                        val mentions=pendingMentions.filter { text.contains("@${it.name}") }
                                        val liveOwnLevel = backendRoomUsers.firstOrNull { it.accountId == accountId }?.level ?: 0
                                         val cachedOwnLevel = appContext.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE).getInt("level", 0)
                                         val outgoingLevel = maxOf(liveOwnLevel, cachedOwnLevel).coerceIn(0, 100)
                                         val outgoing=NativeRoomMessage(messageId,text,roomDisplayName,roomDisplayImage,accountId,createdAt,"message",mentions,senderLevel = outgoingLevel)
                                        messages.add(outgoing)
                                        val mentionsJson=JSONArray().apply { mentions.forEach { put(JSONObject().put("accountId",it.accountId).put("name",it.name)) } }
                                        roomSocketRef.value?.takeIf{it.connected()}?.emit(
                                            "room_message",
                                            JSONObject().put("id",messageId).put("roomId",roomId).put("senderId",accountId)
                                                .put("senderAccountId",accountId).put("senderName",roomDisplayName)
                                                .put("senderAvatar",roomDisplayImage).put("senderImage",roomDisplayImage)
                                                .put("text",text).put("senderLevel",outgoingLevel).put("mentions",mentionsJson).put("type","message").put("createdAt",createdAt)
                                        )
                                        inputValue=TextFieldValue("")
                                        pendingMentions=emptyList()
                                    }
                                },
                            contentAlignment=Alignment.Center
                        ) {
                            Icon(Icons.Default.Send,null,tint=Color.White,modifier=Modifier.size(18.dp).padding(start=2.dp))
                        }
                    }
                }
            }
        }

        val sideBannerImages = listOf(
            "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261018_165235.png",
            "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000497081f68f7c30b0cc950eed.png"
        )
        val sideBannerListState = androidx.compose.foundation.lazy.rememberLazyListState()
        // BOTTOM RIGHT CORNER (Task Image Reverted back here)
        Column(modifier=Modifier.align(Alignment.BottomEnd).padding(end=10.dp, bottom=68.dp).heightIn(max=380.dp).verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(1.dp)) {
            // Lucky Bag sits in its own row immediately BEFORE the room banner.
            if (showFloatingLuckyBag) {
                Row(
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .clickable {
                            // A previous claim on this device reopens the same confirmation card.
                            luckyBagClaimError = null
                            val savedClaim = appContext.getSharedPreferences("lucky_bag_claims", android.content.Context.MODE_PRIVATE)
                                .getLong("claim_" + luckyBagId + "_" + canonicalWalletUserId, 0L)
                            if (savedClaim > 0L) {
                                luckyBagClaimAmount = savedClaim
                                showLuckyBagClaimedCard = true
                            } else {
                                showLuckyBagCenterReveal = true
                            }
                            showFloatingLuckyBag = false
                        },
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.width(56.dp).height(62.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        AsyncImage(
                            model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261021_170707.png",
                            contentDescription = "Lucky Bag Sent",
                            modifier = Modifier.size(54.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithCache {
                                    val edgeFade = Brush.horizontalGradient(
                                        0f to Color.Transparent, 0.12f to Color.White,
                                        0.88f to Color.White, 1f to Color.Transparent
                                    )
                                    onDrawWithContent { drawContent(); drawRect(edgeFade, blendMode = BlendMode.DstIn) }
                                },
                            contentScale = ContentScale.Fit
                        )
                        Text(
                            text = "%d:%02d".format(luckyBagSecondsLeft / 60, luckyBagSecondsLeft % 60),
                            color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1
                        )
                    }
                }
            }

            // Minimized PK stays composed so its timer, votes and scores continue.
            if (pkBattleMinimized) {
                AsyncImage(
                    model = coil3.request.ImageRequest.Builder(appContext)
                        .data("https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261126_214316.png")
                        .memoryCacheKey("zyora_pk_room_icon")
                        .diskCacheKey("zyora_pk_room_icon")
                        .build(),
                    contentDescription = "Resume PK Battle",
                    modifier = Modifier.padding(bottom = 2.dp).size(42.dp).clickable {
                        pkBattleMinimized = false
                        showPkPage = true
                    },
                    contentScale = ContentScale.Fit
                )
            }
            // Minimized Wild Party stays composed and keeps its live round/state.
            // Tapping its logo resumes the exact same running game without reloading.
            if (wildPartyMinimized) {
                AsyncImage(
                    model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_000000009d808211b8ffb7c2183b4ef5.png",
                    contentDescription = "Resume Wild Party",
                    modifier = Modifier.padding(bottom = 2.dp).size(48.dp).clickable {
                        wildPartyMinimized = false
                        showWildParty = true
                    },
                    contentScale = ContentScale.Fit
                )
            }
            // Keep Dragon Battle composed while minimized so its live round resumes in place.
            if (dragonBattleMinimized) {
                AsyncImage(
                    model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261121_020906.png",
                    contentDescription = "Resume Dragon Battle",
                    modifier = Modifier.padding(bottom = 4.dp).size(54.dp).clickable {
                        dragonBattleMinimized = false
                        showDragonBattle = true
                    },
                    contentScale = ContentScale.Fit
                )
            }
            if (lucky777Minimized) {
                AsyncImage(
                    model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261127_231318.png",
                    contentDescription = "Resume Lucky 777",
                    modifier = Modifier.padding(bottom = 2.dp).size(48.dp).clickable {
                        lucky777Minimized = false
                        showLucky777 = true
                    },
                    contentScale = ContentScale.Fit
                )
            }

            // Lucky 777 shortcut stays directly before the room banner while minimized.
            Column(horizontalAlignment=Alignment.CenterHorizontally, modifier = Modifier.offset(y = 9.dp)) {
                androidx.compose.foundation.lazy.LazyRow(
                    state = sideBannerListState,
                    modifier = Modifier.size(52.dp, 62.dp).clip(RoundedCornerShape(8.dp)),
                    flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(
                        lazyListState = sideBannerListState
                    )
                ) {
                    items(sideBannerImages) { image ->
                        val page = sideBannerImages.indexOf(image)
                        AsyncImage(
                            model = image,
                            contentDescription = "Room side banner",
                            modifier = Modifier.size(52.dp, 62.dp).clickable(
                                indication = null,
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                            ) {
                                when (page) {
                                    0 -> onRoomSupport()
                                    1 -> onOpenEventCarnival()
                                }
                            },
                            contentScale = ContentScale.Crop
                        )
                    }
                }
                Row(horizontalArrangement=Arrangement.spacedBy(2.dp), verticalAlignment=Alignment.CenterVertically, modifier=Modifier.padding(top=2.dp)) {
                    repeat(sideBannerImages.size) { i ->
                        val isActive = sideBannerListState.firstVisibleItemIndex == i
                        Box(Modifier.size(if (isActive) 6.dp else 4.dp).clip(CircleShape).background(if (isActive) Color.White else Color.White.copy(alpha=.4f)))
                    }
                }
            }
            // Task Image reverted back to bottom right above games
            if (accountId == roomOwnerAccountId) {
                TransparentGreenImage(url="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG-20260902-WA0066.jpg",modifier=Modifier.offset(y = 12.dp).padding(top=1.dp).size(52.dp).clickable { showRoomTask=true })
            }
            AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_000000002a8c81fab8232bebeeeb45cc.png",contentDescription="Games",modifier=Modifier.size(50.dp).clickable { showGames=true },contentScale=ContentScale.Fit)
        }
        
        RoomPageBlock {
Column(Modifier.align(Alignment.BottomStart).padding(bottom=LocalConfiguration.current.screenHeightDp.dp*0.33f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            entryToasts.toList().forEach { toast ->
                key(toast.id) {
                    val visibleState = remember { androidx.compose.animation.core.MutableTransitionState(false).apply { targetState = true } }
                    AnimatedVisibility(
                        visibleState = visibleState, 
                        enter=slideInHorizontally(initialOffsetX={ _ -> screenWidthPx }, animationSpec = tween(durationMillis = 800, easing = LinearOutSlowInEasing)) + fadeIn(animationSpec = tween(800))
                    ) {
                        // Blue banner - thoda transparent mix aur full username dikhane ke liye weight(1f) add kiya hai
                        Row(Modifier.fillMaxWidth(0.80f).clip(RoundedCornerShape(topStart=50.dp,bottomStart=50.dp,topEnd=0.dp,bottomEnd=0.dp)).background(Brush.horizontalGradient(listOf(Color(0xCC2563EB),Color(0x802563EB),Color.Transparent))).padding(start=10.dp,end=10.dp,top=2.dp,bottom=2.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            FallbackAsyncImage(model=toast.image,contentDescription=toast.name,modifier=Modifier.size(24.dp).clip(CircleShape),contentScale=ContentScale.Crop)
                            Text(toast.name,color=Color.White,fontSize=13.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold,maxLines=1,modifier=Modifier.weight(1f, fill=false))
                            Text("Enter the Room",color=Color.White,fontSize=12.sp,fontWeight=FontWeight.Bold,maxLines=1)
                        }}
                }
            }
        }
        }

        RoomPageBlock {
            if (roomVehiclePreview.isNotBlank()) {
                // Keep the Room playback presentation identical to the Store full-screen
                // Vehicle preview: same full width, vertical alignment, fades and V1 keying.
                val previewItemId = roomVehiclePreviewItemId
                val alignBottom = previewItemId == "v9" || previewItemId == "v7" || previewItemId == "v2" || previewItemId == "v10"
                val topFade = when (previewItemId) {
                    "v10" -> 0.05f
                    "v9", "v7", "v6" -> 0.15f
                    else -> 0.10f
                }
                val bottomFade = when (previewItemId) {
                    "v10" -> 0.05f
                    "v2", "v4", "v6" -> 0.15f
                    "v9", "v7" -> 0.0f
                    else -> 0.10f
                }
                StoreVideoPreview(
                    url = roomVehiclePreview,
                    modifier = Modifier
                        .align(if (alignBottom) Alignment.BottomCenter else Alignment.Center)
                        .zIndex(50f)
                        .fillMaxWidth()
                        .wrapContentHeight(),
                    pause = false,
                    topFade = topFade,
                    bottomFade = bottomFade,
                    removeGreenScreen = previewItemId == "v1",
                    mute = false,
                    loop = false,
                    // Room-entry effects should start streaming immediately. Downloading
                    // every queued vehicle video to permanent app storage delayed playback
                    // and accumulated unbounded store-video cache files on repeated entries.
                    cacheVideo = false,
                    onComplete = {
                        if (pendingRoomVehicleEntries.isNotEmpty()) {
                            val nextEntry = pendingRoomVehicleEntries.removeAt(0)
                            roomVehiclePreview = nextEntry.first
                            roomVehiclePreviewItemId = nextEntry.second
                        } else {
                            roomVehiclePreview = ""
                            roomVehiclePreviewItemId = ""
                        }
                    }
                )
            }
        }

        RoomPageBlock {
if (musicControllerVisible && miniMusicTrack != null && !musicControllerMinimized && !MusicPlaybackState.isMusicPageOpen) {
            val track = miniMusicTrack!!
            Box(
                Modifier.align(Alignment.BottomCenter)
                    .zIndex(10f)
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 60.dp)
                    .fillMaxWidth()
                    .height(160.dp)
                    .onGloballyPositioned { coordinates ->
                        if (coordinates.isAttached) musicControllerBounds = coordinates.boundsInRoot()
                    }
                    // Transform the entire card layer, including its black surface and rounded clip.
                    .graphicsLayer { translationY = musicCardDragOffset.value }
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = {
                                val shouldMinimize = musicCardDragOffset.value > 90.dp.toPx()
                                musicDragScope.launch {
                                    if (shouldMinimize) {
                                        musicCardDragOffset.animateTo(
                                            targetValue = size.height.toFloat(),
                                            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                                        )
                                        musicControllerMinimized = true
                                        musicCardDragOffset.snapTo(0f)
                                    } else {
                                        musicCardDragOffset.animateTo(
                                            targetValue = 0f,
                                            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                }
                            },
                            onDragCancel = {
                                musicDragScope.launch {
                                    musicCardDragOffset.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                                    )
                                }
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                musicDragScope.launch { musicCardDragOffset.snapTo((musicCardDragOffset.value + dragAmount.y).coerceIn(0f, size.height.toFloat())) }
                            }
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Column(Modifier.fillMaxSize()) {
                    if (showMusicVolumeView) {
                        Box(Modifier.fillMaxWidth().height(30.dp), contentAlignment = Alignment.Center) {
                            IconButton(onClick = { showMusicVolumeView = false }, modifier = Modifier.align(Alignment.CenterStart).size(30.dp)) {
                                Icon(Icons.Default.ArrowBack, "Back", tint = Color.White, modifier = Modifier.size(18.dp))
                            }
                            Text("Volume", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Normal)
                        }
                        Spacer(Modifier.height(28.dp))
                        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.VolumeMute, "Open music page", tint = Color.White,
                                modifier = Modifier.size(21.dp).clickable {
                                    showMusicVolumeView = false
                                    musicControllerMinimized = true
                                    MusicPlaybackState.isMusicPageOpen = true
                                })
                            Spacer(Modifier.width(12.dp))
                            ThickBar(progress = musicVolume, height = 6.dp, activeColor = Color.White,
                                inactiveColor = Color.White.copy(alpha = 0.42f), modifier = Modifier.weight(1f),
                                onProgressChange = { value ->
                                    musicVolume = value
                                    runCatching { appContext.startService(Intent(appContext, RoomMusicService::class.java)
                                        .setAction(RoomMusicService.ACTION_VOLUME).putExtra(RoomMusicService.EXTRA_VOLUME, value)) }
                                })
                            Spacer(Modifier.width(12.dp))
                            Icon(Icons.Default.VolumeUp, "Volume up", tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.height(28.dp))
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { musicClose() }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.PowerSettingsNew, "Stop music", tint = Color.White, modifier = Modifier.size(25.dp))
                            }
                            IconButton(onClick = { musicControllerMinimized = true }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.CloseFullscreen, "Minimize", tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(track.name, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Normal, maxLines = 1,
                            overflow = TextOverflow.Clip, modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE))
                        Spacer(Modifier.height(5.dp))
                        val progressFraction = if (musicDuration > 0f) (musicCurrentTime / musicDuration).coerceIn(0f, 1f) else 0f
                        ThickBar(progress = progressFraction, height = 5.dp, activeColor = Color.White,
                            inactiveColor = Color.White.copy(alpha = 0.48f), modifier = Modifier.fillMaxWidth(),
                            onProgressChange = { value ->
                                if (musicDuration > 0f) {
                                    musicCurrentTime = value * musicDuration
                                    runCatching { appContext.startService(Intent(appContext, RoomMusicService::class.java)
                                        .setAction(RoomMusicService.ACTION_SEEK)
                                        .putExtra(RoomMusicService.EXTRA_POSITION_MS, (musicCurrentTime * 1000f).toInt())) }
                                }
                            })
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(formatMusicTime(musicCurrentTime), color = Color.White.copy(alpha = .7f), fontSize = 9.sp, fontWeight = FontWeight.Normal)
                            Text(formatMusicTime(musicDuration), color = Color.White.copy(alpha = .7f), fontSize = 9.sp, fontWeight = FontWeight.Normal)
                        }
                        Spacer(Modifier.height(5.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.VolumeUp, "Volume", tint = Color.White, modifier = Modifier.size(21.dp))
                            ThickBar(
                                progress = musicVolume,
                                height = 8.dp,
                                activeColor = Color(0xFF3B82F6),
                                inactiveColor = Color.White.copy(alpha = 0.20f),
                                modifier = Modifier.weight(1f),
                                onProgressChange = { value ->
                                    musicVolume = value
                                    runCatching {
                                        appContext.startService(Intent(appContext, RoomMusicService::class.java)
                                            .setAction(RoomMusicService.ACTION_VOLUME)
                                            .putExtra(RoomMusicService.EXTRA_VOLUME, value))
                                    }
                                }
                            )
                            Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White).clickable { musicPlayPause() }, contentAlignment = Alignment.Center) {
                                Icon(if (isMusicPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    if (isMusicPlaying) "Pause" else "Play", tint = Color(0xFF202938), modifier = Modifier.size(25.dp))
                            }
                            IconButton(onClick = { musicNext() }, modifier = Modifier.size(34.dp)) {
                                Icon(Icons.Default.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(27.dp))
                            }
                            Box(
                                Modifier.size(30.dp).clickable { musicReplayOne() },
                                contentAlignment = Alignment.Center
                            ) {
                                // Show the plain repeat icon until enabled; show Repeat One only after tapping.
                                Icon(
                                    if (repeatOneEnabled) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                    contentDescription = if (repeatOneEnabled) "Repeat current song" else "Repeat",
                                    tint = Color.White,
                                    modifier = Modifier.size(25.dp)
                                )
                            }
                            Icon(Icons.Default.QueueMusic, "Open Music page", tint = Color.White,
                                modifier = Modifier.size(25.dp).clickable {
                                    // Open the song list from the controller queue icon.
                                    musicControllerMinimized = true
                                    openMusicPageFromController = true
                                    showMenu = true
                                })
                        }
                    }
                }
            }
        }
        }
        @Composable
        fun RoomPageMenusAndInfo() {
        if(showExitMenu) RoomExitMenu(
            onKeep={showExitMenu=false;onKeepRoom(roomName,roomImage,roomId)},
            onExit={showExitMenu=false;stopMusicForRoomExit();onClose()},
            onDismiss={showExitMenu=false}
        )
        if(showMenu) Fourgride(
            roomId = roomId,
            openMusicPageRequest = openMusicPageFromController,
            onClose={showMenu=false},
            onOpenPk={ showMenu = false; showPkPage = true },
            onClearChat={
                messages.clear()
                kickNotices.clear()
                showRoomSettingsAnnouncementInChat = false
                appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).edit().putBoolean("announcement_chat_visible_$roomId", false).apply()
                roomToastText = "Public message are cleared"
                showOfficialAnnouncement = false
                // Keep the Room Settings announcement; this action only clears chat messages.
                val clearerName = roomDisplayName.ifBlank { "User" }
                clearedBy = clearerName
                roomSocketRef.value?.emitRoomAction("room_clear_chat",JSONObject().put("roomId",roomId).put("userId",accountId).put("userName",clearerName).put("timestamp",System.currentTimeMillis()))
                showMenu=false
            },
            publicMsgOff=publicMsgOff,
            isRoomOwner=isRoomOwner || currentUserSeatIds.any { it in roomAdminIds },
            onTogglePublicMsg={
                if (isRoomOwner || currentUserSeatIds.any { it in roomAdminIds }) {
                    // Add the system row locally immediately. The settings socket echo
                    // arrives after publicMsgOff has changed and must not be relied on
                    // to create the row for the user who performed the toggle.
                    publicMsgOff = !publicMsgOff
                    val changedAt = System.currentTimeMillis()
                    val noticeId = "public-message-setting-$roomId-$changedAt-$publicMsgOff"
                    messages.add(
                        NativeRoomMessage(
                            id = noticeId,
                            text = if (publicMsgOff) "Public Message OFF" else "Public Message ON",
                            sender = "System",
                            senderImage = "",
                            senderAccountId = roomId,
                            timestamp = changedAt,
                            type = "pk_system"
                        )
                    )
                    roomSocketRef.value?.takeIf { it.connected() }?.emitRoomAction("room_settings_update", JSONObject()
                        .put("roomId", roomId).put("userId", accountId).put("publicMsgOff", publicMsgOff))
                }
            },
            speaker=speaker,
            onToggleSpeaker={
                speaker = !speaker
                roomEffectsPrefs.edit().putBoolean(speakerPrefKey, speaker).apply()
            },
            entryEffect=entryEffectEnabled,
            giftEffect=giftEffectEnabled,
            onToggleEntryEffect={
                entryEffectEnabled = !entryEffectEnabled
                roomEffectsPrefs.edit().putBoolean(entryEffectPrefKey, entryEffectEnabled).apply()
            },
            onToggleGiftEffect={
                giftEffectEnabled = !giftEffectEnabled
                roomEffectsPrefs.edit().putBoolean(giftEffectPrefKey, giftEffectEnabled).apply()
            },
            onMusicPlaylistChanged={ tracks ->
                musicPlaylist = tracks
                MusicPlaybackState.playlist = tracks
                val selectedUri = miniMusicTrack?.url ?: MusicPlaybackState.currentPlayingUri
                val selectedIndex = tracks.indexOfFirst { it.url == selectedUri }
                if (selectedIndex >= 0) currentTrackIndex = selectedIndex
            },
            onMusicPlay={ track ->
                musicControllerVisible = true
                miniMusicTrack = track
                persistLastRoomTrack(track)
                MusicPlaybackState.wasPlayedOnMusicPage = true
                MusicPlaybackState.musicPageBackPressed = false
                if (musicPlaylist.none { it.url == track.url }) musicPlaylist = listOf(track)
                currentTrackIndex = musicPlaylist.indexOfFirst { it.url == track.url }.coerceAtLeast(0)
                musicCurrentTime = 0f
                musicDuration = if (track.duration > 0) track.duration / 1000f else 180f
                isMusicPlaying = true
                MusicPlaybackState.currentPlayingUri = track.url
                MusicPlaybackState.currentTrack = track
                MusicPlaybackState.isPlaying = true
                musicControllerMinimized = false
            },
            onMusicPlaybackChanged={ track, playing ->
                miniMusicTrack = track
                persistLastRoomTrack(track)
                isMusicPlaying = playing
                MusicPlaybackState.currentPlayingUri = track.url
                MusicPlaybackState.currentTrack = track
                MusicPlaybackState.isPlaying = playing
            },
            onMusicMinimize={ track ->
                openMusicPageFromController = false
                musicControllerVisible = track != null
                if (track != null) {
                    miniMusicTrack = track
                    persistLastRoomTrack(track)
                    MusicPlaybackState.musicPageBackPressed = MusicPlaybackState.wasPlayedOnMusicPage && MusicPlaybackState.isPlaying
                    MusicPlaybackState.isMusicPageOpen = false
                    musicControllerMinimized = false
                } else {
                    MusicPlaybackState.musicPageBackPressed = false
                    musicControllerMinimized = false
                }
                showMenu = false
            },
            onOpenStore={ view ->
                if (view.equals("bag", true)) showBag = true
                showMenu = false
            },
            luckyBagSenderId = canonicalWalletUserId,
            luckyBagSenderName = roomDisplayName.ifBlank { "User" },
            luckyBagSenderImage = roomDisplayImage,
            luckyBagRoomId = roomId,
            luckyBagRoomName = roomName,
            onLuckyBagSent={ name, image, amount, recipients, bagId, expiresAt ->
                luckyBagSenderName = name
                luckyBagSenderImage = image
                luckyBagId = bagId
                luckyBagExpiresAt = expiresAt
                luckyBagClaimAmount = amount
                luckyBagClaimError = null
                // Show the same room Lucky Packet image to its sender too.
                showFloatingLuckyBag = true
            }
        )
        
        if (showPkPage || pkBattleMinimized) {
            PKBattlePage(
                onClose = { showPkPage = false; pkBattleMinimized = false },
                onMinimize = { showPkPage = false; pkBattleMinimized = true },
                isVisible = showPkPage,
                roomId = roomId,
                accountId = accountId,
                userName = roomDisplayName,
                userImage = roomDisplayImage,
                roomSocket = roomSocketRef.value,
                roomSeats = seats.toList(),
                onSendGift = { target ->
                    selectedGiftRecipient = GiftPickerRoomUser(target.accountId, target.name, target.image)
                    showGift = true
                }
            )
        }

        // Block room controls while a full-screen Bag/Games/Lucky Bag overlay is open.
        if (showBag || showGames || showLuckyBagCenterReveal || showLuckyBagClaimedCard) {
            Box(
                Modifier.fillMaxSize()
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                    ) { }
            )
        }

        val roomFollowers = followedRoomUsers.filter { it.accountId != roomOwner.accountId && it.accountId != roomOwner.id }
        if (showBag) StorePage(onBack = { showBag = false }, initialView = "bag", userId = accountId, isActive = true)
        RoomInfo(
            isOpen=showInfo,
            openShareRequest=showRoomShareRequest,
            onShareSheetDismissed={showRoomShareRequest=false},
            onClose={showInfo=false;showRoomShareRequest=false},
            isRoomOwner=accountId==roomOwner.accountId.ifBlank{roomOwner.id},
            roomOwner=RoomInfoOwner(id=roomOwner.id,uid=roomOwner.uid,accountId=roomOwner.accountId,name=roomOwner.name,image=roomOwner.image,vipId=ownerVipId,vipIdBadge=ownerVipBadge),
            roomData=RoomInfoData(roomName,roomImage,announcement,roomId),
            roomFollowers=roomFollowers,
            roomAdmins=roomAdminUsers,
            onOpenProfile={ follower -> selectedChatProfile=NativeRoomMessage("member-profile-" + follower.accountId,"",follower.name,follower.image,follower.accountId);showInfo=false },
            onOpenOwnerChat={ owner ->
                val ownerChatId = owner.accountId.trim()
                if (ownerChatId.isNotBlank() && ownerChatId != accountId) {
                    selectedOfficialChat = Triple(ownerChatId, owner.name.ifBlank { "Room Owner" }, owner.image)
                    showInfo = false
                    showMessageSheet = false
                    showMenu = false
                }
            },
            onCopyId={ id -> clipboard.setText(AnnotatedString(id));copiedId=id },
            copied=copiedId==roomId,
            currentUserId=accountId,
            isRoomFollowed=followed,
            onToggleRoomFollow={ next ->
                if (accountId.isNotBlank() && accountId != "guest" && accountId != roomId) {
                    val previousFollowState = followed
                    val previousFollowers = followedRoomUsers
                    followed = next
                    val ownRoomFollower = RoomInfoFollower(
                        accountId,
                        roomDisplayName,
                        roomDisplayImage,
                        cachedCurrentProfile?.optString("country").orEmpty().ifBlank { currentUser.country },
                        cachedCurrentProfile?.optString("gender").orEmpty().ifBlank { currentUser.gender }
                    )
                    followedRoomUsers = if (next) {
                        (followedRoomUsers.filterNot { it.accountId == accountId } + ownRoomFollower)
                    } else {
                        followedRoomUsers.filterNot { it.accountId == accountId }
                    }
                    onFollowToggle(roomId,next)
                    CoroutineScope(Dispatchers.IO).launch {
                        val result = runCatching {
                            val payload = JSONObject()
                                .put("userId", accountId)
                                .put("roomId", roomId)
                                .put("action", if (next) "follow" else "unfollow")
                            if (next) {
                                payload.put("roomName", roomName)
                                    .put("roomImage", roomImage)
                                    .put("roomCountry", roomOwner.country)
                                    .put("followerName", roomDisplayName)
                                    .put("followerImage", roomDisplayImage)
                                    .put("followerCountry", cachedCurrentProfile?.optString("country").orEmpty().ifBlank { currentUser.country })
                                    .put("followerGender", cachedCurrentProfile?.optString("gender").orEmpty().ifBlank { currentUser.gender })
                                    .put("followerCountryCode", cachedCurrentProfile?.optString("countryCode").orEmpty().ifBlank { currentUser.countryCode })
                            }
                            // Reuse the authenticated Socket.IO follow connection; no HTTP request per tap.
                            SocketIOConfig.requestSocialFollowCommand("room_follow_toggle", payload)
                        }
                        if (result.isFailure) {
                            android.util.Log.e("ZyoraRoomFollow","Room follow update failed",result.exceptionOrNull())
                            withContext(Dispatchers.Main) {
                                followed = previousFollowState
                                followedRoomUsers = previousFollowers
                                android.widget.Toast.makeText(appContext, "Room follow update failed. Try again.", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
            },
            onShareToUser={ fan ->
                pendingRoomInvitationJson=JSONObject().put("roomId",roomId).put("roomName",roomName)
                    .put("roomDp",roomImage).put("roomOwnerId",roomOwner.accountId.ifBlank{roomOwner.id})
                    .put("roomIdText",roomId).put("inviteId",java.util.UUID.randomUUID().toString()).toString()
                selectedOfficialChat=Triple(fan.accountId,fan.name,fan.image)
                showInfo=false
            }
        )
        // Pass live room presence into movable content as parameters. Capturing
        // activeRoomUsers inside remember { ... } froze the initial (often empty)
        // list, so the Online Users tab incorrectly showed "No active users".
        val retainedRoomCupSheet = remember {
            movableContentOf { liveRoomUsers: List<ActiveUserNative>, liveRoomSocket: Socket? ->
                RoomCupSheet(
                    roomId, accountId, roomDisplayName, roomDisplayImage,
                    { showRoomCup = false; showRoomCupOnline = false },
                    showRoomCupOnline, liveRoomUsers,
                    roomOwner.accountId.ifBlank { roomOwner.id }, roomAdminIds,
                    { user ->
                        selectedChatProfile = NativeRoomMessage("active-profile-" + user.accountId, "", user.name, user.image, user.accountId)
                        showRoomCup = false
                        showRoomCupOnline = false
                    },
                    { id -> clipboard.setText(AnnotatedString(id)); copiedId = id },
                    liveRoomSocket
                )
            }
        }
        if (showRoomCup) retainedRoomCupSheet(activeRoomUsers, roomSocketRef.value)
        if (!showRoomCup && keepRoomCupMounted) {
            Box(Modifier.size(1.dp).alpha(0f)) {
                retainedRoomCupSheet(activeRoomUsers, roomSocketRef.value)
            }
        }
        if(showSeatInviteUsers) ActiveUsers(
            isOpen=true,
            onClose={showSeatInviteUsers=false},
            roomUsers=activeRoomUsers.filter { it.accountId != accountId },
            excludedAccountIds=seats.asSequence().filter { it.occupied }.map { it.accountId }.filter { it.isNotBlank() }.toSet(),
            roomOwnerId=roomOwner.accountId.ifBlank{roomOwner.id},
            roomAdminIds=roomAdminIds,
            onOpenProfile={},
            onCopyUserId={},
            inviteMode=true,
            onInvite={ user ->
                val inviteSeat=seats.firstOrNull { !it.occupied && !it.locked }
                val socket=roomSocketRef.value
                if(user.accountId.isNotBlank() && user.accountId != accountId && inviteSeat != null && socket?.connected()==true) {
                    socket.emitRoomAction("room_seat_invite_send", JSONObject()
                        .put("roomId",roomId)
                        .put("inviterId",accountId)
                        .put("inviterName",roomDisplayName.ifBlank{"User"})
                        .put("inviterImage",roomDisplayImage)
                        .put("targetId",user.accountId)
                        .put("seatNumber",inviteSeat.number))
                    showSeatInviteUsers=false
                } else if(inviteSeat==null) {
                    android.widget.Toast.makeText(appContext,"No available unlocked seat",android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    android.widget.Toast.makeText(appContext,"Unable to send invitation",android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        )
        if(showSettings && accountId.isNotBlank() && accountId == roomOwner.accountId.ifBlank { roomOwner.id }) RoomSettingPage(initial = RoomSettingsDataNative(roomName=roomName,roomDp=roomImage,announcement=announcement,micMode=roomMicMode,theme=roomTheme,isLocked=locked,roomPassword=roomPassword,admin=roomAdminIds,customTheme=appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).getString("customTheme_$roomId", "").orEmpty()),roomOwnerId=roomId,currentUserId=accountId,roomMembers=followedRoomUsers,onBack={showSettings=false},onSave={saved->
            val newlyAddedAdminId = saved.admin.firstOrNull { it !in roomAdminIds }
            val newlyAddedAdminName = newlyAddedAdminId?.let { id ->
                followedRoomUsers.firstOrNull { it.accountId == id }?.name
                    ?: roomAdminUsers.firstOrNull { it.accountId == id }?.name
                    ?: activeRoomUsers.firstOrNull { it.accountId == id }?.name
                    ?: id
            }.orEmpty()
            roomName=saved.roomName;roomImage=saved.roomDp;announcement=saved.announcement;showRoomSettingsAnnouncementInChat=saved.announcement.isNotBlank();appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).edit().putBoolean("announcement_chat_visible_$roomId", showRoomSettingsAnnouncementInChat).apply();roomMicMode=saved.micMode;roomTheme=saved.theme;roomCustomThemeUrl=saved.customTheme;roomAdminIds=saved.admin;locked=saved.isLocked;roomPassword=saved.roomPassword
            appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).edit().putInt("micMode_$roomId", saved.micMode).putString("theme_$roomId", saved.theme).putString("customTheme_$roomId", saved.customTheme).putBoolean("room_locked_$roomId", saved.isLocked).putString("room_password_$roomId", saved.roomPassword).apply()
            CoroutineScope(Dispatchers.IO).launch { NativeIndexDatabase(appContext).saveRoomLock(roomId, saved.isLocked, saved.roomPassword) }
            // Publish the permanent uploaded image URL as a lightweight follow-up event.
            if (!saved.roomDp.startsWith("data:image/") || !saved.customTheme.startsWith("data:image/")) {
                roomSocketRef.value?.takeIf { it.connected() }?.emitRoomAction("room_settings_update", JSONObject()
                    .put("roomId", roomId).put("userId", accountId).put("roomOwnerId", roomId)
                    .put("roomDp", saved.roomDp.takeUnless { it.startsWith("data:image/") }.orEmpty())
                    .put("customTheme", saved.customTheme.takeUnless { it.startsWith("data:image/") }.orEmpty())
                    .put("updatedAt", System.currentTimeMillis()))
            }
        }, onImmediateUpdate={displayed ->
                // Apply locally and broadcast immediately; never send a base64 image over Socket.IO.
                val previousAdminIds = roomAdminIds.toList()
                roomName = displayed.roomName
                roomImage = displayed.roomDp
                announcement = displayed.announcement
                showRoomSettingsAnnouncementInChat = displayed.announcement.isNotBlank()
                roomMicMode = displayed.micMode
                roomTheme = displayed.theme
                roomCustomThemeUrl = displayed.customTheme
                roomAdminIds = displayed.admin
                locked = displayed.isLocked
                roomPassword = displayed.roomPassword
                appContext.getSharedPreferences("room_settings", android.content.Context.MODE_PRIVATE).edit()
                    .putBoolean("announcement_chat_visible_$roomId", showRoomSettingsAnnouncementInChat).apply()
                val newlyAddedAdminId = displayed.admin.firstOrNull { it !in previousAdminIds }
                val newlyAddedAdminName = newlyAddedAdminId?.let { id ->
                    followedRoomUsers.firstOrNull { it.accountId == id }?.name
                        ?: roomAdminUsers.firstOrNull { it.accountId == id }?.name
                        ?: activeRoomUsers.firstOrNull { it.accountId == id }?.name
                        ?: id
                }.orEmpty()
                val liveDp = displayed.roomDp.takeUnless { it.startsWith("data:image/") }.orEmpty()
                roomSocketRef.value?.takeIf { it.connected() }?.emitRoomAction("room_settings_update", JSONObject()
                    .put("roomId", roomId).put("userId", accountId).put("roomOwnerId", roomId)
                    .put("micMode", displayed.micMode).put("roomName", displayed.roomName).put("roomDp", liveDp)
                    .put("announcement", displayed.announcement).put("theme", displayed.theme)
                    .put("customTheme", displayed.customTheme.takeUnless { it.startsWith("data:image/") }.orEmpty())
                    .put("admin", JSONArray(displayed.admin))
                    .put("addedAdminId", newlyAddedAdminId ?: "")
                    .put("addedAdminName", newlyAddedAdminName)
                    .put("actorId", accountId)
                    .put("actorName", latestRoomDisplayName.ifBlank { "Room Owner" })
                    .put("actorImage", latestRoomDisplayImage)
                    .put("isLocked", displayed.isLocked)
                    .put("roomPassword", displayed.roomPassword)
                    .put("updatedAt", System.currentTimeMillis()))
            }
        })
        }

        @Composable
        fun RoomPageGiftAndGames() {
        luckyGiftFlights.forEach { flight ->
            key(flight.id) {
                LuckyGiftFlightOverlay(
                    flight = flight,
                    onFinished = { luckyAnimation.finishFlight(flight.id) }
                )
            }
        }
        luckyGiftNotice?.let { notice ->
            Box(Modifier.align(Alignment.TopStart).fillMaxWidth().offset(y = 12.dp).zIndex(250f)) {
                LuckyAnimationNotificationSlider(notice = notice, controller = luckyAnimation, floatingWins = luckyFloatingWins)
            }
        }
        if (showLuckyComboButton) {
            Box(Modifier.fillMaxSize().zIndex(251f)) {
                LuckyAnimationComboButton(
                    visible = true,
                    // Only the first Lucky Gift acknowledgement gates the button.
                    // After that, rapid Combo taps are sent independently without waiting.
                    // The Combo button is available as soon as the first gift is emitted;
                    // Socket.IO preserves event order, so taps can follow without waiting for its ack.
                    enabled = lastLuckyComboPayload != null,
                    progress = (luckyComboTimeLeft / 5f).coerceIn(0f, 1f),
                    onClick = {
                        val previousGift = lastLuckyComboPayload
                        val activeNotice = luckyGiftNotice
                        val socket = roomSocketRef.value
                        // Combo replay must match the exact Lucky gift currently visible.
                        // A delayed Chai payload cannot replay over a newer Candy selection.
                        val matchesVisibleGift = previousGift != null && activeNotice != null &&
                            previousGift.optString("senderId") == accountId &&
                            previousGift.optString("transferId").isNotBlank() &&
                            previousGift.optString("giftImage").trim() == activeNotice.giftImage.trim() &&
                            previousGift.optString("recipientMode").equals(activeNotice.recipientMode.name, ignoreCase = true)
                        if (matchesVisibleGift && previousGift != null) {
                            if (socket == null) {
                                roomToastText = "Connection unavailable. Please try again."
                            } else {
                                val sendCombo = {
                                    val nextTransferId = "combo-$accountId-${System.currentTimeMillis()}-${System.nanoTime()}"
                                    val comboTransfer = JSONObject(previousGift.toString())
                                        .put("transferId", nextTransferId)
                                        .put("eventId", nextTransferId)
                                        .put("comboReplay", true)
                                        // Repeat the selected quantity (for example 999),
                                        // but keep the notification strip at ×1.
                                        .put("quantity", previousGift.optInt("quantity", 1).coerceAtLeast(1))
                                        .put("multiplier", 1)
                                        .put("timestamp", System.currentTimeMillis())
                                    // Fire each tap immediately with its own transfer ID.
                                    pendingLuckyComboTransferIds.add(nextTransferId)
                                    luckyComboClicksPending += 1
                                    showLuckyRewardImmediately(nextTransferId, previousGift.optLong("amount", 0L))
                                    luckyAnimation.optimisticCombo()
                                    val comboRecipientsJson = previousGift.optJSONArray("recipientIds") ?: JSONArray()
                                    val comboRecipients = (0 until comboRecipientsJson.length())
                                        .map { comboRecipientsJson.optString(it) }
                                        .filter { it.isNotBlank() }
                                    val comboImage = previousGift.optString("giftImage")
                                        .ifBlank { previousGift.optString("luckyImage") }
                                    luckyAnimation.launchToRecipients(nextTransferId, comboImage, comboRecipients)
                                    socket.emit("coin_transfer", comboTransfer)
                                }
                                if (socket.connected()) {
                                    sendCombo()
                                } else {
                                    // Recover a brief Render/network reconnect instead of
                                    // immediately rejecting the user's Combo tap.
                                    roomToastText = ""
                                    socket.connect()
                                    roomUiScope.launch {
                                        repeat(20) {
                                            if (socket.connected()) {
                                                sendCombo()
                                                return@launch
                                            }
                                            delay(100)
                                        }
                                        roomToastText = "Connection unavailable. Please try again."
                                    }
                                }
                            }
                        }
                    },
                )
            }
        }
        if(showGift) GiftPicker(
            open = true,
            onClose = { showGift = false; selectedGiftRecipient = null },
            directMode = selectedGiftRecipient != null,
            directRecipient = selectedGiftRecipient,
            seats = seats,
            roomId = roomId,
            currentUserAccountId = accountId,
            currentUserName = roomDisplayName,
            currentUserImage = roomDisplayImage,
            roomUsers = activeRoomUsers,
            roomOwnerId = roomOwner.accountId.ifBlank { roomOwner.id.ifBlank { roomOwner.uid.ifBlank { roomId } } },
            roomAdminIds = roomAdminIds,
            walletBalance = roomWalletBalance,
            onDebitWallet = { requested ->
                if (requested >= 0L && requested <= roomWalletBalance) {
                    roomWalletEventGeneration.incrementAndGet()
                    (roomWalletBalance - requested).also {
                        roomWalletBalance = it
                        appContext.getSharedPreferences("zyora_wallet_cache", android.content.Context.MODE_PRIVATE).edit()
                            .putLong("balance_$canonicalWalletUserId", it).apply()
                    }
                } else null
            },
            onSendCoinTransfer = { transfer ->
                if (transfer["luckyGift"] == true) {
                    val transferId = transfer["transferId"]?.toString().orEmpty()
                    if (transferId.isNotBlank() && transferId !in pendingLuckyInitialTransferIds) {
                        pendingLuckyInitialTransferIds.add(transferId)
                    }
                    // This tracks acknowledgements only; it does not queue or delay sends.
                    luckyComboPending = pendingLuckyInitialTransferIds.isNotEmpty()
                    if (transferId.isNotBlank() && transfer["comboReplay"] != true) {
                        val spent = (transfer["amount"] as? Number)?.toLong() ?: 0L
                        showLuckyRewardImmediately(transferId, spent)
                    }
                    // Open the sender's combo window immediately; do not wait for the server echo.
                    // The acknowledgement still remains authoritative for wallet/win amounts.
                    if (transfer["comboReplay"] != true && transferId.isNotBlank()) {
                        luckyAnimation.confirmCombo(JSONObject(transfer))
                    }
                    // Render immediately on tap; win coins remain server-confirmed only.
                    if (transfer["comboReplay"] != true && transferId.isNotBlank()) {
                        val recipients = (transfer["recipientIds"] as? List<*>)
                            ?.mapNotNull { it?.toString()?.takeIf { id -> id.isNotBlank() } }
                            .orEmpty()
                        val image = transfer["giftImage"]?.toString()
                            ?.ifBlank { transfer["luckyImage"]?.toString().orEmpty() }
                            .orEmpty()
                        if (image.isNotBlank()) {
                            val mode = when (transfer["recipientMode"]?.toString()?.lowercase()) {
                                "room" -> RecipientMode.ROOM
                                "single" -> RecipientMode.SINGLE
                                else -> RecipientMode.MIC
                            }
                            luckyAnimation.updateNotice(
                                LuckyNotice(
                                    id = transferId,
                                    senderId = accountId,
                                    senderName = roomDisplayName.ifBlank { "User" },
                                    recipientName = transfer["recipientName"]?.toString().orEmpty().ifBlank { "User" },
                                    senderImage = roomDisplayImage,
                                    giftImage = image,
                                    multiplier = (transfer["multiplier"] as? Number)?.toInt()?.coerceAtLeast(1) ?: 1,
                                    totalWinAmount = 0L,
                                    maxWinTimes = 0,
                                    recipientMode = mode
                                )
                            )
                            luckyAnimation.launchToRecipients(transferId, image, recipients)
                        }
                    }
                }
                // Pizza and ChocolateBar use the same seat-flight image animation as
                // Lucky gifts, but must not enter Lucky's combo/return flow. Start the
                // sender-side flight immediately; the confirmed socket echo is deduped
                // by the transfer ID in LuckyAnimationController.
                if (transfer["avatarAnimation"] == true && transfer["luckyGift"] != true) {
                    val transferId = transfer["transferId"]?.toString().orEmpty()
                    val recipients = (transfer["recipientIds"] as? List<*>)
                        ?.mapNotNull { it?.toString()?.takeIf { id -> id.isNotBlank() } }
                        .orEmpty()
                    val image = transfer["giftImage"]?.toString().orEmpty()
                    if (transferId.isNotBlank() && image.isNotBlank() && recipients.isNotEmpty()) {
                        luckyAnimation.launchToRecipients(transferId, image, recipients)
                    }
                }
                roomSocketRef.value?.emit("coin_transfer", JSONObject(transfer).put("senderWalletUid", canonicalWalletUserId).put("senderAccountId", accountId))
            },
            onSendGiftVideoPlay = { payload -> roomSocketRef.value?.emit("gift_video_play", JSONObject(payload)) }
        )
        if (roomGiftVideoPreview.isNotBlank()) {
            RoomGiftVideoOverlay(src = roomGiftVideoPreview, style = roomGiftVideoStyle, greenRemove = roomGiftVideoGreenRemove) {
                roomGiftVideoPreview = ""
                roomGiftVideoStyle = "fade"
                roomGiftVideoGreenRemove = false
            }
        }
        if(showGames) GamesSheet(onClose={showGames=false},onWildParty={showGames=false;showWildParty=true},onDragonBattle={showGames=false;showDragonBattle=true},onLucky777={showGames=false;showLucky777=true},onFruitRottle={showGames=false;showFruitRottle=true})
        if(showRoomTask) Roomtask(roomId=roomId,onBack={showRoomTask=false})
        if (showWildParty || wildPartyMinimized) Wildparty(
            onClose = { showWildParty = false; wildPartyMinimized = false },
            onMinimize = { showWildParty = false; wildPartyMinimized = true },
            modifier = if (showWildParty) Modifier.fillMaxSize() else Modifier.size(1.dp).graphicsLayer { alpha = 0f }
        )
        BackHandler(enabled=showDragonBattle) { showDragonBattle=false; dragonBattleMinimized=false }
        if (showDragonBattle || dragonBattleMinimized) {
            DragonBattleGameHost(
                onClose = { showDragonBattle = false; dragonBattleMinimized = false },
                onMinimize = { showDragonBattle = false; dragonBattleMinimized = true },
                modifier = if (showDragonBattle) Modifier.fillMaxSize() else Modifier.size(1.dp).graphicsLayer { alpha = 0f }
            )
        }
        BackHandler(enabled = showLucky777) { showLucky777 = false; lucky777Minimized = false }
        if (showFruitRottle) FruitRottle(onClose = { showFruitRottle = false })
        if (showLucky777 || lucky777Minimized) {
            Lucky777(
                onClose = { showLucky777 = false; lucky777Minimized = false },
                onMinimize = { showLucky777 = false; lucky777Minimized = true },
                modifier = if (showLucky777) Modifier.fillMaxSize() else Modifier.size(1.dp).graphicsLayer { alpha = 0f }
            )
        }
        if(showEmoji) EmojiPicker(onClose={showEmoji=false},onSelectEmoji={ sticker ->
            val seatIndex=seats.indexOfFirst{it.occupied && it.accountId==accountId}
            if(seatIndex>=0){
                val timestamp=System.currentTimeMillis()
                val selected=seats[seatIndex]
                // Restore the original seat media selection: MP4 when supplied, otherwise the original image/GIF.
                val seatMediaUrl = sticker.videoUrl?.takeIf { it.isNotBlank() } ?: sticker.src
                seats[seatIndex]=selected.copy(
                    gifSrc=seatMediaUrl,
                    gifTimestamp=timestamp,
                    gifScale=sticker.seatScale
                )
                roomSocketRef.value?.emitRoomAction("room_seat_action",JSONObject().put("roomId",roomId).put("userId",accountId).put("action","emoji").put("seatNumber",selected.number).put("user",JSONObject().put("name",roomDisplayName.ifBlank{"User"}).put("image",roomDisplayImage.ifBlank{ZYORA_DEFAULT_AVATAR_URL}).put("accountId",accountId)).put("src",seatMediaUrl).put("scale",sticker.seatScale).put("timestamp",timestamp))
                
                Handler(Looper.getMainLooper()).postDelayed({ if(seats.getOrNull(seatIndex)?.gifTimestamp==timestamp) seats[seatIndex]=seats[seatIndex].copy(gifSrc="",gifTimestamp=0L) },5000)
            }
        })
        }

        var retainedChatProfileMessage by remember(roomId) { mutableStateOf<NativeRoomMessage?>(null) }
        LaunchedEffect(selectedChatProfile) {
            selectedChatProfile?.let { retainedChatProfileMessage = it }
        }
        var retainedSeatProfile by remember(roomId) { mutableStateOf<NativeRoomSeat?>(null) }
        LaunchedEffect(selectedSeat, seats.getOrNull((selectedSeat - 1).coerceAtLeast(0))) {
            if (selectedSeat > 0) seats.firstOrNull { it.number == selectedSeat && it.occupied }?.let { retainedSeatProfile = it }
        }

        @Composable
        fun RoomPageProfilesAndSheets() {
        retainedChatProfileMessage?.let { profileMessage ->
            // Room chat payloads can arrive with senderAccountId empty even though
            // the sender is currently seated. Resolve that case only when the display
            // name maps to exactly one occupied seat; never guess between duplicate names.
            val profileId = profileMessage.senderAccountId.trim().ifBlank {
                seats.singleOrNull {
                    it.occupied && it.userName.trim().equals(profileMessage.sender.trim(), ignoreCase = true)
                }?.accountId.orEmpty()
            }
            RoomProfile(
                isVisible = selectedChatProfile != null,
                user = RoomUser(
                    id = profileId, uid = profileId, accountId = profileId,
                    name = profileMessage.sender.ifBlank { "User" }, image = profileMessage.senderImage,
                    isInSeat = seats.any { it.occupied && it.accountId == profileId },
                    isMuted = seats.firstOrNull { it.occupied && it.accountId == profileId }?.muted ?: false,
                    isSelfMuted = seats.firstOrNull { it.occupied && it.accountId == profileId }?.selfMuted ?: false,
                    isLocked = seats.firstOrNull { it.occupied && it.accountId == profileId }?.locked ?: false
                ),
                isCurrentUser = profileId == accountId,
                isRoomOwner = profileId == roomOwner.accountId.ifBlank { roomOwner.id },
                canModerate = currentUserSeatIds.any { it == roomId || it == roomOwnerAccountId || it in roomAdminIds },
                onThirdAction = {
                    selectedGiftRecipient = GiftPickerRoomUser(profileId, profileMessage.sender.ifBlank { "User" }, profileMessage.senderImage.ifBlank { ZYORA_DEFAULT_AVATAR_URL })
                    selectedChatProfile = null
                    showGift = true
                },
                onClose = { selectedChatProfile = null },
                onOpenPublicProfile = { profile -> selectedChatProfile = null; selectedSeat = 0; showSeatSheet = false; onOpenPublicProfile(profile) },
                onCopyId = { if (profileId.isNotBlank()) clipboard.setText(AnnotatedString(profileId)) },
                onMention = { name, targetId ->
                    val cleanName = name.trim().ifBlank { "User" }
                    run {
                        val cursor = inputValue.selection.start.coerceIn(0, input.length)
                        val insertion = (if (cursor > 0 && !input[cursor - 1].isWhitespace()) " " else "") + "@$cleanName "
                        val updated = input.substring(0, cursor) + insertion + input.substring(cursor)
                        inputValue = TextFieldValue(updated, selection=TextRange(cursor + insertion.length))
                    }
                    if (targetId.isNotBlank()) pendingMentions = (pendingMentions.filterNot { it.accountId == targetId } + NativeMention(targetId, cleanName))
                    showChat = true
                    selectedChatProfile = null
                },
                onFollow = { if (profileId.isNotBlank()) onFollowToggle(profileId, true) },
                onMessage = {
                    if (profileId.isNotBlank() && profileId != accountId) {
                        selectedOfficialChat = Triple(profileId, profileMessage.sender, profileMessage.senderImage)
                        selectedChatProfile = null
                    }
                },
                onInvite = {
                    val inviteSeat = seats.firstOrNull { !it.occupied && !it.locked }
                    val socket = roomSocketRef.value
                    if (profileId.isNotBlank() && profileId != accountId && inviteSeat != null && socket?.connected() == true) {
                        socket.emit(
                            "room_seat_invite_send",
                            JSONObject()
                                .put("roomId", roomId)
                                .put("inviterId", accountId)
                                .put("inviterName", roomDisplayName.ifBlank { "User" })
                                .put("inviterImage", roomDisplayImage)
                                .put("targetId", profileId)
                                .put("seatNumber", inviteSeat.number)
                        )
                        selectedChatProfile = null
                    }
                },
                onLeaveSeat = {
                    val index = seats.indexOfFirst { it.occupied && it.accountId == profileId }
                    if (index >= 0) {
                        val seatNumber = seats[index].number
                        seats[index] = NativeRoomSeat(number = seatNumber)
                        roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject().put("roomId", roomId).put("userId", accountId).put("targetUserId", profileId).put("action", "leave").put("seatNumber", seatNumber))
                    }
                    selectedChatProfile = null
                },
                onMute = {
                    val index = seats.indexOfFirst {
                        it.occupied && it.accountId.trim().equals(profileId.trim(), ignoreCase = true)
                    }
                    if (index >= 0) {
                        val isSelfSeat = seats[index].accountId.trim().equals(accountId.trim(), ignoreCase = true)
                        val canModerateTarget = accountId == roomOwner.accountId || accountId == roomOwner.id ||
                            accountId == roomOwner.uid || accountId == roomId ||
                            roomAdminIds.any { it.trim() in currentUserSeatIds }
                        // A user may always toggle their own microphone from a chat-opened Room Profile.
                        // Only another user's moderator mute remains owner/admin restricted.
                        if (isSelfSeat || canModerateTarget) {
                            val nextMuted = if (isSelfSeat) !seats[index].selfMuted else !seats[index].muted
                            seats[index] = if (isSelfSeat) seats[index].copy(selfMuted = nextMuted) else seats[index].copy(muted = nextMuted)
                            roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject().put("roomId", roomId).put("userId", accountId)
                                .put("action", if (isSelfSeat) "self_mute" else "owner_mute")
                                .put("seatNumber", seats[index].number).put("isMuted", nextMuted))
                        }
                    }
                },
                onLock = {
                    val index = seats.indexOfFirst { it.occupied && it.accountId == profileId }
                    if (index >= 0 && (accountId == roomOwner.accountId || accountId == roomOwner.id || accountId == roomOwner.uid || accountId == roomId || roomAdminIds.any { it.trim() in currentUserSeatIds })) {
                        val seatNumber = seats[index].number
                        val nextLocked = !seats[index].locked
                        seats[index] = if (nextLocked) NativeRoomSeat(number = seatNumber, locked = true)
                            else seats[index].copy(locked = false)
                        roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject().put("roomId", roomId).put("userId", accountId).put("action", "lock").put("seatNumber", seatNumber).put("isLocked", nextLocked))
                    }
                },
                onKickOut = { selectedTime ->
                    val durationMs = when (selectedTime) {
                        "15 minutes" -> 15L * 60_000L
                        "30 minutes" -> 30L * 60_000L
                        "2 hours" -> 2L * 60L * 60_000L
                        "24 hours" -> 24L * 60L * 60_000L
                        else -> 30L * 60_000L
                    }
                    roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject().put("roomId", roomId)
                        .put("userId", accountId).put("action", "kick").put("targetUserId", profileId)
                        .put("durationMs", durationMs).put("targetName", profileMessage.sender)
                        .put("targetImage", profileMessage.senderImage)
                        .put("actorName", roomDisplayName).put("actorImage", roomDisplayImage)
                        .put("actorRole", if (currentUserSeatIds.any { it in roomAdminIds }) "admin" else "owner")
                        .put("ownerName", roomDisplayName).put("ownerImage", roomDisplayImage))
                    selectedChatProfile = null
                }
            )
        }
        if(showSeatSheet && selectedSeat>0) {
            val seatIndex = seats.indexOfFirst { it.number == selectedSeat }
            val seat = seats.getOrNull(seatIndex)
            val isRoomOwner = accountId.isNotBlank() &&
                currentUserSeatIds.any { it in setOf(roomOwner.accountId, roomOwner.id, roomOwner.uid, roomId).map(String::trim) }
            val isRoomAdmin = accountId.isNotBlank() &&
                roomAdminIds.any { it.trim() in currentUserSeatIds }
            if(seat!=null && (isRoomOwner || isRoomAdmin)) SeatActionSheet(
                seat=seat,
                isOwner=isRoomOwner || isRoomAdmin,
                isMySeat=seat.occupied && seat.accountId==accountId,
                onDismiss={showSeatSheet=false;selectedSeat=0},
                onTake={
                    if(!seat.occupied) {
                        val user = JSONObject().put("name",roomDisplayName.ifBlank{"User"}).put("image",roomDisplayImage.ifBlank{ZYORA_DEFAULT_AVATAR_URL}).put("accountId",accountId)
                        // A seat move is one local state transition: clear every previous
                        // seat for this account BEFORE painting the destination. Otherwise
                        // the old avatar remains visible until the server's next snapshot.
                        seats.indices.filter { index ->
                            seats[index].occupied && seats[index].accountId == accountId && seats[index].number != seat.number
                        }.forEach { index ->
                            val previous = seats[index]
                            seats[index] = NativeRoomSeat(number = previous.number, locked = previous.locked)
                        }
                        if(seatIndex>=0) seats[seatIndex]=seat.copy(occupied=true,userName=roomDisplayName.ifBlank{"User"},userImage=roomDisplayImage.ifBlank { ZYORA_DEFAULT_AVATAR_URL },accountId=accountId,muted=seat.muted,selfMuted=false,speaking=false,locked=false)
                        if (seatIndex >= 0) saveLastRoomSeat(seats[seatIndex])
                        roomSocketRef.value?.emitRoomAction("room_seat_action",JSONObject().put("roomId",roomId).put("userId",accountId).put("action","take").put("seatNumber",seat.number).put("user",user))
                        showSeatSheet=false;selectedSeat=0
                    }
                },
                onLeave={
                    if(seatIndex>=0) seats[seatIndex]=NativeRoomSeat(number=seat.number)
                    if (seat.accountId == accountId) clearLastRoomSeat()
                    roomSocketRef.value?.emitRoomAction("room_seat_action",JSONObject().put("roomId",roomId).put("userId",accountId).put("action","leave").put("seatNumber",seat.number))
                    showSeatSheet=false;selectedSeat=0
                },
                onMute={
                    // This action is moderator-only. Self mute is a separate control
                    // in the current user's Room Profile and never uses owner_mute.
                    val nextMuted = !seat.muted
                    if (seatIndex >= 0) seats[seatIndex] = seat.copy(muted = nextMuted)
                    roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject().put("roomId", roomId)
                        .put("userId", accountId).put("action", "owner_mute")
                        .put("seatNumber", seat.number).put("isMuted", nextMuted))
                    showSeatSheet = false
                    selectedSeat = 0
                },
                onLock={
                    if(isRoomOwner || isRoomAdmin) {
                        // Read the latest seat state at tap time; the sheet's captured
                        // seat can be stale after a room_seats broadcast.
                        val currentSeat = seats.getOrNull(seatIndex)
                        if (currentSeat != null) {
                            val nextLocked = !currentSeat.locked
                            // Paint lock/unlock immediately; do not wait for the room snapshot.
                            seats[seatIndex] = if (nextLocked) {
                                NativeRoomSeat(number = currentSeat.number, locked = true, muted = currentSeat.muted)
                            } else {
                                currentSeat.copy(locked = false)
                            }
                            roomSocketRef.value?.takeIf { it.connected() }?.emit(
                                "room_seat_action",
                                JSONObject().put("roomId", roomId).put("userId", accountId)
                                    .put("action", "lock").put("seatNumber", currentSeat.number)
                                    .put("isLocked", nextLocked)
                            )
                            showSeatSheet = false
                            selectedSeat = 0
                        }
                    }
                },
                onInvite={
                    showSeatSheet=false
                    showSeatInviteUsers=true
                }
            )
        }
        if (retainedSeatProfile != null) {
            val profileSeat = retainedSeatProfile!!
            val seatProfileVisible = selectedSeat > 0 &&
                seats.firstOrNull { it.number == selectedSeat }?.occupied == true && !showSeatSheet
            RoomProfile(
                isVisible = seatProfileVisible,
                user = RoomUser(
                    id = profileSeat.accountId,
                    uid = profileSeat.accountId,
                    accountId = profileSeat.accountId,
                    name = profileSeat.userName.ifBlank { "User" },
                    image = profileSeat.userImage,
                    isInSeat = true,
                    isMuted = profileSeat.muted,
                    isSelfMuted = profileSeat.selfMuted,
                    isLocked = profileSeat.locked
                ),
                isCurrentUser = profileSeat.accountId == accountId,
                isRoomOwner = profileSeat.accountId == roomOwner.accountId.ifBlank { roomOwner.id },
                canModerate = currentUserSeatIds.any { it == roomId || it == roomOwnerAccountId || it in roomAdminIds },
                onThirdAction = {
                    selectedGiftRecipient = GiftPickerRoomUser(profileSeat.accountId, profileSeat.userName.ifBlank { "User" }, profileSeat.userImage.ifBlank { ZYORA_DEFAULT_AVATAR_URL })
                    selectedSeat = 0
                    showGift = true
                },
                onClose = { selectedSeat = 0 },
                onOpenPublicProfile = { profile -> selectedSeat = 0; showSeatSheet = false; onOpenPublicProfile(profile) },
                onMention = { name, targetId ->
                    val cleanName = name.trim().ifBlank { "User" }
                    run {
                        val cursor = inputValue.selection.start.coerceIn(0, input.length)
                        val insertion = (if (cursor > 0 && !input[cursor - 1].isWhitespace()) " " else "") + "@$cleanName "
                        val updated = input.substring(0, cursor) + insertion + input.substring(cursor)
                        inputValue = TextFieldValue(updated, selection=TextRange(cursor + insertion.length))
                    }
                    if (targetId.isNotBlank()) pendingMentions = (pendingMentions.filterNot { it.accountId == targetId } + NativeMention(targetId, cleanName))
                    showChat = true
                    selectedSeat = 0
                },
                onCopyId = {
                    clipboard.setText(AnnotatedString(profileSeat.accountId))
                    copiedId = profileSeat.accountId
                },
                onLeaveSeat = {
                    seats[seats.indexOfFirst { it.number == selectedSeat }.takeIf { it >= 0 } ?: 0] =
                        NativeRoomSeat(number = selectedSeat)
                    if (profileSeat.accountId == accountId) clearLastRoomSeat()
                    roomSocketRef.value?.emit(
                        "room_seat_action",
                        JSONObject().put("roomId", roomId).put("userId", accountId)
                            .put("targetUserId", profileSeat.accountId).put("action", "leave").put("seatNumber", selectedSeat)
                    )
                    selectedSeat = 0
                },
                onFollow = { onFollowToggle(profileSeat.accountId, true) },
                onMessage = {
                    val receiverId = profileSeat.accountId.trim()
                    if (receiverId.isNotBlank() && receiverId != accountId) {
                        showSeatSheet = false
                        selectedSeat = 0
                        selectedOfficialChat = Triple(
                            receiverId,
                            profileSeat.userName.ifBlank { "User" },
                            profileSeat.userImage
                        )
                    }
                },
                onMute = {
                    val idx = seats.indexOfFirst { it.number == selectedSeat }
                    if (idx >= 0) {
                        // This is moderation of the selected seat occupant, never local self-mute.
                        val targetSeat = seats[idx]
                        val nextMuted = !targetSeat.muted
                        seats[idx] = targetSeat.copy(muted = nextMuted)
                        roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject()
                            .put("roomId", roomId)
                            .put("userId", accountId)
                            .put("targetUserId", targetSeat.accountId)
                            .put("action", "owner_mute")
                            .put("seatNumber", selectedSeat)
                            .put("isMuted", nextMuted))
                    }
                },
                onLock = {
                    val idx = seats.indexOfFirst { it.number == selectedSeat }
                    if (idx >= 0 && (accountId == roomOwner.accountId || accountId == roomOwner.id || accountId == roomOwner.uid || accountId == roomId || roomAdminIds.any { it.trim() in currentUserSeatIds })) {
                        val nextLocked = !seats[idx].locked
                        // Lock/unlock the seat in place; do not remove its current occupant.
                        seats[idx] = seats[idx].copy(locked = nextLocked)
                        roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject()
                            .put("roomId", roomId)
                            .put("userId", accountId)
                            .put("targetUserId", seats[idx].accountId)
                            .put("action", "lock")
                            .put("seatNumber", selectedSeat)
                            .put("isLocked", nextLocked))
                    }
                },
                onKickOut = { selectedTime ->
                    val durationMs = when (selectedTime) {
                        "15 minutes" -> 15L * 60_000L
                        "30 minutes" -> 30L * 60_000L
                        "2 hours" -> 2L * 60L * 60_000L
                        "24 hours" -> 24L * 60L * 60_000L
                        else -> 30L * 60_000L
                    }
                    roomSocketRef.value?.emitRoomAction("room_seat_action", JSONObject().put("roomId", roomId)
                        .put("userId", accountId).put("action", "kick").put("targetUserId", profileSeat.accountId)
                        .put("seatNumber", selectedSeat).put("durationMs", durationMs)
                        .put("targetName", profileSeat.userName).put("targetImage", profileSeat.userImage)
                        .put("actorName", roomDisplayName).put("actorImage", roomDisplayImage)
                        .put("actorRole", if (currentUserSeatIds.any { it in roomAdminIds }) "admin" else "owner")
                        .put("ownerName", roomDisplayName).put("ownerImage", roomDisplayImage))
                    val idx = seats.indexOfFirst { it.number == selectedSeat }
                    if (idx >= 0) seats[idx] = NativeRoomSeat(number = selectedSeat)
                    selectedSeat = 0
                }
            )
        }
        if(showMessageSheet) {
            val screenHeight = LocalConfiguration.current.screenHeightDp
            val sheetShape = RoundedCornerShape(topStart = 15.dp, topEnd = 15.dp)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.30f)).clickable{showMessageSheet=false},contentAlignment=Alignment.BottomCenter) {
                Surface(modifier=Modifier.fillMaxWidth().height((screenHeight * .60f).dp).clip(sheetShape).clickable(enabled=false) {},color=Color.White,contentColor=Color.Black,shape=sheetShape,shadowElevation=16.dp) {
                    Column(Modifier.fillMaxSize().clip(sheetShape).background(Color.White)) {
                        MessageScreen(
                            onChat={ uid, name, image ->
                                selectedOfficialChat = Triple(uid, name, image)
                                showMessageSheet = false
                            },
                            embeddedSheet=true,
                            onBack={ showMessageSheet=false },
                            onJoinRoom=onJoinRoom
                        )
                    }
                }
            }
        }

        LuckyBagOpenConfirmCards(
            showLuckyBagCenterReveal = showLuckyBagCenterReveal,
            showLuckyBagClaimedCard = showLuckyBagClaimedCard,
            luckyBagSenderName = luckyBagSenderName,
            luckyBagSenderImage = luckyBagSenderImage,
            luckyBagId = luckyBagId,
            luckyBagClaiming = luckyBagClaiming,
            luckyBagClaimError = luckyBagClaimError,
            luckyBagClaimAmount = luckyBagClaimAmount,
            claimantName = roomDisplayName,
            claimantImage = roomDisplayImage,
            canonicalWalletUserId = canonicalWalletUserId,
            claimantAccountId = accountId,
            roomWalletBalance = roomWalletBalance,
            showFloatingLuckyBag = showFloatingLuckyBag,
            onShowLuckyBagCenterRevealChange = { showLuckyBagCenterReveal = it },
            onShowLuckyBagClaimedCardChange = { showLuckyBagClaimedCard = it },
            onLuckyBagClaimingChange = { luckyBagClaiming = it },
            onLuckyBagClaimErrorChange = { luckyBagClaimError = it },
            onLuckyBagClaimAmountChange = {
                luckyBagClaimAmount = it
                if (it > 0L) appContext.getSharedPreferences("lucky_bag_claims", android.content.Context.MODE_PRIVATE)
                    .edit().putLong("claim_" + luckyBagId + "_" + canonicalWalletUserId, it).apply()
            },
            onShowFloatingLuckyBagChange = { showFloatingLuckyBag = it },
            onRoomWalletBalanceChange = { roomWalletEventGeneration.incrementAndGet(); roomWalletBalance = it },
            onOpenPublicProfile = onOpenPublicProfile
        )
        
        if (showInviteSheet) RoomInviteSheet(
            roomUsers = activeRoomUsers,
            currentUserId = accountId,
            roomOwnerId = roomOwner.accountId.ifBlank { roomOwner.id },
            onClose = { showInviteSheet = false },
            onInvite = { target ->
                val socket = roomSocketRef.value
                if (socket?.connected() == true && selectedSeat > 0) {
                    socket.emit(
                        "room_seat_invite_send",
                        JSONObject()
                            .put("roomId", roomId)
                            .put("inviterId", accountId)
                            .put("inviterName", roomDisplayName.ifBlank { "User" })
                            .put("inviterImage", roomDisplayImage)
                            .put("targetId", target.accountId)
                            .put("seatNumber", selectedSeat)
                    )
                    showInviteSheet = false
                    selectedSeat = 0
                }
            }
        )
        incomingSeatInvite?.let { invite ->
            RoomSeatInviteDialog(
                inviterName = invite.optString("inviterName", "User"),
                inviterImage = invite.optString("inviterImage", ""),
                onRefuse = {
                    val socket = roomSocketRef.value
                    if (socket?.connected() == true) {
                        socket.emit(
                            "room_seat_invite_response",
                            JSONObject().put("roomId", roomId).put("targetId", accountId)
                                .put("inviterId", invite.optString("inviterId"))
                                .put("inviteId", invite.optString("inviteId"))
                                .put("seatNumber", invite.optInt("seatNumber")).put("accepted", false)
                        )
                        incomingSeatInvite = null
                    }
                },
                onAccept = {
                    val socket = roomSocketRef.value
                    if (socket?.connected() == true) {
                        socket.emit(
                            "room_seat_invite_response",
                            JSONObject().put("roomId", roomId).put("targetId", accountId)
                                .put("inviterId", invite.optString("inviterId"))
                                .put("inviteId", invite.optString("inviteId"))
                                .put("seatNumber", invite.optInt("seatNumber")).put("accepted", true)
                                .put("userName", roomDisplayName.ifBlank { "User" })
                                .put("userImage", roomDisplayImage)
                        )
                        incomingSeatInvite = null
                    }
                }
            )
        }
        // Keep direct chats above every room overlay so the owner chat is visible immediately.
        selectedOfficialChat?.let { chat ->
            key(chat.first) {
                Box(
                    Modifier.fillMaxSize()
                        .background(Color.White)
                        .zIndex(500f)
                ) {
                    NativeChatScreen(
                        name = chat.second,
                        image = chat.third,
                        receiverId = chat.first,
                        currentUserId = currentUser.uid.ifBlank { currentUser.id },
                        currentAccountIdOverride = currentUser.accountId.ifBlank { currentUser.id },
                        onBack = { selectedOfficialChat = null; pendingRoomInvitationJson = null },
                        onJoinRoom = onJoinRoom,
                        initialRoomInvitation = pendingRoomInvitationJson
                    )
                }
            }
        }
        }

        RoomPageMenusAndInfo()
        RoomPageGiftAndGames()
        RoomPageProfilesAndSheets()

        

    }
}


@Composable
private fun androidx.compose.foundation.layout.BoxScope.RoomPageBlock(content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    content()
}


@Composable
private fun RoomChatMessages(
    state: androidx.compose.foundation.lazy.LazyListState,
    messages: List<NativeRoomMessage>,
    kickNotices: List<NativeRoomKickNotice>,
    showOfficialAnnouncement: Boolean,
    clearedBy: String,
    announcement: String,
    showRoomSettingsAnnouncementInChat: Boolean,
    roomOwnerId: String,
    roomAdminIds: List<String> = emptyList(),
    isCovered: Boolean = false,
    onSelectMessage: (NativeRoomMessage) -> Unit,
    onSelectMention: (NativeMention) -> Unit = {},
    onCopyMessage: (String) -> Unit = {}
) {
    LazyColumn(
        state = state,
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                          if (showOfficialAnnouncement) {
    item {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val tightWidth = remember { mutableStateOf<androidx.compose.ui.unit.Dp?>(null) }

        Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, end = 82.dp, bottom = 2.dp)) {
            Box(Modifier.fillMaxWidth(0.94f)) {
                Column(Modifier.wrapContentWidth().clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = .30f)).padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        text = "Welcome to Zyora. Any content related to porn, fraud, or fake official accounts will result in a ban!",
                        color = Color(0xFFE2C67D),
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        modifier = tightWidth.value?.let { Modifier.width(it) } ?: Modifier,
                        onTextLayout = { result ->
                            if (result.lineCount > 1 && tightWidth.value == null) {
                                val maxLinePx = (0 until result.lineCount).maxOf { i ->
                                    result.getLineRight(i) - result.getLineLeft(i)
                                }
                                tightWidth.value = with(density) {
                                    kotlin.math.ceil(maxLinePx).toInt().toDp()
                                } + 1.dp
                            }
                        }
                    )
                }
            }
        }
    }
} else if (clearedBy.isNotBlank()) {
    // CLEARED CHAT MESSAGE UI WITH SMALLER FONT
    item {
        Column(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, end = 82.dp, bottom = 2.dp)) {
            Column(Modifier.wrapContentWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = .30f)).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0xFF00C853)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Notifications, contentDescription = "System", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                    Text("System", color = Color(0xFFD1D1D1), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(clearedBy, color = Color(0xFFE2C67D), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    Text("cleared the chat message", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Normal, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}
if (showRoomSettingsAnnouncementInChat && announcement.isNotBlank()) {
    item {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val tightWidth = remember(announcement) { mutableStateOf<androidx.compose.ui.unit.Dp?>(null) }

        Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 82.dp, bottom = 2.dp)) {
            Box(Modifier.fillMaxWidth(0.94f)) {
                Column(Modifier.wrapContentWidth().clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha = .30f)).padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Text(
                        text = "Announcement: $announcement",
                        color = Color(0xFFE2C67D),
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                        modifier = tightWidth.value?.let { Modifier.width(it) } ?: Modifier,
                        onTextLayout = { result ->
                            if (result.lineCount > 1 && tightWidth.value == null) {
                                val maxLinePx = (0 until result.lineCount).maxOf { i ->
                                    result.getLineRight(i) - result.getLineLeft(i)
                                }
                                tightWidth.value = with(density) {
                                    kotlin.math.ceil(maxLinePx).toInt().toDp()
                                } + 1.dp
                            }
                        }
                    )
                }
            }
        }
    }
}

                            items(messages, key = { it.id }, contentType = { message -> if (message.type == "join") "room_join_message" else "room_chat_message" }) { message ->
                                if(message.type=="join") {
                                    Column(Modifier.padding(vertical=2.dp).wrapContentWidth().clip(RoundedCornerShape(8.dp)).background(Color.Black.copy(alpha=.30f)).padding(horizontal=12.dp,vertical=4.dp),horizontalAlignment=Alignment.Start,verticalArrangement=Arrangement.spacedBy(2.dp)){
                                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(4.dp), modifier=Modifier.clickable { onSelectMessage(message) }){
                                            FallbackAsyncImage(model=message.senderImage,contentDescription=message.sender,modifier=Modifier.size(24.dp).clip(CircleShape),contentScale=ContentScale.Crop)
                                            Text(message.sender,color=Color.White.copy(alpha=.95f),fontSize=12.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold)
                                            // Official ID image also appears in the black Enter the Room card.
                                            // Keep the same allowlist as the regular room chat messages.
                                            val hasPublicProfileIdImage = message.senderAccountId in setOf("1000", "1001", "1002", "1003", "100002", "100003", "500001", "500002", "500003", "500004", "500005")
                                            if (hasPublicProfileIdImage) {
                                                AsyncImage(model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261101_125212.png", contentDescription = "Official ID", contentScale = ContentScale.Fit, modifier = Modifier.height(16.dp).widthIn(min = 14.dp, max = 22.dp))
                                            }
                                            if (message.senderAccountId == roomOwnerId) {
                                                AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_235537.png", contentDescription="Owner", contentScale = ContentScale.Fit, modifier = Modifier.height(16.dp))
                                            } else if (message.senderAccountId in roomAdminIds) {
                                                AsyncImage(model=ROOM_ADMIN_TAG, contentDescription="Room Admin", contentScale = ContentScale.Fit, modifier=Modifier.height(16.dp))
                                            }
                                            

                                        }
                                        Text("Enter the room",color=Color.White,fontSize=13.sp,fontWeight=FontWeight.Bold, modifier=Modifier.padding(start=2.dp).clickable { onSelectMessage(message) })
                                    }
                                } else if (message.type == "pk_system") {
                                    Column(Modifier.fillMaxWidth().padding(start = 4.dp, end = 82.dp, bottom = 2.dp)) {
                                        Column(Modifier.wrapContentWidth().clip(RoundedCornerShape(12.dp))
                                            .background(Color.Black.copy(alpha = 0.30f))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Box(Modifier.size(22.dp).clip(CircleShape).background(Color(0xFF00C853)), contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.Notifications, contentDescription = "System", tint = Color.White, modifier = Modifier.size(15.dp))
                                                }
                                                Text("System", color = Color(0xFFD1D1D1), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(message.sender, color = Color(0xFFFFD54F), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(message.text, color = Color.White, fontSize = 13.sp, lineHeight = 17.sp)
                                            }
                                        }
                                    }
                                } else NativeMessage(message, roomOwnerId = roomOwnerId, roomAdminIds = roomAdminIds, isCovered = isCovered, onAvatarClick = { onSelectMessage(message) }, onMentionClick = onSelectMention, onCopyMessage = onCopyMessage)
                            }
                            items(kickNotices, key = { it.id }, contentType = { "room_kick_notice" }) { notice ->
                                Column(Modifier.fillMaxWidth().padding(start=4.dp, top=0.dp, end=82.dp, bottom=2.dp)) {
                                    Column(Modifier.wrapContentWidth().clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha=.30f)).padding(horizontal=12.dp, vertical=8.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                                            Box(Modifier.size(24.dp).clip(CircleShape).background(Color(0xFF00C853)), contentAlignment=Alignment.Center) {
                                                Icon(Icons.Default.Notifications, contentDescription="System", tint=Color.White, modifier=Modifier.size(16.dp))
                                            }
                                            Text("System", color=Color(0xFFD1D1D1), fontSize=15.sp, fontWeight=FontWeight.Medium)
                                        }
                                        Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                            FallbackAsyncImage(model=notice.targetImage, contentDescription=notice.targetName, modifier=Modifier.size(22.dp).clip(CircleShape), contentScale=ContentScale.Crop)
                                            Text(notice.targetName, color=Color(0xFFE2C67D), fontSize=13.sp, fontWeight=FontWeight.Bold, maxLines=1, softWrap=false, overflow=TextOverflow.Ellipsis)
                                            Text("are kicked out of Room by", color=Color.White, fontSize=13.sp, maxLines=1, softWrap=false)
                                        }
                                        Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                                            FallbackAsyncImage(model=notice.actorImage, contentDescription=notice.actorName, modifier=Modifier.size(22.dp).clip(CircleShape), contentScale=ContentScale.Crop)
                                            Text(notice.actorName, color=Color(0xFFE2C67D), fontSize=13.sp, fontWeight=FontWeight.Bold, maxLines=1, softWrap=false, overflow=TextOverflow.Ellipsis)
                                            Text("(${notice.actorRole})", color=Color.White, fontSize=13.sp, fontWeight=FontWeight.Normal)
                                        }
                                    }
                                }
                            }
                        }
}

private fun formatMusicTime(seconds: Float): String {
    if (seconds.isNaN() || seconds < 0f) return "0:00"
    val t = seconds.toInt()
    return "${t / 60}:${(t % 60).toString().padStart(2, '0')}"
}


@Composable
private fun RoomInviteSheet(
    roomUsers: List<ActiveUserNative>,
    currentUserId: String,
    roomOwnerId: String,
    onClose: () -> Unit,
    onInvite: (ActiveUserNative) -> Unit
) {
    val context = LocalContext.current
    var countryByUser by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(roomUsers) {
        countryByUser = withContext(Dispatchers.IO) {
            roomUsers.mapNotNull { user ->
                if (user.accountId.isBlank()) return@mapNotNull null
                val country = runCatching {
                    loadRoomProfileCountry(context, user.accountId, user.name, user.image, user.country)
                }.getOrDefault("")
                user.accountId to country
            }.toMap()
        }
    }
    // Reuse the invite list until live room users or the owner actually change.
    // This avoids filtering, de-duplicating and sorting the full list on unrelated
    // room recompositions (voice waves, music progress, chat overlays, etc.).
    val visibleUsers = remember(roomUsers, currentUserId, roomOwnerId) {
        roomUsers.asSequence()
            .filter { it.accountId.isNotBlank() && it.accountId != currentUserId }
            .distinctBy { it.accountId }
            .sortedWith(compareBy<ActiveUserNative> { if (it.accountId == roomOwnerId) 0 else 1 }.thenBy { it.name.lowercase() })
            .toList()
    }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .30f)).clickable { onClose() }, contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(.5f)
                .clip(RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp))
                .background(Color(0xF5000000))
                .clickable(enabled = false) {},
        ) {
            Text("Invite", modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp),
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 13.dp, end = 12.dp, top = 3.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(visibleUsers, key = { it.accountId }) { user ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        FallbackAsyncImage(
                            model = user.image,
                            contentDescription = user.name,
                            modifier = Modifier.size(38.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Column(Modifier.weight(1f).padding(start = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(user.name.ifBlank { "User" }, color = Color.White, fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                if (user.accountId == roomOwnerId) {
                                    AsyncImage(model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_235537.png",
                                        contentDescription = "Owner", contentScale = ContentScale.Fit, modifier = Modifier.height(18.dp).width(40.dp))
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(Modifier.width(18.dp).height(18.dp), contentAlignment = Alignment.Center) {
                                    val flagCountry = countryByUser[user.accountId].orEmpty()
                                    if (flagCountry.isNotBlank()) CountryFlagImage(flagCountry, Modifier.size(18.dp, 12.dp))
                                }
                                Box(Modifier.height(16.dp).width(36.dp), contentAlignment = Alignment.CenterEnd) {
                                    AsyncImage(model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/" + zyoraLevelBadgeAsset(user.level),
                                        contentDescription = "Level", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize(), colorFilter = zyoraLevelColorFilter(user.level))
                                    Text("Lv." + user.level, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, modifier = Modifier.offset(x = 2.dp, y = (-3).dp).padding(end = 5.dp))
                                }
                            }
                        }
                        AsyncImage(
                            model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261107_153857.png",
                            contentDescription = "Invite",
                            modifier = Modifier.padding(start = 8.dp).width(66.dp).height(30.dp).clickable { onInvite(user) },
                            contentScale = ContentScale.Fit
                        )
                    }
                }
                if (visibleUsers.isEmpty()) {
                    item { Text("No active users", modifier = Modifier.fillMaxWidth().padding(18.dp),
                        color = Color.White.copy(alpha = .65f), fontSize = 12.sp, textAlign = TextAlign.Center) }
                }
            }
        }
    }
}

@Composable
private fun RoomSeatInviteDialog(
    inviterName: String,
    inviterImage: String,
    onRefuse: () -> Unit,
    onAccept: () -> Unit
) {
    val raw = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .68f)), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth(.84f).aspectRatio(1475f / 792f), contentAlignment = Alignment.Center) {
            AsyncImage(
                model = raw + "IMG_20261106_001208.png",
                contentDescription = "Mic invitation",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.FillBounds
            )
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).align(Alignment.TopCenter).padding(top = 34.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(13.dp))
                Text(inviterName.ifBlank { "User" }, color = Color.White, fontSize = 17.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(9.dp))
                Row(Modifier.offset(y = (-11).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Text("Invite you to join mic", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(5.dp))
                    AsyncImage(model = raw + "IMG_20261106_001226.png", contentDescription = "Mic",
                        modifier = Modifier.size(23.dp), contentScale = ContentScale.Fit)
                }
            }
            FallbackAsyncImage(
                model = inviterImage,
                contentDescription = "Inviter avatar",
                modifier = Modifier.align(Alignment.TopCenter).offset(y = (-27).dp).size(68.dp).clip(CircleShape),
                contentScale = ContentScale.Crop
            )
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.weight(1f).height(43.dp).clip(RoundedCornerShape(9.dp))
                    .background(Color.White.copy(alpha = .10f)).clickable { onRefuse() }, contentAlignment = Alignment.Center) {
                    Text("Refuse", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.weight(1f).height(43.dp).clip(RoundedCornerShape(9.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFFFFE49A), Color(0xFFD69A36))))
                    .clickable { onAccept() }, contentAlignment = Alignment.Center) {
                    Text("Accept", color = Color(0xFF4B2D08), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable private fun SeatActionSheet(seat:NativeRoomSeat,isOwner:Boolean,isMySeat:Boolean,onDismiss:()->Unit,onTake:()->Unit,onLeave:()->Unit,onMute:()->Unit,onLock:()->Unit,onInvite:()->Unit){
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.30f)).clickable{onDismiss()},contentAlignment=Alignment.BottomCenter){
        Surface(Modifier.fillMaxWidth(),color=Color.White.copy(alpha=.96f),shape=RoundedCornerShape(topStart=12.dp,topEnd=12.dp)){
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(2.dp)){
                if(!seat.occupied && !isMySeat) SeatSheetAction("Take Mic",onClick=onTake)
                if(isMySeat) SeatSheetAction("Leave Seat",onClick=onLeave)
                if(!isMySeat && (isOwner || seat.occupied)) SeatSheetAction(if(seat.muted)"Unmute Seat" else "Mute Seat",onClick=onMute)
                if(isOwner) SeatSheetAction(if(seat.locked)"Unlock Mic" else "Lock Mic",onClick=onLock)
                SeatSheetAction("Invite",onClick=onInvite)
            }
        }
    }
}

@Composable private fun SeatSheetAction(label:String,enabled:Boolean=true,onClick:()->Unit){
    TextButton(onClick=onClick,enabled=enabled,modifier=Modifier.fillMaxWidth().height(44.dp),shape=RoundedCornerShape(10.dp)){ Text(label,color=if(enabled)Color(0xFF171717) else Color.Gray,fontSize=14.sp) }
}

@Composable private fun RoomFooterButton(onClick:()->Unit,description:String,icon:Int,hasUnread:Boolean=false){
    Box(Modifier.size(42.dp).clip(CircleShape).background(Color.Black.copy(alpha=.30f)).clickable(onClick=onClick),contentAlignment=Alignment.Center){
        Image(painterResource(icon),contentDescription=description,modifier=Modifier.size(when(description){"Say Hi Chat"->30.dp;"Emoji"->26.dp;"Message Box Menu"->28.dp;"Apps Menu"->26.dp;else->26.dp}))
        if (hasUnread && description == "Message Box Menu") {
            // Anchor the unread indicator to the mail glyph, not its touch target.
            Box(
                Modifier.align(Alignment.TopEnd)
                    .padding(top = 7.dp, end = 7.dp)
                    .size(8.dp).background(Color(0xFFFF3030), CircleShape)
            )
        }
    }
}

@Composable private fun NativeSeat(seat:NativeRoomSeat,ownerId:String,roomAdminIds:List<String> = emptyList(),isSpeaking:Boolean=seat.speaking,seatSize:Dp=62.dp,onBoundsChanged:(String,Offset)->Unit={_,_->},onClick:()->Unit){
    val waveProgress = if (isSpeaking) {
        val voicePulse = rememberInfiniteTransition(label = "voice-wave")
        voicePulse.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "voice-wave-progress"
        ).value
    } else 0f
    val raw="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"
    
    var showGif by remember(seat.gifTimestamp) { mutableStateOf(seat.gifSrc.isNotBlank()) }
    LaunchedEffect(seat.gifTimestamp) {
        if (seat.gifTimestamp != 0L && seat.gifSrc.isNotBlank()) {
            showGif = true
            kotlinx.coroutines.delay(seat.gifDurationMs.coerceIn(500L, 5000L))
            showGif = false
        } else {
            showGif = false
        }
    }

    Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.width(seatSize).onGloballyPositioned { coordinates ->
        if (coordinates.isAttached && seat.accountId.isNotBlank()) {
            val origin = coordinates.positionInRoot()
            onBoundsChanged(seat.accountId, origin + Offset(coordinates.size.width / 2f, coordinates.size.height / 2f))
        }
    }.clickable(interactionSource = androidx.compose.foundation.interaction.MutableInteractionSource(), indication = null, onClick = onClick)){
        Box(Modifier.size(seatSize),contentAlignment=Alignment.Center){ 
            Canvas(Modifier.fillMaxSize()) {
                val blue = !seat.locked
                val ringBrush = Brush.linearGradient(colors = if(blue) listOf(Color(0xFFD9F7FF),Color(0xFF91E1FF),Color(0xFF4DBFEF),Color(0xFF299DD6),Color(0xFF167DB9)) else listOf(Color(0xFFF3F4F6),Color(0xFFD1D5DB),Color(0xFF9CA3AF),Color(0xFF6B7280),Color(0xFF4B5563)),start=Offset(size.width*100f/512f,size.height*55f/512f),end=Offset(size.width*420f/512f,size.height*460f/512f))
                val radius=size.minDimension*225f/512f
                val center=Offset(size.width/2f,size.height/2f)
                drawCircle(color=if(blue) Color(0xFF55C6F3).copy(alpha=.25f) else Color(0xFF9CA3AF).copy(alpha=.25f),radius=radius+size.minDimension*7.5f/512f,center=center,style=Stroke(width=size.minDimension*15f/512f))
                drawCircle(brush=ringBrush,radius=radius,center=center,style=Stroke(width=size.minDimension*10f/512f))
                val shine = Brush.horizontalGradient(colors=listOf(Color.White.copy(alpha=0f),Color.White.copy(alpha=.75f),Color.White.copy(alpha=.95f),Color.White.copy(alpha=0f)),startX=0f,endX=size.width)
                val topHighlight=Path().apply { moveTo(size.width*98f/512f,size.height*134f/512f); cubicTo(size.width*113f/512f,size.height*108f/512f,size.width*132f/512f,size.height*92f/512f,size.width*153f/512f,size.height*79f/512f); cubicTo(size.width*174f/512f,size.height*67f/512f,size.width*196f/512f,size.height*59f/512f,size.width*218f/512f,size.height*56f/512f) }
                drawPath(topHighlight,shine,style=Stroke(width=size.minDimension*7.5f/512f,cap=StrokeCap.Round))
                val bottomHighlight=Path().apply { moveTo(size.width*207f/512f,size.height*452f/512f); cubicTo(size.width*258f/512f,size.height*466f/512f,size.width*316f/512f,size.height*456f/512f,size.width*361f/512f,size.height*428f/512f); cubicTo(size.width*378f/512f,size.height*417f/512f,size.width*392f/512f,size.height*404f/512f,size.width*404f/512f,size.height*388f/512f) }
                drawPath(bottomHighlight,shine,style=Stroke(width=size.minDimension*7f/512f,cap=StrokeCap.Round))
            }
            if (isSpeaking) {
                // Restore the original white speaking pulse around the avatar.
                Canvas(Modifier.fillMaxSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f }.align(Alignment.Center)) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxRadius = size.minDimension * 0.42f
                    val phases = listOf(
                        waveProgress,
                        (waveProgress + 1f / 3f) % 1f,
                        (waveProgress + 2f / 3f) % 1f
                    )
                    phases.forEach { phase ->
                        val fade = if (phase < 0.82f) 1f else ((1f - phase) / 0.18f).coerceIn(0f, 1f)
                        drawCircle(
                            color = Color.White.copy(alpha = 0.50f * fade),
                            radius = maxRadius * phase,
                            center = center
                        )
                    }
                }
            }
            Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){
                if(seat.locked) AsyncImage(model=raw+"file_0000000015a48211b000ee447a786f7c.png",contentDescription="Locked seat",modifier=Modifier.fillMaxSize(.62f),contentScale=ContentScale.Fit)
                else if(seat.occupied) {
                    // Keep the equipped Store voice wave behind the avatar and drive it
                    // from the exact same live speaking state as the three white circles.
                    if (isSpeaking) {
                        NativeEquippedVoiceWaveOverlay(userId = seat.accountId, modifier = Modifier.requiredSize(seatSize * 1.50f))
                    }
                    FallbackAsyncImage(model=seat.userImage,contentDescription=seat.userName,modifier=Modifier.requiredSize(seatSize + 1.dp).clip(CircleShape),contentScale=ContentScale.Crop)
                    NativeAvatarFrameOverlay(userId=seat.accountId,modifier=Modifier.requiredSize(seatSize + 3.dp).offset(y = (-2).dp), officialHostSizeAdjustment = 3.dp, officialHostOffsetY = 3.dp, gemshineOffsetY = 4.dp, ninjaNeoSizeAdjustment = (-2).dp, gemshineSizeAdjustment = 5.dp, loveBeatSizeAdjustment = 5.dp, mysticWingsSizeAdjustment = 2.dp, mysticWingsOffsetY = 3.dp)
                } else AsyncImage(model=raw+"file_000000003e7482309b7f6e7f2a922160.png",contentDescription="Empty seat",modifier=Modifier.fillMaxSize(.65f),contentScale=ContentScale.Fit)
            }
            
            if(showGif && seat.gifSrc.isNotBlank()) {
                SeatEmojiOverlay(
                    src = seat.gifSrc,
                    seatSize = seatSize,
                    scale = seat.gifScale,
                    onVideoFinished = { showGif = false }
                )
            }
            
            if(seat.muted) Box(Modifier.align(Alignment.BottomEnd).clip(CircleShape).background(Color.White).padding(2.dp)) { Icon(Icons.Default.MicOff,null,tint=Color.Black,modifier=Modifier.size(12.dp)) }
        }
        
        if (seat.occupied && (seat.accountId == ownerId || seat.accountId in roomAdminIds)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                AsyncImage(
                    model = if (seat.accountId == ownerId) "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_235537.png" else ROOM_ADMIN_TAG,
                    contentDescription = if (seat.accountId == ownerId) "Owner" else "Room Admin",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.height(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(seat.userName, color = Color.White.copy(.9f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
        } else {
            Text(if (seat.occupied) seat.userName else seat.number.toString(), color = Color.White.copy(.9f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable private fun NativeMessage(m:NativeRoomMessage, roomOwnerId: String, roomAdminIds: List<String> = emptyList(), isCovered: Boolean = false, onAvatarClick: () -> Unit = {}, onMentionClick: (NativeMention) -> Unit = {}, onCopyMessage: (String) -> Unit = {}){
    val context = LocalContext.current
    var showRoomImagePreview by remember(m.id) { mutableStateOf(false) }
    val profileDb = remember(context) { NativeIndexDatabase(context) }
    var profileTags by remember(m.senderAccountId) { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(m.senderAccountId) {
        if (m.senderAccountId.isNotBlank()) {
            // Room chat renders from the local profile snapshot and the live Socket.IO
            // room payloads. Do not run periodic HTTP profile refreshes while a room is open.
            profileTags = withContext(Dispatchers.IO) {
                runCatching { profileDb.loadProfile(m.senderAccountId) }.getOrNull()
            }
        }
    }

    val isRoomOwnerMessage = m.senderAccountId == roomOwnerId
    val isCoreOfficial = m.senderAccountId == "100002" || m.senderAccountId == "100003"
    val isNewOfficial = m.senderAccountId in setOf("1000", "1001", "1002", "1003")
    val isRedOfficial = m.senderAccountId == "500001"
    val is500002Official = m.senderAccountId in setOf("500002", "500003", "500004", "500005", "500005")
    
    val officialHeadTag = !is500002Official && (isCoreOfficial || profileTags?.optBoolean("officialHeadTag", false) == true)
    val officialTag = isCoreOfficial || isNewOfficial || isRedOfficial || is500002Official || profileTags?.optBoolean("officialTag", false) == true
    val adminTag = !is500002Official && (isCoreOfficial || profileTags?.optBoolean("adminTag", false) == true)
    val serviceTag = !is500002Official && (isCoreOfficial || profileTags?.optBoolean("serviceTag", false) == true || profileTags?.optBoolean("csTag", false) == true)
    val hostTag = !is500002Official && (isCoreOfficial || profileTags?.optBoolean("hostTag", false) == true || profileTags?.optBoolean("isHost", false) == true)
    val coinSellerTag = !is500002Official && (isCoreOfficial || profileTags?.optBoolean("coinSellerTag", false) == true || profileTags?.optBoolean("coinSeller", false) == true || profileTags?.optBoolean("sellerTag", false) == true)
    val showPurpleIdImage = isCoreOfficial || isNewOfficial || isRedOfficial || is500002Official
    
    Row(Modifier.fillMaxWidth().padding(vertical=2.dp),verticalAlignment=Alignment.Top,horizontalArrangement=Arrangement.Start){
        val cachedName = profileTags?.let { profile -> sequenceOf("name", "displayName", "userName").map { profile.optString(it, "") }.firstOrNull { it.isNotBlank() && it != "null" } }.orEmpty()
        val cachedImage = profileTags?.let { profile -> sequenceOf("image", "dp", "photo", "photoURL", "photoUrl", "avatar", "avatarUrl", "profileImage", "profileImageUrl", "profile_image", "imageUrl", "picture").map { profile.optString(it, "") }.firstOrNull { it.isNotBlank() && it != "null" } }.orEmpty()
        FallbackAsyncImage(model=cachedImage.ifBlank { m.senderImage.ifBlank { ZYORA_DEFAULT_AVATAR_URL } },contentDescription=cachedName.ifBlank { m.sender },modifier=Modifier.padding(top=2.dp).size(28.dp).clip(CircleShape).border(1.dp, Color.White.copy(alpha=.1f), CircleShape).clickable(onClick = onAvatarClick),contentScale=ContentScale.Crop)
        
        Column(Modifier.padding(start=8.dp).fillMaxWidth(.75f),verticalArrangement=Arrangement.spacedBy(2.dp)){
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)){
                Text(cachedName.ifBlank { m.sender },color=Color.White.copy(alpha=.9f),fontSize=12.sp,lineHeight=13.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                
                // Keep the Official ID image directly beside the sender name.
                // The existing official-account allowlist remains the only trigger;
                // ordinary users and unrelated room-role badges are unchanged.
                if (showPurpleIdImage) {
                    AsyncImage(model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261101_125212.png", contentDescription = "Official ID", contentScale = ContentScale.Fit, modifier = Modifier.height(16.dp).widthIn(min = 14.dp, max = 22.dp))
                }
                if (isRoomOwnerMessage || m.senderAccountId in roomAdminIds) {
                    AsyncImage(model = if (m.senderAccountId in roomAdminIds) ROOM_ADMIN_TAG else "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_235537.png", contentDescription = if (m.senderAccountId in roomAdminIds) "Room Admin" else "Owner", contentScale = ContentScale.Fit, modifier = Modifier.height(16.dp))
                }

            }
            if (officialHeadTag || officialTag || adminTag) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)){
                    if(officialHeadTag) AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_000000005c388246a5d95dba880d7eb9.png",contentDescription="Official Head",contentScale=ContentScale.Fit,modifier=Modifier.height(20.dp).widthIn(max=68.dp))
                    if(officialTag) AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_102250.png",contentDescription="Official",contentScale=ContentScale.Fit,modifier=Modifier.height(18.dp).widthIn(max=60.dp))
                    if(adminTag) AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_114117.png",contentDescription="Admin",contentScale=ContentScale.Fit,modifier=Modifier.height(16.dp).widthIn(max=56.dp))
                }
            }
            if (serviceTag || hostTag || coinSellerTag) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)){
                    if(serviceTag) AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261027_102207.png",contentDescription="Service / CS",contentScale=ContentScale.Fit,modifier=Modifier.height(16.dp).widthIn(max=56.dp))
                    if(hostTag) AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261028_154914.png",contentDescription="Host",contentScale=ContentScale.Fit,modifier=Modifier.height(16.dp).widthIn(max=56.dp))
                    if(coinSellerTag) AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261028_110222.png",contentDescription="Coin Seller",contentScale=ContentScale.Fit,modifier=Modifier.height(16.dp).widthIn(max=56.dp))
                }
            }
            if (m.type == "gift" && m.imageUrl.isNotBlank()) {
                NativeChatBubbleMessage(
                    userId = m.senderAccountId,
                    modifier = Modifier.align(Alignment.Start)
                        .twoSecondLongPress { if (m.text.isNotBlank()) onCopyMessage(m.text) }
                ) {
                    Column(Modifier.padding(horizontal=10.dp, vertical=8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(m.text, color=Color.White.copy(alpha=.92f), fontSize=11.sp, fontWeight=FontWeight.SemiBold)
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                                AsyncImage(
                                    model = m.imageUrl,
                                    contentDescription = "Gift",
                                    modifier = Modifier
                                        .size(54.dp)
                                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                        .drawWithContent {
                                            drawContent()
                                            val edgeFade = 0.12f
                                            drawRect(
                                                brush = Brush.horizontalGradient(
                                                    0f to Color.Transparent,
                                                    edgeFade to Color.White,
                                                    (1f - edgeFade) to Color.White,
                                                    1f to Color.Transparent
                                                ),
                                                blendMode = BlendMode.DstIn
                                            )
                                            drawRect(
                                                brush = Brush.verticalGradient(
                                                    0f to Color.Transparent,
                                                    edgeFade to Color.White,
                                                    (1f - edgeFade) to Color.White,
                                                    1f to Color.Transparent
                                                ),
                                                blendMode = BlendMode.DstIn
                                            )
                                        },
                                    contentScale = ContentScale.Fit
                                )
                                if (m.giftMultiplier > 1) {
                                    Text("×${m.giftMultiplier}", color=Color.White, fontSize=13.sp, fontWeight=FontWeight.Bold)
                                }
                            }
                            if (m.giftWinAmount > 0L) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text("Win", color = Color(0xFFFFEB3B), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    AsyncImage(
                                        model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000e56882119c217d508b6733dc.png",
                                        contentDescription = "Coins",
                                        modifier = Modifier.size(13.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                    Text(
                                        text = "%,d".format(m.giftWinAmount),
                                        color = Color(0xFFFFEB3B),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (m.type == "image" && m.imageUrl.isNotBlank()) {
                AsyncImage(model = m.imageUrl, contentDescription = "Room shared image",
                    modifier = Modifier.widthIn(max = 140.dp).heightIn(max = 140.dp)
                        .clip(RoundedCornerShape(12.dp)).clickable { showRoomImagePreview = true },
                    contentScale = ContentScale.Crop)
                LaunchedEffect(isCovered) {
                    if (isCovered) showRoomImagePreview = false
                }
                if (!isCovered && showRoomImagePreview) {
                    Dialog(onDismissRequest = { showRoomImagePreview = false },
                        properties = DialogProperties(usePlatformDefaultWidth = false)) {
                        Box(Modifier.fillMaxSize().background(Color.Black)) {
                            AsyncImage(model = m.imageUrl, contentDescription = "Image preview",
                                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            IconButton(onClick = { showRoomImagePreview = false },
                                modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 8.dp, top = 6.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Close image", tint = Color.White)
                            }
                        }
                    }
                }
            } else NativeChatBubbleMessage(
                userId = m.senderAccountId,
                modifier = Modifier.align(Alignment.Start)
                    .twoSecondLongPress { if (m.text.isNotBlank()) onCopyMessage(m.text) }
            ) {
                Box(
                    Modifier
                        .widthIn(max = 212.dp)
                        .padding(horizontal = 2.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (m.mentions.isEmpty()) {
                        Text(
                            text = m.text,
                            color = Color.White,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            softWrap = true,
                            textAlign = TextAlign.Center
                        )
                    } else {
                        val annotated = androidx.compose.ui.text.buildAnnotatedString {
                            var cursor = 0
                            val matches = m.mentions.mapNotNull { mention ->
                                val start = m.text.indexOf("@${mention.name}")
                                if (start >= 0) Triple(start, start + mention.name.length + 1, mention) else null
                            }.sortedBy { it.first }
                            matches.forEach { (start, end, mention) ->
                                if (start < cursor) return@forEach
                                append(m.text.substring(cursor, start))
                                pushStringAnnotation(tag = "room-mention", annotation = mention.accountId)
                                pushStyle(androidx.compose.ui.text.SpanStyle(color = Color(0xFFE2C67D), fontWeight = FontWeight.SemiBold))
                                append(m.text.substring(start, end))
                                pop()
                                pop()
                                cursor = end
                            }
                            if (cursor < m.text.length) append(m.text.substring(cursor))
                        }
                        androidx.compose.foundation.text.ClickableText(
                            text = annotated,
                            style = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center),
                            onClick = { offset ->
                                val account = annotated.getStringAnnotations("room-mention", offset, offset).firstOrNull()?.item
                                m.mentions.firstOrNull { it.accountId == account }?.let(onMentionClick)
                            }
                        )
                    }
                }
            }
        }
    }
}
@Composable private fun RoomExitMenu(onKeep:()->Unit,onExit:()->Unit,onDismiss:()->Unit){
    val raw="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"
    Box(Modifier.fillMaxSize().background(Color.Transparent).clickable{onDismiss()},contentAlignment=Alignment.TopCenter){
        Box(modifier = Modifier.fillMaxWidth().height(48.percentHeight).background(Brush.verticalGradient(listOf(Color.Black,Color.Black,Color.Black.copy(alpha=.5f),Color.Transparent))).clickable(enabled=false){})
        Column(modifier = Modifier.fillMaxWidth().height(32.percentHeight),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
            Row(Modifier.fillMaxWidth().padding(horizontal=42.dp).offset(y=(-4).dp),horizontalArrangement=Arrangement.spacedBy(64.dp),verticalAlignment=Alignment.CenterVertically){
                Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.weight(1f)){
                    AsyncImage(model=raw+"IMG_20261002_113229.png",contentDescription="Keep",modifier=Modifier.size(67.dp).clickable{onKeep()},contentScale=ContentScale.Fit)
                    Text("Keep",color=Color.White,fontSize=14.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
                Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(8.dp),modifier=Modifier.weight(1f)){
                    AsyncImage(model=raw+"IMG_20261002_113213.png",contentDescription="Exit",modifier=Modifier.size(67.dp).clickable{onExit()},contentScale=ContentScale.Fit)
                    Text("Exit",color=Color.White,fontSize=14.sp,fontWeight=androidx.compose.ui.text.font.FontWeight.SemiBold)
                }
            }
        }
    }
}

private val Int.percentHeight: androidx.compose.ui.unit.Dp
    @Composable get() = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * this / 100

@Composable private fun MemberSheet(seat:NativeRoomSeat,onClose:()->Unit)=SimpleSheet("Member",onClose){
    FallbackAsyncImage(model=seat.userImage,contentDescription=null,modifier=Modifier.size(76.dp).clip(CircleShape),contentScale=ContentScale.Crop)
    Text(seat.userName,color=Color.White,fontSize=17.sp);if (seat.accountId in setOf("500002", "500003", "500004", "500005", "500005")) { Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(3.dp)) { AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261101_125212.png",contentDescription="Purple ID Badge",contentScale=ContentScale.Fit,modifier=Modifier.height(18.dp).widthIn(max=28.dp)); Text(seat.accountId,color=Color.White.copy(.65f),fontSize=12.sp) } } else Text("ID: "+seat.accountId,color=Color.White.copy(.65f),fontSize=12.sp)
}

@Composable private fun GamesSheet(onClose:()->Unit,onWildParty:()->Unit,onDragonBattle:()->Unit,onLucky777:()->Unit,onFruitRottle:()->Unit){
    val wildIconUrl="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_000000009d808211b8ffb7c2183b4ef5.png"
    val lucky777IconUrl="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261127_231318.png"
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha=.30f)).clickable{onClose()},contentAlignment=Alignment.BottomCenter){
        Surface(Modifier.fillMaxWidth().clickable(enabled=false){},color=Color.Black.copy(alpha=0.92f),shape=RoundedCornerShape(topStart=15.dp,topEnd=15.dp)){
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start=16.dp,end=16.dp,top=12.dp,bottom=24.dp)){
                Text("Games",color=Color.White,fontSize=16.sp,fontWeight=FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
                Row(modifier=Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.Top){
                    // Column 1: Wild Party
                    Column(Modifier.weight(1f).clickable{onWildParty()},horizontalAlignment=Alignment.CenterHorizontally){
                        AsyncImage(model=wildIconUrl,contentDescription="Wild party",modifier=Modifier.size(56.dp),contentScale=ContentScale.Fit)
                        Spacer(Modifier.height(2.dp))
                        Text("Wild party",color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Bold,maxLines=1,softWrap=false)
                    }
                    // Column 2: Dragon Battle
                    Box(Modifier.weight(1f),contentAlignment=Alignment.TopCenter){ DragonBattleGameItem(onClick=onDragonBattle) }
                    Column(Modifier.weight(1f).clickable{onLucky777()},horizontalAlignment=Alignment.CenterHorizontally){
                        AsyncImage(model=lucky777IconUrl,contentDescription="Lucky 777",modifier=Modifier.size(56.dp),contentScale=ContentScale.Fit)
                        Spacer(Modifier.height(2.dp))
                        Text("Lucky 777",color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Bold,maxLines=1,softWrap=false)
                    }
                    // Column 4: Fruit Rottle
                    Column(Modifier.weight(1f).clickable{onFruitRottle()},horizontalAlignment=Alignment.CenterHorizontally){
                        AsyncImage(model="https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261129_140756.png",contentDescription="Fruit Rottle",modifier=Modifier.size(56.dp),contentScale=ContentScale.Fit)
                        Spacer(Modifier.height(2.dp))
                        Text("Fruit Rottle",color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Bold,maxLines=1,softWrap=false)
                    }
                }
            }
        }
    }
}

@Composable private fun SimpleSheet(title:String,onClose:()->Unit,content: @Composable () -> Unit){
    Box(Modifier.fillMaxSize().background(Color.Black.copy(.42f)).clickable{onClose()},contentAlignment=Alignment.BottomCenter){
        Surface(Modifier.fillMaxWidth().clickable(enabled=false){},color=Color(0xFF171717),shape=RoundedCornerShape(topStart=22.dp,topEnd=22.dp)){
            Column(Modifier.padding(18.dp).navigationBarsPadding()){
                Row(verticalAlignment=Alignment.CenterVertically){Text(title,color=Color.White,fontSize=18.sp,modifier=Modifier.weight(1f));IconButton(onClick=onClose){Icon(Icons.Default.Close,null,tint=Color.White)}}
                content();Spacer(Modifier.height(18.dp))
            }
        }
    }
}

private fun roomCountryFlag(country: String): String {
    val value = country.trim()
    return when {
        value.contains("india", true) || value.contains("🇮🇳") -> "🇮🇳"
        value.contains("singapore", true) || value.contains("🇸🇬") -> "🇸🇬"
        value.contains("pakistan", true) || value.contains("🇵🇰") -> "🇵🇰"
        value.contains("usa", true) || value.contains("united states", true) || value.contains("🇺🇸") -> "🇺🇸"
        value.contains("south africa", true) || value.contains("🇿🇦") -> "🇿🇦"
        value.contains("turkey", true) || value.contains("türkiye", true) || value.contains("🇹🇷") -> "🇹🇷"
        value.isBlank() -> ""
        else -> countryFlag(value)
    }
}
