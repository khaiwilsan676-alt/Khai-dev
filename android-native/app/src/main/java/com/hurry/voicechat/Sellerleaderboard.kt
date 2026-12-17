package com.hurry.voicechat

import android.media.audiofx.LoudnessEnhancer
import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

private const val SellerLeaderboardRaw =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/khai_dev2/main/public/"
private const val SellerLeaderboardApi = "https://zyora-group-voice-chat.onrender.com"

private data class SellerLeaderboardEntry(
    val userId: String,
    val accountId: String,
    val name: String,
    val avatar: String,
    val coins: Long,
    val transferCount: Int
)

private suspend fun fetchSellerLeaderboard(period: String): List<SellerLeaderboardEntry> =
    withContext(Dispatchers.IO) {
        val firebaseUser = FirebaseAuth.getInstance().currentUser
            ?: throw IllegalStateException("Please sign in again.")
        val token = Tasks.await(firebaseUser.getIdToken(false), 30, TimeUnit.SECONDS).token
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Could not verify your session.")
        val connection = (URL("$SellerLeaderboardApi/api/seller/leaderboard?period=$period")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12000
            readTimeout = 15000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-store")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
            if (status !in 200..299) {
                throw IllegalStateException(response.optString("error", "Could not load leaderboard"))
            }
            val rows = response.optJSONArray("rows")
            (0 until (rows?.length() ?: 0)).mapNotNull { index ->
                val row = rows?.optJSONObject(index) ?: return@mapNotNull null
                SellerLeaderboardEntry(
                    userId = row.optString("userId"),
                    accountId = row.optString("accountId"),
                    name = row.optString("name").ifBlank { "Seller" },
                    avatar = row.optString("avatar"),
                    coins = row.optLong("coins").coerceAtLeast(0L),
                    transferCount = row.optInt("transferCount").coerceAtLeast(0)
                )
            }
        } finally {
            connection.disconnect()
        }
    }

@Composable
private fun VideoSoundToggleButton(
    isSoundOn: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val w = size.width
            val h = size.height
            val strokePx = 2.dp.toPx()
            val noteColor = if (isSoundOn) Color.White else Color.White.copy(alpha = 0.55f)
            val noteRadius = w * 0.16f

            val leftCenter = Offset(w * 0.24f, h * 0.78f)
            val rightCenter = Offset(w * 0.72f, h * 0.68f)

            drawCircle(
                color = noteColor,
                radius = noteRadius,
                center = leftCenter,
                style = Stroke(width = strokePx)
            )
            drawCircle(
                color = noteColor,
                radius = noteRadius,
                center = rightCenter,
                style = Stroke(width = strokePx)
            )

            val stemPath = Path().apply {
                moveTo(leftCenter.x + noteRadius, leftCenter.y)
                lineTo(leftCenter.x + noteRadius, h * 0.24f)
                lineTo(rightCenter.x + noteRadius, h * 0.14f)
                lineTo(rightCenter.x + noteRadius, rightCenter.y)
            }
            drawPath(
                path = stemPath,
                color = noteColor,
                style = Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )

            if (!isSoundOn) {
                drawLine(
                    color = Color.White,
                    start = Offset(w * 0.12f, h * 0.12f),
                    end = Offset(w * 0.90f, h * 0.90f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun TopSellersGoldHeading(
    text: String = "TOP SELLERS",
    modifier: Modifier = Modifier
) {
    val goldBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.00f to Color(0xFFFFF8D6),
            0.22f to Color(0xFFF6D278),
            0.48f to Color(0xFFD59B38),
            0.64f to Color(0xFF9E6414),
            0.84f to Color(0xFFE7BA59),
            1.00f to Color(0xFFFFE596)
        )
    )

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            textAlign = TextAlign.Center,
            style = TextStyle(
                color = Color(0xFF2B1603),
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif,
                letterSpacing = 2.5.sp,
                drawStyle = Stroke(width = 4f),
                shadow = Shadow(
                    color = Color(0xF2000000),
                    offset = Offset(0f, 6f),
                    blurRadius = 12f
                )
            ),
            modifier = Modifier.offset(y = 1.5.dp)
        )
        Text(
            text = text,
            textAlign = TextAlign.Center,
            style = TextStyle(
                brush = goldBrush,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif,
                letterSpacing = 2.5.sp
            )
        )
    }
}

@Composable
private fun FallbackUserAvatar(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(
            Brush.radialGradient(
                listOf(Color(0xFFE3E6DC), Color(0xFFC2C7B8))
            )
        ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize(0.76f)) {
            val w = size.width
            val h = size.height
            val lineColor = Color(0xFF8C9284)
            val fillTint = Color(0xFFD2D6CA)
            val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)

            val headCenter = Offset(w * 0.50f, h * 0.44f)
            val headR = w * 0.25f

            drawCircle(color = fillTint, radius = w * 0.11f, center = Offset(w * 0.30f, h * 0.24f))
            drawCircle(color = lineColor, radius = w * 0.11f, center = Offset(w * 0.30f, h * 0.24f), style = stroke)
            drawCircle(color = fillTint, radius = w * 0.11f, center = Offset(w * 0.70f, h * 0.24f))
            drawCircle(color = lineColor, radius = w * 0.11f, center = Offset(w * 0.70f, h * 0.24f), style = stroke)

            drawCircle(color = fillTint, radius = w * 0.31f, center = headCenter)
            drawCircle(color = lineColor, radius = w * 0.31f, center = headCenter, style = stroke)

            drawCircle(color = Color(0xFFE1E4DA), radius = headR * 0.85f, center = headCenter)
            drawCircle(color = lineColor, radius = headR * 0.85f, center = headCenter, style = stroke)

            drawCircle(color = lineColor, radius = w * 0.032f, center = Offset(w * 0.42f, h * 0.42f))
            drawCircle(color = lineColor, radius = w * 0.032f, center = Offset(w * 0.58f, h * 0.42f))
            drawCircle(color = lineColor, radius = w * 0.038f, center = Offset(w * 0.50f, h * 0.49f))

            drawArc(
                color = fillTint,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(w * 0.24f, h * 0.66f),
                size = Size(w * 0.52f, h * 0.42f)
            )
            drawArc(
                color = lineColor,
                startAngle = 185f,
                sweepAngle = 170f,
                useCenter = false,
                topLeft = Offset(w * 0.24f, h * 0.66f),
                size = Size(w * 0.52f, h * 0.42f),
                style = stroke
            )
        }
    }
}

@Composable
private fun SellerRoyalAvatarRing(
    avatarUrl: String,
    displayName: String,
    rankIndex: Int,
    size: Dp = 54.dp
) {
    var imageFailed by remember(avatarUrl) { mutableStateOf(false) }

    val gemColor = when (rankIndex) {
        0 -> Color(0xFFFFF4C2)
        1 -> Color(0xFFE52B3B)
        2 -> Color(0xFF2979FF)
        3 -> Color(0xFFFF9100)
        4 -> Color(0xFF00C853)
        else -> Color(0xFFD9A641)
    }

    val outerRingBrush = Brush.sweepGradient(
        colors = listOf(
            Color(0xFFFFF4C4),
            Color(0xFFD89D37),
            Color(0xFF6B3C0C),
            Color(0xFFEEC060),
            Color(0xFFFFF6CE),
            Color(0xFFB3741E),
            Color(0xFF5D3208),
            Color(0xFFE3B14E),
            Color(0xFFFFF4C4)
        )
    )

    val innerBevelBrush = Brush.verticalGradient(
        listOf(
            Color(0xFFFFF2B8),
            Color(0xFFC48628),
            Color(0xFF7B4811),
            Color(0xFFF3CA6E)
        )
    )

    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size - 12.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (avatarUrl.isNotBlank() && !imageFailed) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = displayName,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                    contentScale = ContentScale.Crop,
                    onError = { imageFailed = true }
                )
            } else {
                FallbackUserAvatar(modifier = Modifier.fillMaxSize())
            }
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = (this.size.minDimension / 2f) - 4.dp.toPx()

            drawCircle(
                color = Color(0xB3000000),
                radius = baseRadius + 1.4.dp.toPx(),
                center = center,
                style = Stroke(width = 3.2.dp.toPx())
            )

            drawCircle(
                brush = outerRingBrush,
                radius = baseRadius,
                center = center,
                style = Stroke(width = 3.2.dp.toPx())
            )

            drawArc(
                brush = innerBevelBrush,
                startAngle = 148f,
                sweepAngle = 64f,
                useCenter = false,
                topLeft = Offset(1.5.dp.toPx(), 1.5.dp.toPx()),
                size = Size(
                    this.size.width - 3.dp.toPx(),
                    this.size.height - 3.dp.toPx()
                ),
                style = Stroke(width = 1.6.dp.toPx())
            )
            drawArc(
                brush = innerBevelBrush,
                startAngle = -32f,
                sweepAngle = 64f,
                useCenter = false,
                topLeft = Offset(1.5.dp.toPx(), 1.5.dp.toPx()),
                size = Size(
                    this.size.width - 3.dp.toPx(),
                    this.size.height - 3.dp.toPx()
                ),
                style = Stroke(width = 1.6.dp.toPx())
            )

            drawCircle(
                color = Color(0xCC231204),
                radius = baseRadius - 2.0.dp.toPx(),
                center = center,
                style = Stroke(width = 1.1.dp.toPx())
            )
            drawCircle(
                brush = innerBevelBrush,
                radius = baseRadius - 2.8.dp.toPx(),
                center = center,
                style = Stroke(width = 1.0.dp.toPx())
            )

            val gemCy = center.y - baseRadius
            val gemW = 3.8.dp.toPx()
            val gemH = 4.6.dp.toPx()
            val gemPath = Path().apply {
                moveTo(center.x, gemCy - gemH)
                lineTo(center.x + gemW, gemCy)
                lineTo(center.x, gemCy + gemH)
                lineTo(center.x - gemW, gemCy)
                close()
            }
            drawPath(
                path = gemPath,
                color = gemColor
            )
            drawPath(
                path = gemPath,
                color = Color(0xFFFFF4C2),
                style = Stroke(width = 1.1.dp.toPx())
            )
        }
    }
}

@Composable
private fun SellerPodiumSlot(
    entry: SellerLeaderboardEntry?,
    rankIndex: Int,
    ringSize: Dp,
    modifier: Modifier = Modifier
) {
    val fallbackId = entry?.accountId?.ifBlank { entry.userId }.orEmpty()
    val displayName = entry?.name
        ?.takeIf { it.isNotBlank() && !it.equals("Seller", ignoreCase = true) }
        ?: fallbackId.ifBlank { "TOP${rankIndex + 1}" }

    val topLabelBrush = Brush.verticalGradient(
        listOf(Color(0xFFFFF6C8), Color(0xFFE3AE4B), Color(0xFF9C5E14))
    )

    Column(
        modifier = modifier.widthIn(min = 84.dp, max = 112.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SellerRoyalAvatarRing(
            avatarUrl = entry?.avatar.orEmpty(),
            displayName = displayName,
            rankIndex = rankIndex,
            size = ringSize
        )
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.70f))
                .border(
                    width = 0.6.dp,
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0x99D4AF37), Color.Transparent)
                    ),
                    shape = RoundedCornerShape(6.dp)
                )
                .padding(horizontal = 8.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = displayName,
                color = Color(0xFFFFF8E7),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Serif,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(1.dp))
        Text(
            text = "TOP${rankIndex + 1}",
            style = TextStyle(
                brush = topLabelBrush,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Serif,
                letterSpacing = 0.8.sp,
                shadow = Shadow(
                    color = Color(0xE6000000),
                    offset = Offset(0f, 2f),
                    blurRadius = 4f
                )
            )
        )
    }
}

@Composable
private fun SellerRubyEmblem(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        val goldBrush = Brush.verticalGradient(
            listOf(Color(0xFFFFF4C2), Color(0xFFE5B34C), Color(0xFF9C6015))
        )

        val outerWing = Path().apply {
            moveTo(cx, h * 0.04f)
            lineTo(w * 0.74f, h * 0.24f)
            lineTo(w * 0.98f, cy)
            lineTo(w * 0.74f, h * 0.76f)
            lineTo(cx, h * 0.96f)
            lineTo(w * 0.26f, h * 0.76f)
            lineTo(w * 0.02f, cy)
            lineTo(w * 0.26f, h * 0.24f)
            close()
        }
        drawPath(path = outerWing, brush = goldBrush)
        drawPath(
            path = outerWing,
            color = Color(0xFF4A1E05),
            style = Stroke(width = 1.dp.toPx(), join = StrokeJoin.Round)
        )

        val innerGem = Path().apply {
            moveTo(cx, h * 0.16f)
            lineTo(w * 0.80f, cy)
            lineTo(cx, h * 0.84f)
            lineTo(w * 0.20f, cy)
            close()
        }
        drawPath(
            path = innerGem,
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFF6E7F), Color(0xFFD9162E), Color(0xFF6B0613)),
                center = Offset(cx * 0.92f, cy * 0.88f),
                radius = w * 0.45f
            )
        )
        drawPath(
            path = innerGem,
            color = Color(0xFFFFE7A0),
            style = Stroke(width = 1.1.dp.toPx(), join = StrokeJoin.Round)
        )

        val topFacet = Path().apply {
            moveTo(cx, h * 0.24f)
            lineTo(w * 0.64f, cy * 0.96f)
            lineTo(cx, cy * 0.96f)
            lineTo(w * 0.36f, cy * 0.96f)
            close()
        }
        drawPath(path = topFacet, color = Color(0x66FFFFFF))
    }
}

@Composable
private fun SellerRankBannerCard(
    item: SellerLeaderboardEntry,
    rank: Int
) {
    var imageFailed by remember(item.avatar) { mutableStateOf(false) }

    val fallbackId = item.accountId.ifBlank { item.userId }
    val displayName = item.name
        .takeIf { it.isNotBlank() && !it.equals("Seller", ignoreCase = true) }
        ?: fallbackId.ifBlank { "Seller" }

    val rankNumberBrush = Brush.verticalGradient(
        listOf(Color(0xFFFFF8DC), Color(0xFFF3D27A), Color(0xFFD1A144))
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.5.dp)
            .background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xFF82121F),
                        0.26f to Color(0xFF5A0B15),
                        0.60f to Color(0xFF33050B),
                        1.00f to Color(0xFF1E0307)
                    )
                )
            )
    ) {
        // Left subtle crimson glow matching reference card lighting
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x55C92237), Color.Transparent),
                        center = Offset(150f, 110f),
                        radius = 340f
                    )
                )
        )

        // Top glossy highlight edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0x99E54B5D),
                            Color(0x66961B2A),
                            Color(0x334A0B13)
                        )
                    )
                )
        )

        // Bottom subtle crimson edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0x6673121F),
                            Color(0x443B0810),
                            Color(0x331F0307)
                        )
                    )
                )
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.width(44.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "TOP",
                    color = Color(0xFFF2E2A9),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    letterSpacing = 2.6.sp,
                    maxLines = 1
                )
                Text(
                    text = rank.toString(),
                    style = TextStyle(
                        brush = rankNumberBrush,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif,
                        shadow = Shadow(
                            color = Color(0xCC000000),
                            offset = Offset(0f, 2f),
                            blurRadius = 4f
                        )
                    ),
                    maxLines = 1
                )
            }

            Spacer(Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(CircleShape)
                    .border(0.8.dp, Color(0x55FFD98E), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (item.avatar.isNotBlank() && !imageFailed) {
                    AsyncImage(
                        model = item.avatar,
                        contentDescription = displayName,
                        modifier = Modifier.fillMaxSize().clip(CircleShape),
                        contentScale = ContentScale.Crop,
                        onError = { imageFailed = true }
                    )
                } else {
                    FallbackUserAvatar(modifier = Modifier.fillMaxSize())
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, end = 8.dp)
            ) {
                Text(
                    text = displayName,
                    color = Color(0xFFFFF0B8),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "ID: $fallbackId",
                    color = Color(0xFFE0CFAF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "%,d".format(item.coins),
                    style = TextStyle(
                        color = Color(0xFFF6DC8B),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontStyle = FontStyle.Italic,
                        shadow = Shadow(
                            color = Color(0xAA000000),
                            offset = Offset(0f, 1.5f),
                            blurRadius = 3f
                        )
                    ),
                    maxLines = 1
                )
                Spacer(Modifier.width(6.dp))
                SellerRubyEmblem(modifier = Modifier.size(22.dp))
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun SellerLeaderboard(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    var period by remember { mutableStateOf("daily") }
    var rows by remember { mutableStateOf<List<SellerLeaderboardEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var showRules by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var isSoundOn by remember { mutableStateOf(true) }
    var topBgLoaded by remember { mutableStateOf(false) }
    val currentSoundOn by rememberUpdatedState(isSoundOn)
    var loudnessEnhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }

    val player = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(
                MediaItem.fromUri(
                    SellerLeaderboardRaw + "VID_20261217_044916_152_bsl.mp4"
                )
            )
            repeatMode = Player.REPEAT_MODE_ONE
            volume = 1f
            playWhenReady = true
            prepare()
        }
    }
    LaunchedEffect(player, isSoundOn, loudnessEnhancer) {
        player.volume = if (isSoundOn) 1f else 0f
        runCatching { loudnessEnhancer?.enabled = isSoundOn }
    }
    DisposableEffect(player) {
        fun attachVolumeBoost(sessionId: Int) {
            if (sessionId <= 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
            runCatching { loudnessEnhancer?.release() }
            loudnessEnhancer = runCatching {
                LoudnessEnhancer(sessionId).apply {
                    setTargetGain(650)
                    enabled = currentSoundOn
                }
            }.getOrNull()
        }

        val analyticsListener = object : AnalyticsListener {
            override fun onAudioSessionIdChanged(
                eventTime: AnalyticsListener.EventTime,
                audioSessionId: Int
            ) {
                attachVolumeBoost(audioSessionId)
            }
        }

        player.addAnalyticsListener(analyticsListener)
        attachVolumeBoost(player.audioSessionId)

        onDispose {
            player.removeAnalyticsListener(analyticsListener)
            runCatching { loudnessEnhancer?.release() }
            loudnessEnhancer = null
            player.playWhenReady = false
            player.release()
        }
    }

    LaunchedEffect(period, refreshNonce) {
        loading = true
        error = ""
        runCatching { fetchSellerLeaderboard(period) }
            .onSuccess { rows = it }
            .onFailure { error = it.message ?: "Could not load leaderboard" }
        loading = false
    }
    LaunchedEffect(period) {
        while (true) {
            delay(20000L)
            runCatching { fetchSellerLeaderboard(period) }
                .onSuccess { rows = it }
                .onFailure { if (rows.isEmpty()) error = it.message ?: "Could not load leaderboard" }
        }
    }

    val periods = listOf("daily" to "Daily", "weekly" to "Weekly", "monthly" to "Monthly")

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentPadding = PaddingValues(bottom = 18.dp)
        ) {
            // Top Background Image in ORIGINAL height & width + Top 1-5 User / Fallback Overlay
            item(key = "top_banner") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = if (topBgLoaded) 0.dp else 380.dp)
                ) {
                    AsyncImage(
                        model = SellerLeaderboardRaw + "IMG_20261217_143325.png",
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(),
                        contentScale = ContentScale.FillWidth,
                        onSuccess = { topBgLoaded = true }
                    )
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0x33000000),
                                        Color(0x44000000),
                                        Color(0xFF000000)
                                    )
                                )
                            )
                    )

                    // TOP SELLERS heading + Top 5 sellers (with fallback avatar) overlaid directly on top image
                    Column(
                        modifier = Modifier
                            .matchParentSize()
                            .statusBarsPadding()
                            .padding(top = 44.dp, bottom = 14.dp, start = 10.dp, end = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TopSellersGoldHeading(text = "TOP SELLERS")
                        Spacer(Modifier.weight(1f))

                        // TOP 1 (Center)
                        SellerPodiumSlot(
                            entry = rows.getOrNull(0),
                            rankIndex = 0,
                            ringSize = 68.dp
                        )

                        // TOP 2 (Left) & TOP 3 (Right)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = (-8).dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            SellerPodiumSlot(
                                entry = rows.getOrNull(1),
                                rankIndex = 1,
                                ringSize = 58.dp
                            )
                            SellerPodiumSlot(
                                entry = rows.getOrNull(2),
                                rankIndex = 2,
                                ringSize = 58.dp
                            )
                        }

                        // TOP 4 (Bottom-Left) & TOP 5 (Bottom-Right)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            SellerPodiumSlot(
                                entry = rows.getOrNull(3),
                                rankIndex = 3,
                                ringSize = 54.dp
                            )
                            SellerPodiumSlot(
                                entry = rows.getOrNull(4),
                                rankIndex = 4,
                                ringSize = 54.dp
                            )
                        }
                    }

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        AsyncImage(
                            model = SellerLeaderboardRaw + "IMG_20261217_144823.png",
                            contentDescription = "Back",
                            modifier = Modifier.size(34.dp).clickable(onClick = onBack),
                            contentScale = ContentScale.Fit
                        )
                        AsyncImage(
                            model = SellerLeaderboardRaw + "IMG_20261217_144755.png",
                            contentDescription = "Leaderboard information",
                            modifier = Modifier.size(32.dp).clickable { showRules = true },
                            contentScale = ContentScale.Fit
                        )
                    }
                    VideoSoundToggleButton(
                        isSoundOn = isSoundOn,
                        onToggle = {
                            isSoundOn = !isSoundOn
                            player.volume = if (isSoundOn) 1f else 0f
                            runCatching { loudnessEnhancer?.enabled = isSoundOn }
                        },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 52.dp, end = 14.dp)
                    )
                }
            }

            item(key = "period_tabs") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth(0.54f)
                            .height(34.dp)
                            .border(1.dp, Color(0xFFD4AF37), RoundedCornerShape(24.dp))
                            .background(Color(0xCC110A17), RoundedCornerShape(24.dp))
                            .padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        periods.forEach { (id, label) ->
                            Box(
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(
                                        if (period == id) Brush.verticalGradient(
                                            listOf(Color(0xFFE7B865), Color(0xFFBA7627), Color(0xFF743410))
                                        ) else Brush.verticalGradient(
                                            listOf(Color.Transparent, Color.Transparent)
                                        )
                                    )
                                    .clickable { period = id },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    label,
                                    color = if (period == id) Color.White else Color(0xFFB9AEBB),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            item(key = "promo_video") {
                AndroidView(
                    factory = { viewContext ->
                        PlayerView(viewContext).apply {
                            this.player = player
                            useController = false
                        }
                    },
                    update = { it.player = player },
                    onRelease = { it.player = null },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 10.dp)
                        .height(170.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }

            itemsIndexed(rows, key = { _, item -> item.userId }) { index, item ->
                SellerRankBannerCard(
                    item = item,
                    rank = index + 1
                )
            }
        }
    }

    if (showRules) {
        AlertDialog(
            onDismissRequest = { showRules = false },
            title = { Text("Top Seller's") },
            text = {
                Text("Seller rankings are based on completed coin transfers made through Seller Center during the selected period. Daily, Weekly and Monthly totals are calculated separately.")
            },
            confirmButton = {
                TextButton(onClick = { showRules = false }) { Text("Got it") }
            }
        )
    }
}
