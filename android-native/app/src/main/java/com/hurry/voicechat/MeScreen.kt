package com.hurry.voicechat

import android.content.Context
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import android.content.ContextWrapper
import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.google.firebase.auth.FirebaseAuth
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit
import java.net.HttpURLConnection
import java.net.URL
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter

private const val RAW_ME = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"

private data class MeMenu(val label: String, val asset: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeScreen(onOpen: (String) -> Unit = {}, onPublicProfile: (RoomProfileUser) -> Unit = {}, languageCode: String = "en") {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE) }
    val uid = prefs.getString("uid", "") ?: ""
    var showCdKeySheet by remember { mutableStateOf(false) }
    var cdKeyInput by remember { mutableStateOf("") }
    var cdKeyAction by remember(uid) {
        mutableStateOf(if (prefs.getBoolean("cd_key_apply_used_$uid", false)) "Exchange" else "Apply")
    }
    var cdKeyBusy by remember { mutableStateOf(false) }
    val cdKeyScope = rememberCoroutineScope()

    // CD-Key status is restored from the authenticated Home Socket.IO snapshot
    // and kept in local prefs; no repeated status GET.
    SideEffect {
        var currentContext: Context = context
        while (currentContext !is Activity && currentContext is ContextWrapper) {
            currentContext = currentContext.baseContext
        }
        if (currentContext is Activity) {
            currentContext.window.statusBarColor = android.graphics.Color.TRANSPARENT
            currentContext.window.isStatusBarContrastEnforced = false
        }
    }
    
    val email = prefs.getString("email", "") ?: ""
    // Never read the on-device profile database during composition: disk I/O here
    // blocks the main thread on every first Me-tab composition.
    var cachedProfile by remember(uid) { mutableStateOf<JSONObject?>(null) }
    var meProfileReady by remember(uid) { mutableStateOf(false) }
    LaunchedEffect(uid) {
        try {
            cachedProfile = withContext(Dispatchers.IO) {
                runCatching { NativeIndexDatabase(context).loadProfile(uid) }.getOrNull()
            }
        } finally {
            meProfileReady = true
        }
    }
    var name by remember(uid, email, cachedProfile) {
        mutableStateOf(
            cachedProfile?.optString("name")?.takeIf { it.isNotBlank() && it != "null" && it.lowercase() !in listOf("guest","user","null","undefined") }
                ?: prefs.getString("name", "")?.takeIf { it.isNotBlank() && it.lowercase() !in listOf("guest","user","null","undefined") }
                ?: email.substringBefore("@").takeIf { it.isNotBlank() }
                ?: ""
        )
    }
    var photo by remember(uid, cachedProfile) {
        mutableStateOf(
            sequenceOf("image", "dp", "photo", "photoURL", "photoUrl", "avatar", "avatarUrl", "profileImage", "profileImageUrl", "profile_image", "imageUrl", "picture").map { key -> cachedProfile?.optString(key, "").orEmpty().trim().ifBlank { prefs.getString(key, "").orEmpty().trim() } }.firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }.orEmpty()
        )
    }
    val savedAccount = prefs.getString("accountNumber", null)?.takeIf { it.isNotBlank() }
        ?: prefs.getString("accountId", "") ?: ""
    val assignedSpecialId = cachedProfile?.optString("vipId", "").orEmpty().trim().takeIf {
        it.matches(Regex("\\d{1,20}")) &&
            (cachedProfile?.optLong("vipIdExpiresAt", 0L) ?: 0L).let { expiry -> expiry == 0L || expiry > System.currentTimeMillis() } &&
            cachedProfile?.optBoolean("vipIdBadge", false) == true
    }
    val account = assignedSpecialId ?: savedAccount.ifBlank { nativeMeAccountNumber(uid) }
    // Seller status must use the real account number, never the temporary VIP display ID.
    val sellerAccountId = savedAccount.ifBlank { nativeMeAccountNumber(uid) }
    val visitorUserId = prefs.getString("accountId", "").orEmpty().ifBlank { uid }
    val levelAccountId = prefs.getString("accountId", "").orEmpty().ifBlank { savedAccount }.ifBlank { uid }
    var authoritativeLevel by remember(uid, levelAccountId) { mutableIntStateOf(-1) }
    // Keep the seller flag stable while the rest of the profile refreshes.
    // Its authoritative value is loaded by the lightweight seller-status endpoint.
    var sellerCenterActive by remember(uid) { mutableStateOf(false) }
    var sellerStatusAuthoritative by remember(uid) { mutableStateOf(false) }
    // Keep SQLite reads off the Compose/main thread. The previous remember{} call
    // opened NativeIndexDatabase during composition and could stall the Me tab.
    var visitorCount by remember(visitorUserId, uid) { mutableIntStateOf(0) }
    var fansCount by remember(uid) { mutableIntStateOf(0) }
    var friendsCount by remember(uid) { mutableIntStateOf(0) }
    var followingCount by remember(uid) { mutableIntStateOf(0) }
    var followCountsReady by remember(uid) { mutableStateOf(false) }
    val visitorIdentityAliases = remember(visitorUserId, uid) { setOf(visitorUserId, uid, prefs.getString("id", "").orEmpty()).filter { it.isNotBlank() }.toSet() }
    // Restore persisted totals immediately, then reconcile using the canonical
    // MongoDB follow graph. Older accounts may have edges under either accountId or Firebase UID.
    LaunchedEffect(uid, visitorUserId) {
        val identities = listOf(visitorUserId, uid, prefs.getString("id", "").orEmpty())
            .map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val cached = withContext(Dispatchers.IO) {
            identities.mapNotNull { SocialFollowApi.cachedSnapshot(context, it) }
        }
        if (cached.isNotEmpty()) {
            fansCount = cached.maxOf { it.followers }.coerceAtLeast(0)
            followingCount = cached.maxOf { it.followingCount }.coerceAtLeast(0)
        }
        if (identities.isEmpty()) {
            followCountsReady = true
            return@LaunchedEffect
        }
        // The account number is the canonical identity. A valid zero is authoritative:
        // never take max() across UID/account aliases, which can combine stale snapshots
        // and make Me disagree with the Followers/Following lists.
        val authoritative = withContext(Dispatchers.IO) {
            val primary = identities.firstOrNull()?.let { SocialFollowApi.snapshot(context, it, it) }
            if (primary != null) primary else identities.drop(1).firstNotNullOfOrNull { identity ->
                SocialFollowApi.snapshot(context, identity, identity)
            }
        }
        if (authoritative != null) {
            fansCount = authoritative.followers.coerceAtLeast(0)
            followingCount = authoritative.followingCount.coerceAtLeast(0)
            withContext(Dispatchers.IO) {
                identities.firstOrNull()?.let { SocialFollowApi.cacheSnapshot(context, it, authoritative) }
            }
        }
        followCountsReady = true
    }
    // Instagram-style live Followers / Following only.
    // follow_updated arrives after MongoDB commit → update counts on the main
    // thread immediately. No fans/friends, no extra HTTP, no UI change.
    DisposableEffect(uid, visitorUserId) {
        val identities = listOf(
            visitorUserId,
            uid,
            prefs.getString("id", "").orEmpty(),
            prefs.getString("accountId", "").orEmpty()
        ).map { it.trim() }.filter { it.isNotBlank() }.distinct().toSet()
        if (identities.isEmpty()) return@DisposableEffect onDispose { }
        val options = IO.Options().apply {
            transports = arrayOf("websocket")
            reconnection = true
            reconnectionAttempts = Int.MAX_VALUE
        }
        val socket = SocketIOConfig.acquireSharedSocket("core-events", options)
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        val listener = Emitter.Listener { args ->
            val event = args.firstOrNull() as? JSONObject ?: return@Listener
            fun matches(field: String, aliasesField: String): Boolean {
                if (event.optString(field).trim() in identities) return true
                val aliases = event.optJSONArray(aliasesField) ?: return false
                return (0 until aliases.length()).any { aliases.optString(it).trim() in identities }
            }
            val iAmTarget = matches("targetUid", "targetAliases")
            val iAmFollower = matches("followerId", "followerAliases")
            if (!iAmTarget && !iAmFollower) return@Listener
            // Instant count update (same path Public/Room already use).
            mainHandler.post {
                if (iAmTarget && event.has("followers")) {
                    fansCount = event.optInt("followers").coerceAtLeast(0)
                }
                if (iAmFollower && event.has("followingCount")) {
                    followingCount = event.optInt("followingCount").coerceAtLeast(0)
                }
            }
            val primary = identities.firstOrNull().orEmpty()
            if (primary.isNotBlank()) {
                cdKeyScope.launch(Dispatchers.IO) {
                    val snap = SocialFollowSnapshot(
                        followers = if (iAmTarget) event.optInt("followers", fansCount) else fansCount,
                        followingCount = if (iAmFollower) event.optInt("followingCount", followingCount) else followingCount,
                        friends = 0,
                        isFollowing = false
                    )
                    SocialFollowApi.cacheSnapshot(context, primary, snap)
                    // Keep only Followers + Following list caches in sync.
                    if (iAmFollower) SocialFollowApi.applyFollowEvent(context, primary, "following", event)
                    if (iAmTarget) SocialFollowApi.applyFollowEvent(context, primary, "fans", event)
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
    // Restore the last known social totals immediately, then reconcile from the
    // authoritative follow graph. Me previously initialized these counters to
    // zero but never populated them, so existing relationships appeared as 0.
    LaunchedEffect(visitorUserId) {
        if (visitorUserId.isBlank()) {
            visitorCount = 0
        } else {
            val cachedTotal = withContext(Dispatchers.IO) {
                val db = NativeIndexDatabase(context)
                val entries = db.loadProfile("visitor_history:" + visitorUserId + ":received")
                    ?.optJSONArray("visitors") ?: org.json.JSONArray()
                (0 until entries.length()).sumOf { index ->
                    entries.optJSONObject(index)?.optInt("viewCount", 1)?.coerceAtLeast(1) ?: 0
                }
            }
            visitorCount = cachedTotal
        }
    }
