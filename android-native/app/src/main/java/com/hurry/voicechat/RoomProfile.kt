package com.hurry.voicechat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.socket.client.IO
import io.socket.emitter.Emitter

// --- Helper Data Classes & Functions ---

typealias RoomProfileUser = RoomUser

data class RoomUser(
    val id: String? = null,
    val uid: String? = null,
    val accountId: String? = null,
    val name: String = "User",
    val image: String = "",
    val gender: String = "",
    val age: Int = 0,
    val country: String = "",
    val countryCode: String = "",
    val level: Int = 0,
    val flag: String = "",
    val bio: String = "",
    val followers: Int = 0,
    val isFollowing: Boolean = false,
    val isOnline: Boolean = true,
    val isInSeat: Boolean = false,
    val isMuted: Boolean = false,
    val isSelfMuted: Boolean = false,
    val isLocked: Boolean = false,
    // Public-profile assets and badges; defaults preserve existing room-profile callers.
    val coverPhoto: String? = null,
    val officialHeadTag: Boolean? = null,
    val officialTag: Boolean? = null,
    val adminTag: Boolean? = null,
    val serviceTag: Boolean? = null,
    val coinSellerTag: Boolean? = null,
    val vipTag: Boolean? = null,
    val premiumTag: Boolean? = null
)

fun generateStableId(input: String): String {
    return input // Placeholder for your actual hash/id generation logic
}

// --- Shader Placeholders ---
// Note: Actual WebGL shaders require GLSurfaceView or AGSL (RuntimeShader) in Android.
// We use these placeholders where you can integrate ExoPlayer/SVGA or ColorMatrix filters later.

@Composable
fun GreenColorRemovalShader(imageSrc: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = imageSrc,
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Fit
    )
}

@Composable
fun WhiteColorRemovalShader(imageSrc: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = imageSrc,
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Fit
    )
}

@Composable
private fun OfficialBorderWithGlassShine(
    imageUrl: String,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "officialBorderGlassShine")
    val shineProgress by infiniteTransition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "officialBorderGlassShineProgress"
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = imageUrl,
            contentDescription = "Official room profile border",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight(align = Alignment.CenterVertically, unbounded = true)
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    val w = size.width
                    val h = size.height
                    if (w > 0f && h > 0f) {
                        val sweepCenterX = w * shineProgress
                        val bandHalfWidth = w * 0.12f
                        val tiltOffset = h * 0.42f

                        // Real glass glossy specular highlight clipped strictly to the border image pixels
                        drawRect(
                            brush = Brush.linearGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.22f to Color(0x18FFFFFF),
                                    0.42f to Color(0x58FFF8E7),
                                    0.50f to Color(0xB8FFFFFF),
                                    0.58f to Color(0x48FFF3D6),
                                    0.78f to Color(0x14FFFFFF),
                                    1.00f to Color.Transparent
                                ),
                                start = Offset(sweepCenterX - bandHalfWidth, 0f),
                                end = Offset(sweepCenterX + bandHalfWidth + tiltOffset, h)
                            ),
                            blendMode = BlendMode.SrcAtop
                        )

                        // Thin secondary crystal glint trailing behind the main glass sweep
                        val trailCenterX = sweepCenterX - (w * 0.085f)
                        val trailHalfWidth = w * 0.03f
                        drawRect(
                            brush = Brush.linearGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.50f to Color(0x50FFFFFF),
                                    1.00f to Color.Transparent
                                ),
                                start = Offset(trailCenterX - trailHalfWidth, 0f),
                                end = Offset(trailCenterX + trailHalfWidth + tiltOffset, h)
                            ),
                            blendMode = BlendMode.SrcAtop
                        )
                    }
                }
        )
    }
}

private fun DrawScope.drawOfficialBrushWordmark(
    left: Float,
    top: Float,
    targetWidth: Float
) {
    // Normalized design box: 328 x 106 (matches dry-brush OFFICIAL artwork)
    val baseW = 328f
    val scale = targetWidth / baseW

    val mainPath = Path().apply {
        // Large slanted dry-brush 'O' (thick bottom-left arc, sweeping upper-right)
        moveTo(49f, 11f)
        cubicTo(65f, 12f, 66f, 44f, 49f, 72f)
        cubicTo(35f, 95f, 14f, 102f, 8f, 83f)
        cubicTo(2f, 63f, 19f, 21f, 45f, 12f)

        // First 'F'
        moveTo(87f, 34f)
        lineTo(66f, 93f)
        moveTo(79f, 35f)
        cubicTo(95f, 30f, 109f, 26f, 125f, 22f)
        moveTo(75f, 60f)
        lineTo(106f, 50f)

        // Second 'F'
        moveTo(126f, 26f)
        lineTo(106f, 86f)
        moveTo(118f, 26f)
        cubicTo(134f, 21f, 148f, 18f, 163f, 15f)
        moveTo(116f, 54f)
        lineTo(146f, 45f)

        // 'I'
        moveTo(174f, 20f)
        lineTo(154f, 80f)

        // 'C'
        moveTo(222f, 22f)
        cubicTo(204f, 16f, 186f, 34f, 182f, 58f)
        cubicTo(180f, 78f, 198f, 82f, 218f, 68f)

        // 'I'
        moveTo(244f, 16f)
        lineTo(224f, 76f)

        // 'A'
        moveTo(274f, 14f)
        lineTo(244f, 78f)
        moveTo(276f, 15f)
        lineTo(272f, 78f)

        // 'L'
        moveTo(306f, 11f)
        lineTo(282f, 73f)
        lineTo(324f, 57f)

        // Signature dry-brush crossbar slashing across A and right through L
        moveTo(256f, 49f)
        lineTo(324f, 26f)
    }

    // Secondary bristle pass for dry-brush feathered texture
    val bristlePath = Path().apply {
        // Outer O bristle loop & inner split
        moveTo(52f, 15f)
        cubicTo(68f, 20f, 66f, 52f, 48f, 76f)
        cubicTo(34f, 96f, 12f, 100f, 11f, 78f)
        moveTo(16f, 42f)
        cubicTo(12f, 58f, 16f, 72f, 24f, 78f)

        // F1 & F2 feathered tips
        moveTo(82f, 32f)
        lineTo(128f, 20f)
        moveTo(77f, 63f)
        lineTo(112f, 52f)
        moveTo(122f, 24f)
        lineTo(166f, 14f)
        moveTo(118f, 57f)
        lineTo(151f, 46f)

        // Vertical bristle streaks
        moveTo(89f, 38f)
        lineTo(69f, 95f)
        moveTo(129f, 30f)
        lineTo(109f, 89f)
        moveTo(177f, 24f)
        lineTo(157f, 83f)
        moveTo(247f, 20f)
        lineTo(227f, 79f)

        // A-L slash & L foot bristle trails
        moveTo(252f, 53f)
        lineTo(328f, 29f)
        moveTo(286f, 76f)
        lineTo(328f, 60f)
    }

    val brushGradient = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color(0xFFFF5933),
            0.28f to Color(0xFFF22814),
            0.58f to Color(0xFFD6190E),
            0.84f to Color(0xFF9E0F0A),
            1.00f to Color(0xFF700807)
        ),
        start = Offset(0f, 20f),
        end = Offset(baseW, 75f)
    )

    val bristleGradient = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color(0xCCFF7A4D),
            0.40f to Color(0xB8F02B16),
            0.80f to Color(0xA6960D09),
            1.00f to Color(0x80630606)
        ),
        start = Offset(0f, 15f),
        end = Offset(baseW, 80f)
    )

    withTransform({
        translate(left = left, top = top)
        scale(scaleX = scale, scaleY = scale, pivot = Offset.Zero)
        rotate(degrees = -5f, pivot = Offset(baseW * 0.5f, 53f))
    }) {
        // Subtle dark crimson depth shadow underneath so brush strokes stand out on glossy red
        withTransform({ translate(left = 2.6f, top = 3.4f) }) {
            drawPath(
                path = mainPath,
                color = Color(0x523B0202),
                style = Stroke(width = 11.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }

        // Soft warm fiery halo behind brush strokes
        drawPath(
            path = mainPath,
            color = Color(0x38FF7340),
            style = Stroke(width = 13.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Core bold calligraphic strokes
        drawPath(
            path = mainPath,
            brush = brushGradient,
            style = Stroke(width = 8.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Dry-brush bristle texture streaks
        drawPath(
            path = bristlePath,
            brush = bristleGradient,
            style = Stroke(width = 3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // Crisp highlight sheen along the left/upper fiery strokes
        withTransform({ translate(left = -1.1f, top = -1.1f) }) {
            drawPath(
                path = mainPath,
                brush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0x66FFA67A),
                        0.45f to Color(0x2EFF5E3A),
                        1.00f to Color.Transparent
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(baseW * 0.72f, 90f)
                ),
                style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}


internal suspend fun loadRoomProfileCountry(
    context: Context,
    accountId: String,
    name: String,
    image: String,
    fallbackCountry: String = ""
): String {
    if (accountId.trim() == "1001") return "Singapore"
    if (accountId.isBlank()) return fallbackCountry
    val remote = runCatching {
        ProfilePersistence.loadLevelProfile(TargetUser(
            id = accountId, uid = accountId, accountId = accountId,
            name = name, image = image, country = fallbackCountry
        ))
    }.getOrNull()
    return sequenceOf(
        remote?.optString("country", ""),
        remote?.optString("countryName", ""),
        remote?.optString("countryCode", ""),
        remote?.optString("country_code", ""),
        remote?.optString("flag", ""),
        remote?.optString("nationality", ""),
        remote?.optString("location", ""),
        fallbackCountry
    ).map { it?.trim().orEmpty() }.firstOrNull { it.isNotBlank() && it != "null" }.orEmpty()
}

// --- Main RoomProfile Component ---

@Composable
fun RoomProfile(
    user: RoomUser,
    isCurrentUser: Boolean = false,
    isRoomOwner: Boolean = false,
    canModerate: Boolean = false,
    onClose: () -> Unit,
    onCopyId: () -> Unit = {},
    onLeaveSeat: () -> Unit = {},
    onMention: (String, String) -> Unit = { _, _ -> },
    onFollow: () -> Unit = {},
    onMessage: () -> Unit = {},
    onThirdAction: () -> Unit = {},
    onOpenPublicProfile: (RoomUser) -> Unit = {},
    onMute: () -> Unit = {},
    onLock: () -> Unit = {},
    onInvite: () -> Unit = {}, // <-- Bhai Invite ke liye hook add kar diya hai (default empty)
    onKickOut: (String) -> Unit = {},
    initialReportOpen: Boolean = false,
    isVisible: Boolean = true
) {
    val context = LocalContext.current
    val roomProfileIdentity = user.accountId?.takeIf { it.isNotBlank() }
        ?: user.uid?.takeIf { it.isNotBlank() }
        ?: user.id.orEmpty()
    var roomProfileLevel by remember(roomProfileIdentity) { mutableIntStateOf(user.level.coerceIn(0, 100)) }
    var roomLevelRefreshSignal by remember(roomProfileIdentity) { mutableIntStateOf(0) }
    val profileCacheKeys = listOfNotNull(user.uid, user.id, user.accountId).filter { it.isNotBlank() }.distinct()
    var loadedProfile by remember(profileCacheKeys) { mutableStateOf<org.json.JSONObject?>(null) }
    DisposableEffect(roomProfileIdentity) {
        if (roomProfileIdentity.isBlank()) return@DisposableEffect onDispose { }
        val socketOptions = io.socket.client.IO.Options().apply { transports = arrayOf("websocket"); reconnection = true; reconnectionAttempts = Int.MAX_VALUE }
        val socket = SocketIOConfig.acquireSharedSocket("core-events", socketOptions)
        // Profile gift receipts are delivered inside the shared universal envelope.
        // Keep the existing identity matching and refresh signal behavior unchanged.
        val listener = io.socket.emitter.Emitter.Listener { args ->
            val envelope = args.firstOrNull() as? org.json.JSONObject ?: return@Listener
            if (envelope.optInt("schemaVersion", 0) != 1) return@Listener
            if (envelope.optString("action") != "profile_gifts_updated") return@Listener
            val payload = envelope.optJSONObject("payload") ?: return@Listener
            val aliases = payload.optJSONArray("recipientAliases")
            val matches = roomProfileIdentity == payload.optString("recipientId") ||
                roomProfileIdentity == payload.optString("userId") ||
                (0 until (aliases?.length() ?: 0)).any { aliases?.optString(it) == roomProfileIdentity }
            if (matches) roomLevelRefreshSignal++
        }
        socket.on("zyora_universal_event", listener)
        socket.connect()
        onDispose {
            socket.off("zyora_universal_event", listener)
            SocketIOConfig.releaseSharedSocket("core-events", socket)
        }
    }
    LaunchedEffect(roomProfileIdentity, roomLevelRefreshSignal) {
        if (roomProfileIdentity.isNotBlank()) {
            val profile = withContext(Dispatchers.IO) {
                val target = TargetUser(
                    id = user.id.orEmpty().ifBlank { roomProfileIdentity },
                    uid = user.uid.orEmpty().ifBlank { roomProfileIdentity },
                    name = user.name,
                    accountId = roomProfileIdentity,
                    displayAccountNumber = roomProfileIdentity,
                    photo = user.image,
                    image = user.image
                )
                // Level endpoint is optimized for level data and may not carry the
                // owner-controlled Seller Center flags. Merge the canonical /api/users
                // snapshot so Room Profile reads the same MongoDB seller state as
                // Public Profile instead of relying on the RoomUser constructor.
                val levelSnapshot = runCatching { ProfilePersistence.loadLevelProfile(target) }.getOrNull()
                val canonicalUser = runCatching { ProfilePersistence.load(target) }.getOrNull()
                if (levelSnapshot == null && canonicalUser == null) null else {
                    val merged = org.json.JSONObject((levelSnapshot ?: canonicalUser!!).toString())
                    canonicalUser?.let { canonical ->
                        listOf("coinSellerTag", "coinSeller", "sellerTag").forEach { key ->
                            if (canonical.has(key)) merged.put(key, canonical.opt(key))
                        }
                    }
                    merged
                }
            }
            if (profile != null) {
                // Profile endpoints may return tag flags at the root or inside
                // user/profile/data. Flatten those shapes so Room Profile uses
                // the same seller/tag state as Public Profile.
                val normalized = org.json.JSONObject(profile.toString())
                listOf("user", "profile", "data").forEach { key ->
                    val nested = normalized.optJSONObject(key)
                    if (nested != null) {
                        nested.keys().forEach { field ->
                            if (!normalized.has(field) || normalized.isNull(field)) {
                                normalized.put(field, nested.opt(field))
                            }
                        }
                    }
                }
                listOf(
                    "officialHeadTag", "officialTag", "adminTag", "serviceTag",
                    "csTag", "hostTag", "isHost", "coinSellerTag", "coinSeller",
                    "sellerTag", "vipTag", "premiumTag"
                ).forEach { key ->
                    if (normalized.has(key)) {
                        val enabled = normalized.opt(key)
                        normalized.put(key, enabled == true || enabled?.toString() == "1" ||
                            enabled?.toString().equals("true", ignoreCase = true))
                    }
                }
                loadedProfile = normalized
                roomProfileLevel = zyoraPublicLevel(normalized)
            }
        }
    }
    val coroutineScope = rememberCoroutineScope()

    var displayName by remember(user.uid, user.id, user.accountId, user.name) { mutableStateOf(user.name.ifBlank { "User" }) }
    var displayImage by remember(user.uid, user.id, user.accountId, user.image) { mutableStateOf(user.image) }
    val displayProfileImage = displayImage.trim().takeIf {
        it.isNotBlank() && it != "null" && it != "undefined" &&
            !it.equals("default-avatar.png", true) && !it.endsWith("/default-avatar.png", true)
    } ?: ZYORA_DEFAULT_AVATAR_URL
    var displayGender by remember(user.uid, user.id, user.accountId, user.gender) { mutableStateOf(user.gender) }
    var displayAge by remember(user.uid, user.id, user.accountId, user.age) { mutableIntStateOf(user.age) }
    var displayBio by remember(user.uid, user.id, user.accountId, user.bio) { mutableStateOf(user.bio) }
    var displayCountry by remember(user.uid, user.id, user.accountId, user.country) { mutableStateOf(sequenceOf(user.country, user.countryCode, user.flag).map { it?.trim().orEmpty() }.firstOrNull { it.isNotBlank() && it != "null" }.orEmpty()) }

    // Room payloads may provide uid instead of accountId; normalize all identity fields.
    val roomProfileAccountNumber = sequenceOf(user.accountId, user.id, user.uid)
        .map { it?.trim().orEmpty() }
        .firstOrNull { it.isNotBlank() && it != "null" && it != "undefined" }
        .orEmpty()
    val isCoreOfficialAccount = roomProfileAccountNumber in setOf("100002", "100003")
    val isNewOfficialAccount = roomProfileAccountNumber in setOf("1000", "1001", "1002", "1003")
    val isRedOfficialAccount = user.accountId == "500001" || user.id == "500001"
    val is500002OfficialAccount = user.accountId in setOf("500002", "500003", "500004", "500005", "500005") || user.id in setOf("500002", "500003", "500004", "500005", "500005")
    var adminTag by remember(user.adminTag, loadedProfile, isCoreOfficialAccount) { mutableStateOf(isCoreOfficialAccount || user.adminTag == true || loadedProfile?.optBoolean("adminTag", false) == true) }
    var officialTag by remember(user.officialTag, loadedProfile, isCoreOfficialAccount, isRedOfficialAccount, is500002OfficialAccount) { mutableStateOf(isCoreOfficialAccount || isNewOfficialAccount || isRedOfficialAccount || is500002OfficialAccount || user.officialTag == true || loadedProfile?.optBoolean("officialTag", false) == true) }
    var officialHeadTag by remember(user.officialHeadTag, loadedProfile, isCoreOfficialAccount) { mutableStateOf(isCoreOfficialAccount || user.officialHeadTag == true || loadedProfile?.optBoolean("officialHeadTag", false) == true) }
    var serviceTag by remember(user.serviceTag, loadedProfile, isCoreOfficialAccount) { mutableStateOf(isCoreOfficialAccount || user.serviceTag == true || loadedProfile?.optBoolean("serviceTag", false) == true) }
    var coinSellerTag by remember(user.coinSellerTag, loadedProfile, isCoreOfficialAccount) { mutableStateOf(isCoreOfficialAccount || user.coinSellerTag == true || loadedProfile?.optBoolean("coinSellerTag", false) == true) }
    var hostTag by remember(loadedProfile, isCoreOfficialAccount) { mutableStateOf(isCoreOfficialAccount || loadedProfile?.optBoolean("hostTag", false) == true || loadedProfile?.optBoolean("isHost", false) == true) }
    var vipTag by remember(user.vipTag) { mutableStateOf(user.vipTag == true) }
    var premiumTag by remember(user.premiumTag) { mutableStateOf(user.premiumTag == true) }
    var showReports by remember(initialReportOpen) { mutableStateOf(initialReportOpen) }
    var showDangerMenu by remember { mutableStateOf(false) }
    var isUserBlocked by remember(user.uid, user.id, user.accountId) { mutableStateOf(false) }
    var blockedByPeer by remember(user.uid, user.id, user.accountId) { mutableStateOf(false) }
    
    // New State for the KickOut dialog
    var showKickDialog by remember { mutableStateOf(false) }

    LaunchedEffect(user.uid, user.id, user.accountId, loadedProfile) {
        val profile = loadedProfile ?: return@LaunchedEffect
        if (profile.has("officialHeadTag")) officialHeadTag = isCoreOfficialAccount || profile.optBoolean("officialHeadTag")
        if (profile.has("officialTag")) officialTag = isCoreOfficialAccount || isRedOfficialAccount || profile.optBoolean("officialTag")
        if (profile.has("adminTag")) adminTag = isCoreOfficialAccount || profile.optBoolean("adminTag")
        serviceTag = isCoreOfficialAccount || profile.optBoolean("serviceTag", false) || profile.optBoolean("csTag", false)
        coinSellerTag = isCoreOfficialAccount || profile.optBoolean("coinSellerTag", false) || profile.optBoolean("coinSeller", false) || profile.optBoolean("sellerTag", false)
        hostTag = isCoreOfficialAccount || profile.optBoolean("hostTag", false) || profile.optBoolean("isHost", false)
        if (profile.has("vipTag")) vipTag = profile.optBoolean("vipTag")
        if (profile.has("premiumTag")) premiumTag = profile.optBoolean("premiumTag")
    }

    val hasAnyTag = officialHeadTag || officialTag || adminTag || serviceTag || hostTag || coinSellerTag || vipTag || premiumTag
    val showOfficialRedCard = isNewOfficialAccount || officialTag || officialHeadTag
    val originalAccountId = generateStableId(user.accountId ?: user.id ?: user.uid ?: "User")
    val activeSpecialId = loadedProfile?.optString("vipId", "").orEmpty().takeIf { it.matches(Regex("\\d{1,20}")) && loadedProfile?.optLong("vipIdExpiresAt", 0L)?.let { expiry -> expiry == 0L || expiry > System.currentTimeMillis() } == true }
    val accountId = activeSpecialId ?: originalAccountId
    val hasSpecialIdBadge = activeSpecialId != null && loadedProfile?.optBoolean("vipIdBadge", false) == true
    
    val genderColor = if (displayGender.equals("female", true) || displayGender.equals("f", true) || displayGender == "♀") {
        Color(0xFFEC4899)
    } else {
        Color(0xFF3B82F6)
    }

    val showLeaveSeat = isCurrentUser && user.isInSeat
    // Admins must never see moderation controls on the room owner's profile.
    val showModerationRow = canModerate && !isCurrentUser && !isRoomOwner
    val showActions = !isCurrentUser

    val authPrefs = remember(context) { context.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE) }
    val myFollowId = authPrefs.getString("accountId", "").orEmpty().ifBlank { authPrefs.getString("uid", "").orEmpty() }
    val targetFollowId = user.accountId?.takeIf { it.isNotBlank() } ?: user.uid?.takeIf { it.isNotBlank() } ?: user.id.orEmpty()
    LaunchedEffect(myFollowId, targetFollowId) {
        if (myFollowId.isNotBlank() && targetFollowId.isNotBlank()) {
            val state = withContext(Dispatchers.IO) { fetchZyoraUserBlockState(myFollowId, targetFollowId) }
            isUserBlocked = state.first
            blockedByPeer = state.second
        }
    }
    var isFollowing by remember(user.uid, user.id, user.accountId) { mutableStateOf(user.isFollowing) }
    var followersCount by remember(user.uid, user.id, user.accountId) { mutableIntStateOf(user.followers.takeIf { it >= 0 } ?: -1) }
    var followBusy by remember { mutableStateOf(false) }
    // Prevent an older profile GET from overwriting a newer Follow/Unfollow tap.
    var followStateVersion by remember(user.uid, user.id, user.accountId) { mutableIntStateOf(0) }
    LaunchedEffect(user.uid, user.id, user.accountId, myFollowId) {
        if (myFollowId.isNotBlank() && targetFollowId.isNotBlank()) {
            val requestVersion = followStateVersion
            val cached = withContext(Dispatchers.IO) {
                SocialFollowApi.cachedSnapshot(context, myFollowId, targetFollowId)
            }
            if (requestVersion == followStateVersion && !followBusy) {
                cached?.let {
                    isFollowing = it.isFollowing
                    if (followersCount < 0) followersCount = it.followers
                }
            }
            val serverSnapshot = SocialFollowApi.snapshot(context, myFollowId, targetFollowId)
            if (serverSnapshot != null && requestVersion == followStateVersion && !followBusy) {
                isFollowing = serverSnapshot.isFollowing
                followersCount = serverSnapshot.followers
            }
        }
    }
    DisposableEffect(myFollowId, targetFollowId) {
        if (myFollowId.isBlank() || targetFollowId.isBlank()) return@DisposableEffect onDispose { }
        val followOptions = IO.Options().apply { transports = arrayOf("websocket"); reconnection = true; reconnectionAttempts = Int.MAX_VALUE }
        val followSocket = SocketIOConfig.acquireSharedSocket("core-events", followOptions)
        val followListener = Emitter.Listener { args ->
            val event = args.firstOrNull() as? org.json.JSONObject ?: return@Listener
            val targetMatches = event.optString("targetUid") == targetFollowId ||
                (event.optJSONArray("targetAliases")?.let { aliases ->
                    (0 until aliases.length()).any { aliases.optString(it) == targetFollowId }
                } ?: false)
            val viewerMatches = event.optString("followerId") == myFollowId ||
                (event.optJSONArray("followerAliases")?.let { aliases ->
                    (0 until aliases.length()).any { aliases.optString(it) == myFollowId }
                } ?: false)
            if (targetMatches && viewerMatches) {
                // The socket event is emitted only after MongoDB commits. Use its
                // committed state directly; never race it with a second stale GET.
                if (!followBusy) {
                    val action = event.optString("action").lowercase()
                    isFollowing = event.optBoolean("isFollowing", action == "follow")
                    if (event.has("followers")) followersCount = event.optInt("followers")
                    followStateVersion++
                    coroutineScope.launch(Dispatchers.IO) {
                        SocialFollowApi.cacheSnapshot(
                            context, myFollowId, targetFollowId,
                            SocialFollowSnapshot(
                                followers = event.optInt("followers", followersCount.coerceAtLeast(0)),
                                isFollowing = event.optBoolean("isFollowing", action == "follow")
                            )
                        )
                    }
                }
            } else if (targetMatches) {
                coroutineScope.launch {
                    SocialFollowApi.snapshot(context, myFollowId, targetFollowId)?.let {
                        followersCount = it.followers
                    }
                }
            }
        }
        followSocket.on("follow_updated", followListener)
        followSocket.connect()
        onDispose {
            followSocket.off("follow_updated", followListener)
            SocketIOConfig.releaseSharedSocket("core-events", followSocket)
        }
    }

    if (isVisible) Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Transparent)
                .clickable { if (!showKickDialog) onClose() else showKickDialog = false }
        ) {
            // Agar kick dialog nahi dikh raha hai toh main Room Profile sheet dikhegi
            if (!showKickDialog) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .clickable(enabled = false) {}
                ) {
                    val cardBackgroundModifier = if (showOfficialRedCard) {
                        Modifier
                            .background(Color.White)
                            .drawBehind {
                                val w = size.width
                                val h = size.height
                                if (w > 0f && h > 0f) {
                                    val redEndY = minOf(h, 178.dp.toPx()).coerceAtLeast(1f)

                                    // 1) Deep luxury glossy ruby-red base melting smoothly into pure white below
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.00f to Color(0xFF6E0808),
                                                0.14f to Color(0xFFB5140E),
                                                0.30f to Color(0xFFD62618),
                                                0.50f to Color(0xFFE76C5A),
                                                0.74f to Color(0xFFFADBD6),
                                                1.00f to Color.White
                                            ),
                                            startY = 0f,
                                            endY = redEndY
                                        )
                                    )

                                    // 2) Diagonal glossy glass sheen layer across upper surface
                                    val glassSheen = Path().apply {
                                        moveTo(0f, 0f)
                                        lineTo(w, 0f)
                                        lineTo(w, redEndY * 0.26f)
                                        cubicTo(
                                            w * 0.68f, redEndY * 0.44f,
                                            w * 0.32f, redEndY * 0.14f,
                                            0f, redEndY * 0.36f
                                        )
                                        close()
                                    }
                                    drawPath(
                                        path = glassSheen,
                                        brush = Brush.verticalGradient(
                                            colorStops = arrayOf(
                                                0.00f to Color.White.copy(alpha = 0.36f),
                                                0.42f to Color(0x2EFFC8A8),
                                                1.00f to Color.Transparent
                                            ),
                                            startY = 0f,
                                            endY = redEndY * 0.44f
                                        )
                                    )

                                    // 3) Warm golden-fiery glass specular hotspot glow near top-center & top-right
                                    drawRect(
                                        brush = Brush.radialGradient(
                                            colorStops = arrayOf(
                                                0.00f to Color(0x78FFE2B0),
                                                0.30f to Color(0x48FF6E3D),
                                                0.70f to Color(0x1AC8190E),
                                                1.00f to Color.Transparent
                                            ),
                                            center = Offset(w * 0.68f, redEndY * 0.04f),
                                            radius = (w * 0.52f).coerceAtLeast(1f)
                                        )
                                    )

                                    // 4) Crisp glossy glass highlight rim right along the top edge
                                    drawLine(
                                        brush = Brush.horizontalGradient(
                                            colorStops = arrayOf(
                                                0.00f to Color.Transparent,
                                                0.22f to Color(0x66FFE2BA),
                                                0.50f to Color(0xB8FFFFFF),
                                                0.78f to Color(0x88FFE0B2),
                                                1.00f to Color.Transparent
                                            )
                                        ),
                                        start = Offset(0f, 1.dp.toPx()),
                                        end = Offset(w, 1.dp.toPx()),
                                        strokeWidth = 2.dp.toPx()
                                    )

                                    // 5) Subtle warm bokeh sparkles inside the glossy red zone
                                    val sparkles = listOf(
                                        Triple(0.16f, 0.24f, 1.6f),
                                        Triple(0.28f, 0.38f, 2.1f),
                                        Triple(0.36f, 0.18f, 1.3f),
                                        Triple(0.64f, 0.40f, 1.5f),
                                        Triple(0.84f, 0.34f, 1.9f),
                                        Triple(0.76f, 0.48f, 1.2f)
                                    )
                                    sparkles.forEach { (rx, ry, rDp) ->
                                        val cx = w * rx
                                        val cy = redEndY * ry
                                        val rPx = rDp.dp.toPx()
                                        drawCircle(
                                            color = Color(0x45FFD9A0),
                                            radius = rPx * 2.2f,
                                            center = Offset(cx, cy)
                                        )
                                        drawCircle(
                                            color = Color(0xCCFFF6E0),
                                            radius = rPx,
                                            center = Offset(cx, cy)
                                        )
                                    }

                                    // 6) Exact dry-brush "OFFICIAL" wordmark — narrow width, slightly higher & right-aligned
                                    val wordmarkWidth = (w * 0.33f).coerceIn(106.dp.toPx(), 138.dp.toPx())
                                    val wordmarkLeft = w - wordmarkWidth - 10.dp.toPx()
                                    val wordmarkTop = 10.dp.toPx()
                                    drawOfficialBrushWordmark(
                                        left = wordmarkLeft,
                                        top = wordmarkTop,
                                        targetWidth = wordmarkWidth
                                    )
                                }
                            }
                    } else {
                        Modifier.background(Color.White)
                    }

                    Column(
                        modifier = Modifier
                            .padding(top = 44.dp)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .then(cardBackgroundModifier)
                            .padding(top = 56.dp, bottom = 24.dp, start = 16.dp, end = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        
                        // 1st: Owner tag -> Name -> Gender tag -> Country flag
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                            
                            // Owner tag image
                            if (isRoomOwner) {
                                AsyncImage(
                                    model = "IMG_20261027_235537.png".fullUrl(),
                                    contentDescription = "Room owner",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.height(16.dp).widthIn(max = 64.dp).padding(end = 4.dp)
                                )
                            }
                            
                            // Name
                            Text(
                                text = displayName.ifBlank { "User" },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF111827)
                            )
                            
                            // Gender & Age (20.dp Size Fixed)
                            Box(
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(genderColor),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically, 
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CustomGenderIcon(isFemale = displayGender.equals("female", true) || displayGender.equals("f", true) || displayGender == "♀", modifier = Modifier.size(8.dp))
                                }
                            }
                            
                            // Country Flag
                            if (displayCountry.isNotBlank()) {
                                CountryFlagImage(displayCountry, Modifier.padding(start = 4.dp).size(18.dp, 12.dp))
                            }
                        }

                        val ownerImageTag = loadedProfile?.optString("ownerImageTag", "").orEmpty().takeIf { it.isNotBlank() && (loadedProfile?.optLong("ownerImageTagExpiresAt", 0L) ?: 0L).let { expiry -> expiry == 0L || expiry > System.currentTimeMillis() } }
                        val ownerImageTagUrl = ownerImageTag?.fullUrl()
                        // 2nd: ID | Fans (ID Image choti kardi -> height 24.dp)
                        Row(
                            modifier = Modifier.padding(top = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (ownerImageTagUrl != null || activeSpecialId != null || hasSpecialIdBadge || isCoreOfficialAccount || isNewOfficialAccount || is500002OfficialAccount || isRedOfficialAccount) {
                                AsyncImage(model = ownerImageTagUrl ?: "IMG_20261101_125212.png".fullUrl(), contentDescription = "Purple ID Badge", contentScale = ContentScale.Fit, modifier = Modifier.height(24.dp).widthIn(min = 18.dp, max = 30.dp).padding(end = 4.dp))
                                Text(accountId, color = Color.DarkGray, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
                            } else {
                                Text("ID: $accountId", color = Color.DarkGray, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                            
                            if (accountId != "N/A" && accountId != "User") {
                                IconButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(ClipData.newPlainText("ID", accountId))
                                        Toast.makeText(context, "ID Copied!", Toast.LENGTH_SHORT).show()
                                        onCopyId()
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy", tint = Color.Gray, modifier = Modifier.size(14.dp))
                                }
                            }
                            
                            Text(" | ", color = Color.LightGray, modifier = Modifier.padding(horizontal = 4.dp))
                            
                            Text("${followersCount.coerceAtLeast(0)}", color = Color.DarkGray, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text(" Fans", color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(start = 4.dp))
                        }

                        // Existing badges keep their order. The New tag is always reserved for row two.
                        // Lv.1 artwork and its sizing remain unchanged.
                        val newTagImage = loadedProfile?.optString("newTagImage", "").orEmpty().takeIf {
                            it.isNotBlank() && (loadedProfile?.optLong("newTagExpiresAt", 0L) ?: 0L).let { expiry -> expiry == 0L || expiry > System.currentTimeMillis() }
                        }
                        val roomProfileTags = listOfNotNull(
                            if (officialHeadTag) Triple("file_000000005c388246a5d95dba880d7eb9.png", "Official Head", 27) else null,
                            if (officialTag) Triple("IMG_20261027_102250.png", "Official", 19) else null,
                            if (adminTag) Triple("IMG_20261027_114117.png", "Admin", 19) else null,
                            if (serviceTag) Triple("IMG_20261027_102207.png", "Service / CS", 19) else null,
                            if (hostTag) Triple("IMG_20261028_154914.png", "Host", 17) else null,
                            if (coinSellerTag) Triple("IMG_20261028_110222.png", "Coin Seller", 19) else null,
                            if (vipTag) Triple("IMG_20261027_102250.png", "VIP", 19) else null,
                            if (premiumTag) Triple("IMG_20261027_102250.png", "Premium", 19) else null
                        )
                        val secondRowTags = roomProfileTags.drop(3) +
                            listOfNotNull(newTagImage?.let { Triple(it.trimStart('/'), "New", 46) })

                        Row(
                            modifier = Modifier.padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Lv.1 image: intentionally untouched.
                            Box(
                                contentAlignment = Alignment.CenterEnd,
                                modifier = Modifier.height(22.dp)
                            ) {
                                AsyncImage(
                                    model = zyoraLevelBadgeAsset(roomProfileLevel).fullUrl(),
                                    contentDescription = "Level",
                                    modifier = Modifier.height(22.dp),
                                    contentScale = ContentScale.Fit,
                                    colorFilter = zyoraLevelColorFilter(roomProfileLevel)
                                )
                                Text(
                                    text = "Lv." + roomProfileLevel,
                                    color = Color.White,
                                    fontSize = if (roomProfileLevel >= 10) 8.sp else 10.sp,
                                    fontWeight = FontWeight.Normal,
                                    modifier = if (roomProfileLevel >= 10) {
                                        Modifier.offset(x = 1.dp, y = 0.dp).padding(end = 4.dp)
                                    } else Modifier.padding(end = 4.dp)
                                )
                            }
                            roomProfileTags.take(3).forEach { (image, description, height) ->
                                AsyncImage(
                                    model = image.fullUrl(),
                                    contentDescription = description,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.height(height.dp).widthIn(max = 80.dp)
                                )
                            }
                        }

                        if (secondRowTags.isNotEmpty()) {
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                secondRowTags.forEach { (image, description, height) ->
                                    if (description == "New") {
                                        Box(
                                            modifier = Modifier.height(19.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AsyncImage(
                                                model = image.fullUrl(),
                                                contentDescription = description,
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .requiredHeight(height.dp)
                                                    .widthIn(max = 115.dp)
                                            )
                                        }
                                    } else {
                                        AsyncImage(
                                            model = image.fullUrl(),
                                            contentDescription = description,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.height(height.dp).widthIn(max = 80.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (showLeaveSeat) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.weight(1f).clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onMute() }
                                ) {
                                    Icon(
                                        imageVector = if (user.isSelfMuted) Icons.Default.Mic else Icons.Default.MicOff,
                                        contentDescription = if (user.isSelfMuted) "Unmute self" else "Mute self",
                                        tint = Color.Black,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(if (user.isSelfMuted) "Unmute" else "Mute", color = Color.Black, fontSize = 12.sp)
                                }
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.weight(1f).clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onLeaveSeat() }
                                ) {
                                    Box(modifier = Modifier.size(26.dp)) {
                                        Icon(
                                            imageVector = Icons.Default.Person,
                                            contentDescription = "Leave",
                                            tint = Color.Black,
                                            modifier = Modifier.size(22.dp).align(Alignment.TopStart)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDownward,
                                            contentDescription = null,
                                            tint = Color.Red,
                                            modifier = Modifier.size(12.dp).align(Alignment.BottomEnd)
                                                .background(Color.White, CircleShape)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text("Leave", color = Color.Black, fontSize = 12.sp)
                                }
                            }
                        }

                        if (showActions) {
                            // Modertaion Row (Mute, Lock, Leave, Invite, Kick)
                            if (showModerationRow) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (user.isInSeat) {
                                        // MUTE ICON 
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            // Bhai weight(1f) dene se inki size ekdam fixed rahegi, chahe click kar ya text badal jaye (Mute/Unmute) toh UI hilta nahi hai.
                                            modifier = Modifier.weight(1f).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onMute() }
                                        ) {
                                            Icon(
                                                imageVector = if (user.isMuted) Icons.Default.Mic else Icons.Default.MicOff,
                                                contentDescription = "Mute Toggle",
                                                tint = Color.Black,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(if (user.isMuted) "Unmute" else "Mute", color = Color.Black, fontSize = 12.sp)
                                        }

                                        // LOCK ICON 
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.weight(1f).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onLock() }
                                        ) {
                                            Icon(
                                                imageVector = if (user.isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                                contentDescription = "Lock Toggle",
                                                tint = Color.Black,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(if (user.isLocked) "Unlock" else "Lock", color = Color.Black, fontSize = 12.sp)
                                        }
                                        
                                        // LEAVE ICON 
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.weight(1f).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onLeaveSeat() }
                                        ) {
                                            Box(modifier = Modifier.size(26.dp)) {
                                                Icon(
                                                    imageVector = Icons.Default.Person, 
                                                    contentDescription = "Leave",
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(22.dp).align(Alignment.TopStart)
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.ArrowDownward,
                                                    contentDescription = null,
                                                    tint = Color.Red,
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .align(Alignment.BottomEnd)
                                                        .background(Color.White, CircleShape) 
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text("Leave", color = Color.Black, fontSize = 12.sp)
                                        }

                                        // KICK OUT ICON (On Seat)
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.weight(1f).clickable { showKickDialog = true } 
                                        ) {
                                            Box(modifier = Modifier.size(26.dp)) {
                                                Icon(
                                                    imageVector = Icons.Default.Person, 
                                                    contentDescription = "Kick out",
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(22.dp).align(Alignment.TopStart)
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.Close, 
                                                    contentDescription = null,
                                                    tint = Color.Red,
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .align(Alignment.BottomEnd)
                                                        .background(Color.White, CircleShape) 
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text("Kick", color = Color.Black, fontSize = 12.sp)
                                        }
                                    } else {
                                        // INVITE ICON (Not in seat)
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.weight(1f).clickable { onInvite() }
                                        ) {
                                            Box(modifier = Modifier.size(26.dp)) {
                                                Icon(
                                                    imageVector = Icons.Default.Person, 
                                                    contentDescription = "Invite",
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(22.dp).align(Alignment.TopStart)
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.ArrowUpward,
                                                    contentDescription = null,
                                                    tint = Color.Green,
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .align(Alignment.BottomEnd)
                                                        .background(Color.White, CircleShape) 
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text("Invite", color = Color.Black, fontSize = 12.sp)
                                        }

                                        // KICK OUT ICON (Not in seat)
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.weight(1f).clickable { showKickDialog = true } 
                                        ) {
                                            Box(modifier = Modifier.size(26.dp)) {
                                                Icon(
                                                    imageVector = Icons.Default.Person, 
                                                    contentDescription = "Kick out",
                                                    tint = Color.Black,
                                                    modifier = Modifier.size(22.dp).align(Alignment.TopStart)
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.Close, 
                                                    contentDescription = null,
                                                    tint = Color.Red,
                                                    modifier = Modifier
                                                        .size(12.dp)
                                                        .align(Alignment.BottomEnd)
                                                        .background(Color.White, CircleShape) 
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text("Kick", color = Color.Black, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                            
                            // Follow, Chat, Gift Row
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Follow 
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f) 
                                        .clickable(enabled = !followBusy, interactionSource = remember { MutableInteractionSource() }, indication = null) {
                                            if (myFollowId.isNotBlank() && targetFollowId.isNotBlank() && myFollowId != targetFollowId) {
                                                val previousFollowing = isFollowing
                                                val previousCount = followersCount
                                                followStateVersion++
                                                val requestVersion = followStateVersion
                                                val next = !previousFollowing
                                                val optimistic = SocialFollowSnapshot(
                                                    followers = if (previousCount >= 0) (previousCount + if (next) 1 else -1).coerceAtLeast(0) else previousCount,
                                                    isFollowing = next
                                                )
                                                isFollowing = next
                                                followersCount = optimistic.followers
                                                followBusy = true
                                                coroutineScope.launch {
                                                    try {
                                                        // Keep the optimistic button state in memory only.
                                                        // SocialFollowApi persists only the server-confirmed state.
                                                        val result = SocialFollowApi.toggle(context, myFollowId, targetFollowId, next)
                                                        if (result != null) {
                                                            // A matching socket event may already have delivered a newer
                                                            // committed state while this HTTP request was in flight.
                                                            if (requestVersion == followStateVersion) {
                                                                followStateVersion++
                                                                isFollowing = result.isFollowing
                                                                followersCount = result.followers
                                                            }
                                                            onFollow()
                                                        } else if (requestVersion == followStateVersion) {
                                                            followStateVersion++
                                                            isFollowing = previousFollowing
                                                            followersCount = previousCount
                                                            withContext(Dispatchers.IO) {
                                                                SocialFollowApi.cacheSnapshot(context, myFollowId, targetFollowId, SocialFollowSnapshot(followers = previousCount, isFollowing = previousFollowing))
                                                            }
                                                        }
                                                    } finally {
                                                        followBusy = false
                                                    }
                                                }
                                            }
                                        }
                                ) {
                                    AsyncImage(
                                        model = (if (isFollowing) "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261105_125204.png" else "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261105_125259.png"),
                                        contentDescription = if (isFollowing) "Followed" else "Follow",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(28.dp) 
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isFollowing) "Followed" else "Follow", 
                                        color = Color.Black,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }

                                // Chat 
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f) 
                                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onMessage() }
                                ) {
                                    AsyncImage(
                                        model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261105_125330.png",
                                        contentDescription = "Chat",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(28.dp) 
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Chat",
                                        color = Color.Black,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                
                                // Send Gift 
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                    modifier = Modifier
                                        .weight(1f) 
                                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onThirdAction() }
                                ) {
                                    AsyncImage(
                                        model = "file_00000000b9f481fa90d96c422ae8dd32.png".fullUrl(), 
                                        contentDescription = "Gift",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(28.dp).clip(CircleShape) 
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Send Gift", 
                                        color = Color.Black,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }

                    // Screen edge-to-edge Official border with slow real-glass glossy shine (User DP avatar ke bilkul piche)
                    if (isNewOfficialAccount) {
                        OfficialBorderWithGlassShine(
                            imageUrl = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai_dev2/main/public/IMG_20261231_005538.png",
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(88.dp)
                        )
                    }

                    // Overlapping Avatar
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .size(88.dp)
                            .clickable {
                                onOpenPublicProfile(user.copy(
                                    name = displayName,
                                    image = displayProfileImage,
                                    country = displayCountry,
                                    officialHeadTag = officialHeadTag,
                                    officialTag = officialTag,
                                    adminTag = adminTag,
                                    serviceTag = serviceTag,
                                    coinSellerTag = coinSellerTag,
                                    vipTag = vipTag,
                                    premiumTag = premiumTag
                                ))
                            }
                    ) {
                        FallbackAsyncImage(
                            model = displayProfileImage,
                            contentDescription = displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(Color.LightGray)
                        )
                        // Preserve the existing animated/native official frame.
                        NativeAvatarFrameOverlay(
                            userId = roomProfileAccountNumber,
                            modifier = Modifier.requiredSize(92.dp).align(Alignment.Center).offset(y = (-0.5).dp),
                            officialHostSizeAdjustment = 3.dp,
                            officialHostOffsetY = 3.dp,
                            gemshineOffsetY = 4.dp,
                            ninjaNeoSizeAdjustment = (-2).dp,
                            gemshineSizeAdjustment = 5.dp,
                            loveBeatSizeAdjustment = 5.dp,
                            fallbackUserIds = listOf(user.uid.orEmpty(), user.id.orEmpty())
                        )
                    }

                    // Corner Action Icons
                    if (!isCurrentUser) {
                        IconButton(
                            onClick = { showDangerMenu = true },
                            modifier = Modifier.align(Alignment.TopStart).padding(top = 52.dp, start = 8.dp)
                        ) {
                            LucidePublicProfileIcon(warning = true, tint = Color.Black, modifier = Modifier.size(24.dp))
                        }

                        IconButton(
                            onClick = { onMention(displayName.ifBlank { user.name }, sequenceOf(user.accountId, user.id, user.uid).firstOrNull { !it.isNullOrBlank() }.orEmpty()) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(top = 52.dp, end = 8.dp)
                        ) {
                            Icon(Icons.Default.AlternateEmail, contentDescription = "Mention", tint = Color.Black)
                        }
                    }
                }
            } else {
                // Kick Out Card
                KickOutDialogCard(
                    userName = displayName.ifBlank { user.name },
                    onDismiss = { showKickDialog = false },
                    onConfirm = { time ->
                        showKickDialog = false
                        onKickOut(time)
                        onClose()
                    }
                )
            }
        }
    }
    
    UserDangerActionMenu(
        expanded = showDangerMenu,
        isBlocked = isUserBlocked,
        onDismiss = { showDangerMenu = false },
        onBlockedChange = { shouldBlock ->
            isUserBlocked = shouldBlock
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                val saved = updateZyoraUserBlock(context, myFollowId, targetFollowId, shouldBlock)
                if (!saved) android.os.Handler(android.os.Looper.getMainLooper()).post { isUserBlocked = !shouldBlock }
            }
        },
        onReport = { showReports = true }
    )

    if (isVisible && showReports) {
        UserReport(
            targetName = displayName,
            targetImage = displayProfileImage,
            targetId = user.accountId.orEmpty().ifBlank { user.uid.orEmpty().ifBlank { user.id.orEmpty() } },
            idBadgeImage = if (user.accountId.orEmpty().ifBlank { user.uid.orEmpty().ifBlank { user.id.orEmpty() } } in setOf("500002", "500003", "500004", "500005", "500005")) "IMG_20261101_125212.png".fullUrl() else null,
            onDismiss = { showReports = false }
        )
    }
}

@Composable
fun KickOutDialogCard(
    userName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var selectedTime by remember { mutableStateOf("30 minutes") }
    val timeOptions = listOf("15 minutes", "30 minutes", "2 hours", "24 hours")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .clickable(enabled = false) {}
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Are you sure to Kick out",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black
            )
            Text(
                text = "$userName?",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            Text(
                text = "Select kick-out time",
                fontSize = 14.sp,
                color = Color.Gray,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    TimeOptionItem(text = timeOptions[0], isSelected = selectedTime == timeOptions[0], modifier = Modifier.weight(1f)) { selectedTime = timeOptions[0] }
                    TimeOptionItem(text = timeOptions[1], isSelected = selectedTime == timeOptions[1], modifier = Modifier.weight(1f)) { selectedTime = timeOptions[1] }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    TimeOptionItem(text = timeOptions[2], isSelected = selectedTime == timeOptions[2], modifier = Modifier.weight(1f)) { selectedTime = timeOptions[2] }
                    TimeOptionItem(text = timeOptions[3], isSelected = selectedTime == timeOptions[3], modifier = Modifier.weight(1f)) { selectedTime = timeOptions[3] }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.Gray),
                    border = BorderStroke(1.dp, Color.LightGray)
                ) {
                    Text("Cancel", fontSize = 16.sp)
                }

                Button(
                    onClick = { onConfirm(selectedTime) },
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF05133))
                ) {
                    Text("Confirm", fontSize = 16.sp, color = Color.White)
                }
            }
        }
    }
}

@Composable
fun TimeOptionItem(text: String, isSelected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val backgroundColor = if (isSelected) Color(0xFFFDECE9) else Color(0xFFF5F5F5)
    val borderColor = if (isSelected) Color(0xFFF05133) else Color.Transparent
    val textColor = if (isSelected) Color(0xFFF05133) else Color.Gray

    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(backgroundColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text, 
            color = textColor, 
            fontSize = 14.sp, 
            fontWeight = if (isSelected) FontWeight.Medium else FontWeight.Normal
        )
    }
}

private fun String.fullUrl(): String {
    val baseUrl = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"
    return if (this.startsWith("http")) this else baseUrl + this.removePrefix("/")
}
