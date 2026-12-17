package com.hurry.voicechat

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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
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

            // Hollow white note heads (matching the given icon)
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

            // Stems and slanted top beam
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

            // Diagonal mute slash when sound is OFF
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
        // Dark 3D drop shadow + metallic edge layer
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
        // Metallic gold gradient front layer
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
private fun SellerRoyalAvatarRing(
    avatarUrl: String,
    displayName: String,
    rankIndex: Int,
    size: Dp = 54.dp
) {
    var imageFailed by remember(avatarUrl) { mutableStateOf(false) }

    val gemColor = when (rankIndex) {
        0 -> Color(0xFFFFF4C2) // Top 1: Royal Diamond / Gold
        1 -> Color(0xFFE52B3B) // Top 2: Ruby Red
        2 -> Color(0xFF2979FF) // Top 3: Sapphire Blue
        3 -> Color(0xFFFF9100) // Top 4: Amber Orange
        4 -> Color(0xFF00C853) // Top 5: Emerald Green
        else -> Color(0xFFD9A641) // Others: Classic Gold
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
        // Inner circular avatar or fallback avatar
        Box(
            modifier = Modifier
                .size(size - 12.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFFE2E4DB), Color(0xFFC2C6B9))
                    )
                ),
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
                // Fallback user avatar matching 2nd image's matte circular badge style
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFFE6E8DF), Color(0xFFBDC2B3))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = displayName.firstOrNull()?.uppercase() ?: "S",
                        color = Color(0xFF5F6558),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Serif
                    )
                }
            }
        }

        // Royal ornate metallic border ring + top jewel accent
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = (this.size.minDimension / 2f) - 4.dp.toPx()

            // Subtle dark outer shadow ring
            drawCircle(
                color = Color(0xB3000000),
                radius = baseRadius + 1.4.dp.toPx(),
                center = center,
                style = Stroke(width = 3.2.dp.toPx())
            )

            // Main sculpted metallic gold border ring
            drawCircle(
                brush = outerRingBrush,
                radius = baseRadius,
                center = center,
                style = Stroke(width = 3.2.dp.toPx())
            )

            // Ornate side crest arcs (trophy-wing feel from 2nd image)
            drawArc(
                brush = innerBevelBrush,
                startAngle = 148f,
                sweepAngle = 64f,
                useCenter = false,
                topLeft = Offset(1.5.dp.toPx(), 1.5.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(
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
                size = androidx.compose.ui.geometry.Size(
                    this.size.width - 3.dp.toPx(),
                    this.size.height - 3.dp.toPx()
                ),
                style = Stroke(width = 1.6.dp.toPx())
            )

            // Dark recessed groove + bright inner gold highlight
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

            // Top royal diamond gem setting at 12 o'clock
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
fun SellerLeaderboard(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    var period by remember { mutableStateOf("daily") }
    var rows by remember { mutableStateOf<List<SellerLeaderboardEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var showRules by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var isSoundOn by remember { mutableStateOf(true) }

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
    LaunchedEffect(player, isSoundOn) {
        player.volume = if (isSoundOn) 1f else 0f
    }
    DisposableEffect(player) {
        onDispose {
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
            .background(Color(0xFF160B18))
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(190.dp)
            ) {
                AsyncImage(
                    model = SellerLeaderboardRaw + "IMG_20261217_143325.png",
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x33000000), Color(0x88000000), Color(0xCC160B18))
                            )
                        )
                )
                TopSellersGoldHeading(
                    text = "TOP SELLERS",
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(top = 18.dp)
                )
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
                    },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(top = 52.dp, end = 14.dp)
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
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
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            AndroidView(
                factory = { viewContext ->
                    PlayerView(viewContext).apply {
                        this.player = player
                        useController = false
                    }
                },
                update = { it.player = player },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .height(170.dp)
                    .clip(RoundedCornerShape(14.dp))
            )

            Text(
                text = when (period) {
                    "weekly" -> "Weekly Top Sellers"
                    "monthly" -> "Monthly Top Sellers"
                    else -> "Daily Top Sellers"
                },
                color = Color(0xFFFFE2A0),
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 8.dp)
            )

            when {
                loading && rows.isEmpty() -> {
                    Column(
                        Modifier.fillMaxWidth().weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        AsyncImage(
                            model = SellerLeaderboardRaw + "IMG_20261217_181029.png",
                            contentDescription = "Loading",
                            modifier = Modifier.size(94.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("Loading sellers...", color = Color.White, fontSize = 13.sp)
                    }
                }
                error.isNotBlank() && rows.isEmpty() -> {
                    Column(
                        Modifier.fillMaxWidth().weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(error, color = Color.White, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = {
                            refreshNonce++
                            loading = true
                            error = ""
                        }) { Text("Retry") }
                    }
                }
                rows.isEmpty() -> {
                    Box(
                        Modifier.fillMaxWidth().weight(1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No seller transactions for this period yet.", color = Color(0xFFB9AEBB))
                    }
                }
                else -> {
                    LazyColumn(
                        Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(rows, key = { _, item -> item.userId }) { index, item ->
                            val fallbackId = item.accountId.ifBlank { item.userId }
                            val displayName = item.name
                                .takeIf { it.isNotBlank() && !it.equals("Seller", ignoreCase = true) }
                                ?: fallbackId.ifBlank { "Seller" }

                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(13.dp))
                                    .background(Color(0xFF281B2C))
                                    .border(1.dp, Color(0xFF59434F), RoundedCornerShape(13.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = (index + 1).toString(),
                                    color = when (index) {
                                        0 -> Color(0xFFFFD76A)
                                        1 -> Color(0xFFD6DCE8)
                                        2 -> Color(0xFFD99B69)
                                        else -> Color(0xFFB9AEBB)
                                    },
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.width(30.dp),
                                    textAlign = TextAlign.Center
                                )
                                SellerRoyalAvatarRing(
                                    avatarUrl = item.avatar,
                                    displayName = displayName,
                                    rankIndex = index,
                                    size = 54.dp
                                )
                                Column(
                                    Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.Black.copy(alpha = 0.70f))
                                            .border(
                                                width = 0.6.dp,
                                                brush = Brush.horizontalGradient(
                                                    listOf(
                                                        Color.Transparent,
                                                        Color(0x99D4AF37),
                                                        Color.Transparent
                                                    )
                                                ),
                                                shape = RoundedCornerShape(6.dp)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = displayName,
                                            color = Color(0xFFFFF8E7),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Serif,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        "ID: " + fallbackId,
                                        color = Color(0xFFB9AEBB),
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "%,d".format(item.coins),
                                        color = Color(0xFFFFD76A),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "${item.transferCount} transfers",
                                        color = Color(0xFFB9AEBB),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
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
