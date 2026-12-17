package com.hurry.voicechat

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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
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
fun SellerLeaderboard(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    var period by remember { mutableStateOf("daily") }
    var rows by remember { mutableStateOf<List<SellerLeaderboardEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var showRules by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }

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
                Text(
                    text = "Top Seller's",
                    color = Color.White,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(top = 18.dp)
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
                                Box(
                                    Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF4A354D)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (item.avatar.isNotBlank()) {
                                        AsyncImage(
                                            model = item.avatar,
                                            contentDescription = item.name,
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        Text(
                                            item.name.firstOrNull()?.uppercase() ?: "S",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Column(
                                    Modifier.weight(1f).padding(start = 10.dp, end = 6.dp)
                                ) {
                                    Text(
                                        item.name,
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "ID: " + item.accountId.ifBlank { item.userId },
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
