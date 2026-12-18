package com.hurry.voicechat

import android.media.audiofx.LoudnessEnhancer
import androidx.annotation.OptIn
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import coil3.compose.AsyncImage
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val SellerLeaderboardRaw =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/khai_dev2/main/public/"
private const val SellerLeaderboardApi = "https://zyora-group-voice-chat.onrender.com"
private const val SellerPodiumCoinIconUrl =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000b2d481fd8cd233482dbeb9ef.png"

private data class SellerLeaderboardEntry(
    val userId: String,
    val accountId: String,
    val name: String,
    val avatar: String,
    val coins: Long,
    val transferCount: Int
)

private fun formatPeriodRemainingTime(period: String, nowMillis: Long): String {
    val target = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        when (period) {
            "weekly" -> {
                val dow = get(Calendar.DAY_OF_WEEK)
                val daysToNextMonday = if (dow == Calendar.SUNDAY) 1 else (Calendar.SATURDAY - dow + 2)
                add(Calendar.DAY_OF_YEAR, daysToNextMonday)
            }
            "monthly" -> {
                set(Calendar.DAY_OF_MONTH, 1)
                add(Calendar.MONTH, 1)
            }
            else -> {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    val diffSeconds = ((target.timeInMillis - nowMillis) / 1000L).coerceAtLeast(0L)
    val days = diffSeconds / 86400L
    val hours = (diffSeconds % 86400L) / 3600L
    val minutes = (diffSeconds % 3600L) / 60L
    val seconds = diffSeconds % 60L

    return if (days > 0L) {
        String.format(Locale.US, "%d Days %02d:%02d:%02d", days, hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }
}

@Composable
private fun SellerCountdownDropdownBadge(
    selectedPeriod: String,
    nowMillis: Long,
    onSelectPeriod: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val redAccent = Color(0xFFFF404E)
    val currentTimeText = remember(selectedPeriod, nowMillis) {
        formatPeriodRemainingTime(selectedPeriod, nowMillis)
    }

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color.Black.copy(alpha = 0.58f))
                .border(0.8.dp, redAccent.copy(alpha = 0.55f), RoundedCornerShape(50))
                .clickable { expanded = !expanded }
                .padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(modifier = Modifier.size(13.dp)) {
                val strokePx = 1.3.dp.toPx()
                val center = Offset(size.width / 2f, size.height / 2f)
                val radius = (size.minDimension / 2f) - strokePx / 2f
                drawCircle(
                    color = redAccent,
                    radius = radius,
                    center = center,
                    style = Stroke(width = strokePx)
                )
                drawLine(
                    color = redAccent,
                    start = center,
                    end = Offset(center.x, center.y - radius * 0.56f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = redAccent,
                    start = center,
                    end = Offset(center.x + radius * 0.48f, center.y),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }

            Spacer(Modifier.width(5.dp))

            Text(
                text = "Ends in: $currentTimeText",
                color = redAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false
            )

            Spacer(Modifier.width(5.dp))

            Canvas(modifier = Modifier.size(10.dp)) {
                val strokePx = 1.5.dp.toPx()
                val path = Path().apply {
                    if (expanded) {
                        moveTo(size.width * 0.15f, size.height * 0.68f)
                        lineTo(size.width * 0.50f, size.height * 0.30f)
                        lineTo(size.width * 0.85f, size.height * 0.68f)
                    } else {
                        moveTo(size.width * 0.15f, size.height * 0.32f)
                        lineTo(size.width * 0.50f, size.height * 0.70f)
                        lineTo(size.width * 0.85f, size.height * 0.32f)
                    }
                }
                drawPath(
                    path = path,
                    color = redAccent,
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .background(Color(0xF2140407))
                .border(0.8.dp, redAccent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
        ) {
            val options = listOf(
                "daily" to "Daily",
                "weekly" to "Weekly",
                "monthly" to "Monthly"
            )
            options.forEach { (id, label) ->
                val isSelected = selectedPeriod == id
                val optionTime = formatPeriodRemainingTime(id, nowMillis)
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = label,
                                color = if (isSelected) redAccent else Color(0xFFFFB3B8),
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold
                            )
                            Text(
                                text = "Ends in: $optionTime",
                                color = redAccent.copy(alpha = if (isSelected) 1f else 0.85f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    },
                    onClick = {
                        onSelectPeriod(id)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun SellerCountdownBannerStrip(
    selectedPeriod: String,
    nowMillis: Long,
    modifier: Modifier = Modifier
) {
    val periodLabel = when (selectedPeriod) {
        "weekly" -> "Weekly"
        "monthly" -> "Monthly"
        else -> "Daily"
    }
    val remainingTime = remember(selectedPeriod, nowMillis) {
        formatPeriodRemainingTime(selectedPeriod, nowMillis)
    }

    val blackFadeBrush = Brush.horizontalGradient(
        colorStops = arrayOf(
            0.00f to Color.Transparent,
            0.12f to Color.Black.copy(alpha = 0.70f),
            0.50f to Color.Black.copy(alpha = 0.70f),
            0.88f to Color.Black.copy(alpha = 0.70f),
            1.00f to Color.Transparent
        )
    )

    val goldenFadeBorderBrush = Brush.horizontalGradient(
        colorStops = arrayOf(
            0.00f to Color.Transparent,
            0.12f to Color(0xFFB88E44),
            0.50f to Color(0xFFFFE7B3),
            0.88f to Color(0xFFB88E44),
            1.00f to Color.Transparent
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(blackFadeBrush),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.TopCenter)
                .background(goldenFadeBorderBrush)
        )

        Text(
            text = "Countdown: $remainingTime ($periodLabel)",
            color = Color(0xFFFFF3DF),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.BottomCenter)
                .background(goldenFadeBorderBrush)
        )
    }
}

@Composable
private fun SellerPeriodRoyalTabs(
    selectedPeriod: String,
    onSelectPeriod: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .width(144.dp)
            .height(30.dp)
    ) {
        // Outer royal dark-brown hexagonal frame with champagne-gold border & pointed end ornaments
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cy = h / 2f
            val tipInset = 3.2.dp.toPx()
            val chamfer = 6.5.dp.toPx()
            val strokePad = 1.dp.toPx()

            val outerPath = Path().apply {
                moveTo(tipInset, cy)
                lineTo(tipInset + chamfer, strokePad)
                lineTo(w - tipInset - chamfer, strokePad)
                lineTo(w - tipInset, cy)
                lineTo(w - tipInset - chamfer, h - strokePad)
                lineTo(tipInset + chamfer, h - strokePad)
                close()
            }

            // Dark royal espresso fill
            drawPath(
                path = outerPath,
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xEB1A0B05),
                        0.45f to Color(0xEB2F1509),
                        1.00f to Color(0xEB472210)
                    )
                )
            )

            // Subtle dark inner outline
            val innerInset = 2.dp.toPx()
            val innerPath = Path().apply {
                moveTo(tipInset + innerInset * 0.8f, cy)
                lineTo(tipInset + chamfer + innerInset * 0.4f, strokePad + innerInset)
                lineTo(w - tipInset - chamfer - innerInset * 0.4f, strokePad + innerInset)
                lineTo(w - tipInset - innerInset * 0.8f, cy)
                lineTo(w - tipInset - chamfer - innerInset * 0.4f, h - strokePad - innerInset)
                lineTo(tipInset + chamfer + innerInset * 0.4f, h - strokePad - innerInset)
                close()
            }
            drawPath(
                path = innerPath,
                color = Color(0x66D9B37C),
                style = Stroke(width = 0.6.dp.toPx(), join = StrokeJoin.Round)
            )

            // Outer metallic pale-gold border
            drawPath(
                path = outerPath,
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color(0xFFFFF4DC),
                        0.35f to Color(0xFFDDC195),
                        0.68f to Color(0xFFC29A63),
                        1.00f to Color(0xFFF7E2BD)
                    )
                ),
                style = Stroke(width = 1.35.dp.toPx(), join = StrokeJoin.Round)
            )

            // Left ornamental golden tip
            val leftTip = Path().apply {
                moveTo(0f, cy)
                lineTo(tipInset + 1.2.dp.toPx(), cy - 3.dp.toPx())
                lineTo(tipInset + 0.4.dp.toPx(), cy)
                lineTo(tipInset + 1.2.dp.toPx(), cy + 3.dp.toPx())
                close()
            }
            drawPath(path = leftTip, color = Color(0xFFF6DFB5))

            // Right ornamental golden tip
            val rightTip = Path().apply {
                moveTo(w, cy)
                lineTo(w - tipInset - 1.2.dp.toPx(), cy - 3.dp.toPx())
                lineTo(w - tipInset - 0.4.dp.toPx(), cy)
                lineTo(w - tipInset - 1.2.dp.toPx(), cy + 3.dp.toPx())
                close()
            }
            drawPath(path = rightTip, color = Color(0xFFF6DFB5))
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("daily" to "Daily", "weekly" to "Weekly", "monthly" to "Monthly")
                .forEach { (key, label) ->
                    val selected = selectedPeriod == key
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectPeriod(key) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val w = size.width
                                val h = size.height
                                val cy = h / 2f
                                val cut = 5.dp.toPx()
                                val padY = 0.6.dp.toPx()

                                val pillPath = Path().apply {
                                    moveTo(0f, cy)
                                    lineTo(cut, padY)
                                    lineTo(w - cut, padY)
                                    lineTo(w, cy)
                                    lineTo(w - cut, h - padY)
                                    lineTo(cut, h - padY)
                                    close()
                                }

                                // Glossy luminous golden-champagne selected fill
                                drawPath(
                                    path = pillPath,
                                    brush = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.00f to Color(0xFFFFFCF3),
                                            0.34f to Color(0xFFFCE2BA),
                                            0.56f to Color(0xFFD98742),
                                            0.78f to Color(0xFFEDA969),
                                            1.00f to Color(0xFFFFEAC8)
                                        )
                                    )
                                )

                                // Soft warm highlight glow on lower center
                                drawPath(
                                    path = pillPath,
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color(0x66FFFDF5),
                                            Color.Transparent
                                        ),
                                        center = Offset(w * 0.50f, h * 0.25f),
                                        radius = w * 0.55f
                                    )
                                )

                                // Tiny golden sparkles inside selected pill
                                drawCircle(
                                    color = Color(0xE6FFFDF5),
                                    radius = 1.2.dp.toPx(),
                                    center = Offset(w * 0.19f, h * 0.72f)
                                )
                                drawCircle(
                                    color = Color(0xCCFFEBC9),
                                    radius = 0.8.dp.toPx(),
                                    center = Offset(w * 0.28f, h * 0.64f)
                                )
                                drawCircle(
                                    color = Color(0xCCFFFDF5),
                                    radius = 0.9.dp.toPx(),
                                    center = Offset(w * 0.80f, h * 0.70f)
                                )

                                // Outer bronze bevel stroke
                                drawPath(
                                    path = pillPath,
                                    color = Color(0xCC6D3A14),
                                    style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round)
                                )

                                // Inner crisp pale-gold rim
                                val innerPad = 1.dp.toPx()
                                val innerPill = Path().apply {
                                    moveTo(innerPad, cy)
                                    lineTo(cut + innerPad * 0.4f, padY + innerPad)
                                    lineTo(w - cut - innerPad * 0.4f, padY + innerPad)
                                    lineTo(w - innerPad, cy)
                                    lineTo(w - cut - innerPad * 0.4f, h - padY - innerPad)
                                    lineTo(cut + innerPad * 0.4f, h - padY - innerPad)
                                    close()
                                }
                                drawPath(
                                    path = innerPill,
                                    brush = Brush.verticalGradient(
                                        listOf(
                                            Color(0xFFFFF8E6),
                                            Color(0xFFD79B59),
                                            Color(0xFFFFE9C6)
                                        )
                                    ),
                                    style = Stroke(width = 0.9.dp.toPx(), join = StrokeJoin.Round)
                                )
                            }
                        }

                        Text(
                            text = label,
                            color = if (selected) Color(0xFF421E07) else Color(0xFFD0C3B7),
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
        }
    }
}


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
            maxLines = 1,
            softWrap = false,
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
            maxLines = 1,
            softWrap = false,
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
        modifier = modifier
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFE2E6EC), Color(0xFFBFC6D1))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val silhouetteColor = Color(0xFF7B8494)

            // User head
            drawCircle(
                color = silhouetteColor,
                radius = w * 0.19f,
                center = Offset(w * 0.50f, h * 0.36f)
            )

            // User body / shoulders
            drawOval(
                color = silhouetteColor,
                topLeft = Offset(w * 0.16f, h * 0.60f),
                size = Size(w * 0.68f, h * 0.54f)
            )
        }
    }
}

@Composable
private fun SellerRoyalAvatarRing(
    avatarUrl: String,
    displayName: String,
    size: Dp = 54.dp
) {
    var imageFailed by remember(avatarUrl) { mutableStateOf(false) }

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
        }
    }
}

@Composable
private fun SellerPodiumSlot(
    entry: SellerLeaderboardEntry?,
    ringSize: Dp,
    modifier: Modifier = Modifier
) {
    val fallbackId = entry?.accountId?.ifBlank { entry.userId }.orEmpty()
    val displayName = entry?.name
        ?.takeIf { it.isNotBlank() && !it.equals("Seller", ignoreCase = true) }
        ?: fallbackId.ifBlank { "Zyora_Seller" }
    val displayCoins = "%,d".format(entry?.coins ?: 0L)

    val blackFadeBrush = Brush.horizontalGradient(
        colorStops = arrayOf(
            0.00f to Color.Transparent,
            0.16f to Color.Black.copy(alpha = 0.70f),
            0.50f to Color.Black.copy(alpha = 0.70f),
            0.84f to Color.Black.copy(alpha = 0.70f),
            1.00f to Color.Transparent
        )
    )

    val goldenFadeBorderBrush = Brush.horizontalGradient(
        colorStops = arrayOf(
            0.00f to Color.Transparent,
            0.16f to Color(0xFFD4AF37),
            0.50f to Color(0xFFFFE596),
            0.84f to Color(0xFFD4AF37),
            1.00f to Color.Transparent
        )
    )

    Column(
        modifier = modifier.widthIn(min = 88.dp, max = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SellerRoyalAvatarRing(
            avatarUrl = entry?.avatar.orEmpty(),
            displayName = displayName,
            size = ringSize
        )
        Spacer(Modifier.height(3.dp))
        Box(
            modifier = Modifier
                .width(IntrinsicSize.Max)
                .widthIn(min = 88.dp)
                .background(blackFadeBrush),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.TopCenter)
                    .background(goldenFadeBorderBrush)
            )
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 1.5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                Text(
                    text = displayName,
                    style = TextStyle(
                        color = Color(0xFFFFF8E7),
                        fontSize = 11.sp,
                        lineHeight = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Serif,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = LineHeightStyle(
                            alignment = LineHeightStyle.Alignment.Center,
                            trim = LineHeightStyle.Trim.Both
                        )
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    AsyncImage(
                        model = SellerPodiumCoinIconUrl,
                        contentDescription = null,
                        modifier = Modifier.size(13.dp),
                        contentScale = ContentScale.Fit
                    )
                    Spacer(Modifier.width(3.dp))
                    Text(
                        text = displayCoins,
                        style = TextStyle(
                            color = Color(0xFFFFE596),
                            fontSize = 12.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both
                            ),
                            shadow = Shadow(
                                color = Color(0xE6000000),
                                offset = Offset(0f, 1.5f),
                                blurRadius = 3f
                            )
                        ),
                        maxLines = 1
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .align(Alignment.BottomCenter)
                    .background(goldenFadeBorderBrush)
            )
        }
    }
}

@Composable
private fun SellerRankBannerCard(
    item: SellerLeaderboardEntry?,
    rank: Int
) {
    val avatarUrl = item?.avatar.orEmpty()
    var imageFailed by remember(avatarUrl) { mutableStateOf(false) }

    val fallbackId = item?.accountId?.ifBlank { item.userId }.orEmpty()
    val displayName = item?.name
        ?.takeIf { it.isNotBlank() && !it.equals("Seller", ignoreCase = true) }
        ?: item?.accountId?.takeIf { it.isNotBlank() }
        ?: "Zyora_Seller"
    val displayCoins = "%,d".format(item?.coins ?: 0L)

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
                        0.00f to Color(0xFF9E1122),
                        0.28f to Color(0xFF6B0915),
                        0.62f to Color(0xFF3A040B),
                        1.00f to Color(0xFF1F0206)
                    )
                )
            )
    ) {
        // Left crimson radial glow matching reference card lighting
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x66E01E37), Color.Transparent),
                        center = Offset(160f, 110f),
                        radius = 360f
                    )
                )
        )

        // Top glossy red highlight edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xB3FF5266),
                            Color(0x66B81D30),
                            Color(0x26590A14)
                        )
                    )
                )
        )

        // Bottom subtle dark red edge
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0x808A1322),
                            Color(0x4D470710),
                            Color(0x26240307)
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
                if (fallbackId.isNotBlank()) {
                    Text(
                        text = "ID: $fallbackId",
                        color = Color(0xFFE0CFAF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = displayCoins,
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
                AsyncImage(
                    model = SellerPodiumCoinIconUrl,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    contentScale = ContentScale.Fit
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun SellerLeaderboard(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    var period by remember { mutableStateOf("daily") }
    // Keep all three period datasets in this screen's state. Tab changes only
    // switch the displayed list and never trigger another network request.
    var periodRows by remember { mutableStateOf<Map<String, List<SellerLeaderboardEntry>>>(emptyMap()) }
    val rows = periodRows[period].orEmpty()
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    var showRules by remember { mutableStateOf(false) }
    var isSoundOn by remember { mutableStateOf(true) }
    var topBgLoaded by remember { mutableStateOf(false) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val currentSoundOn by rememberUpdatedState(isSoundOn)
    var loudnessEnhancer by remember { mutableStateOf<LoudnessEnhancer?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    // Background audio only from the video (no video view rendered anywhere)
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

    // One initial load fetches Daily, Weekly and Monthly together.
    // Switching tabs reuses these in-memory results: no spinner and no API call.
    LaunchedEffect(Unit) {
        loading = true
        error = ""
        val loaded = linkedMapOf<String, List<SellerLeaderboardEntry>>()
        listOf("daily", "weekly", "monthly").forEach { key ->
            runCatching { fetchSellerLeaderboard(key) }
                .onSuccess { loaded[key] = it }
                .onFailure { if (error.isBlank()) error = it.message ?: "Could not load leaderboard" }
        }
        periodRows = loaded
        if (loaded.isNotEmpty()) error = ""
        loading = false
    }

    // Ranks 6-7 always stay visible as the two default-capable cards.
    // Ranks 8-15 appear only when a real seller with a usable avatar exists.
    val extraSellerRows = (8..15).mapNotNull { rank ->
        rows.getOrNull(rank - 1)
            ?.takeIf { it.userId.isNotBlank() && it.avatar.isNotBlank() }
            ?.let { rank to it }
    }
    val listCardCount = 2 + extraSellerRows.size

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
            // Top Background Image in ORIGINAL height & width (NO dimming) + Top 1-5 User / Fallback Overlay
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

                    // Show one clean default seller state when no seller has transferred coins.
                    BoxWithConstraints(
                        modifier = Modifier.matchParentSize()
                    ) {
                        // Keep all five podium slots visible. Real seller data replaces
                        // each default slot as soon as that rank has a qualifying seller.
                        // Top 5 sellers positioned directly over their respective trophies.
                        // TOP 1 (Center Trophy) - 4dp extra niche
                        SellerPodiumSlot(
                            entry = rows.getOrNull(0),
                            ringSize = 68.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset(
                                    x = 0.dp,
                                    y = maxHeight * 0.295f + 12.dp
                                )
                        )

                        // TOP 2 (Mid-Left Trophy) - 8dp extra niche
                        SellerPodiumSlot(
                            entry = rows.getOrNull(1),
                            ringSize = 58.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset(
                                    x = maxWidth * (-0.325f) + 2.dp,
                                    y = maxHeight * 0.385f + 22.dp
                                )
                        )

                        // TOP 3 (Mid-Right Trophy) - 10dp extra niche
                        SellerPodiumSlot(
                            entry = rows.getOrNull(2),
                            ringSize = 58.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset(
                                    x = maxWidth * 0.335f,
                                    y = maxHeight * 0.405f + 27.dp
                                )
                        )

                        // TOP 4 (Bottom-Left Trophy) - 15dp extra niche
                        SellerPodiumSlot(
                            entry = rows.getOrNull(3),
                            ringSize = 54.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset(
                                    x = maxWidth * (-0.255f) + 2.dp,
                                    y = maxHeight * 0.625f + 30.dp
                                )
                        )

                        // TOP 5 (Bottom-Right Trophy) - 2dp extra left + 17dp extra niche
                        SellerPodiumSlot(
                            entry = rows.getOrNull(4),
                            ringSize = 54.dp,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset(
                                    x = maxWidth * 0.245f - 4.dp,
                                    y = maxHeight * 0.650f + 34.dp
                                )
                        )
                    }

                    Row(
                        Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopStart)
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
                            model = SellerLeaderboardRaw + "IMG_20261218_002359.png",
                            contentDescription = null,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .padding(horizontal = 6.dp),
                            contentScale = ContentScale.Fit
                        )
                        AsyncImage(
                            model = SellerLeaderboardRaw + "IMG_20261217_144755.png",
                            contentDescription = "Leaderboard information",
                            modifier = Modifier.size(32.dp).clickable { showRules = true },
                            contentScale = ContentScale.Fit
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopStart)
                            .statusBarsPadding()
                            .padding(top = 52.dp, start = 14.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SellerPeriodRoyalTabs(
                            selectedPeriod = period,
                            onSelectPeriod = { period = it }
                        )
                        VideoSoundToggleButton(
                            isSoundOn = isSoundOn,
                            onToggle = {
                                isSoundOn = !isSoundOn
                                player.volume = if (isSoundOn) 1f else 0f
                                runCatching { loudnessEnhancer?.enabled = isSoundOn }
                            }
                        )
                    }
                }
            }

            // Countdown Strip directly above TOP 6 card (Black/70 with faded golden borders)
            item(key = "countdown_strip") {
                SellerCountdownBannerStrip(
                    selectedPeriod = period,
                    nowMillis = nowMillis
                )
            }

            // Red Rank Banner Cards directly below Countdown Strip (TOP 6 onwards)
            items(
                count = listCardCount,
                key = { idx ->
                    val rank = idx + 6
                    rows.getOrNull(rank - 1)?.userId?.takeIf { it.isNotBlank() }
                        ?: "placeholder_rank_$rank"
                }
            ) { idx ->
                val rank = if (idx < 2) idx + 6 else extraSellerRows[idx - 2].first
                val seller = if (idx < 2) rows.getOrNull(rank - 1) else extraSellerRows[idx - 2].second
                SellerRankBannerCard(
                    item = seller,
                    rank = rank
                )
            }
        }
        if (loading) ZyoraLoadingCard(loading = loading)
    }

    if (showRules) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showRules = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val cardShape = RoundedCornerShape(14.dp)
            val buttonShape = RoundedCornerShape(12.dp)
            val goldenBorderBrush = Brush.verticalGradient(
                listOf(Color(0xFFF3D578), Color(0xFFC59B38), Color(0xFFE5C158))
            )
            val cardBgColors = listOf(Color(0xFF5A0A12), Color(0xFF3D050A), Color(0xFF260205))
            val buttonBgColors = listOf(Color(0xFF7A121C), Color(0xFF4A080F))

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable { showRules = false },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .clip(cardShape)
                        .background(Brush.verticalGradient(colors = cardBgColors))
                        .border(1.5.dp, goldenBorderBrush, cardShape)
                        .clickable(enabled = false) {}
                        .padding(horizontal = 18.dp, vertical = 20.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "Rules",
                            style = TextStyle(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.White, Color(0xFFFCE28B), Color(0xFFE5B83B))
                                ),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                        Text(
                            text = "Seller Rankings are based on Offline Recharge of User's from Seller center During the Selected period. Daily, Weekly, Monthly Totals are calculated Separately.",
                            color = Color.White.copy(alpha = 0.92f),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Seller Rewards (from Total Selling Coins)",
                            color = Color(0xFFFFE39A),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(7.dp))
                        listOf(
                            "Top 1 — 1%",
                            "Top 2 — 0.70%",
                            "Top 3 — 0.50%",
                            "Top 4 — 0.30%",
                            "Top 5–10 — 0.20%"
                        ).forEach { reward ->
                            Text(
                                text = reward,
                                color = Color.White.copy(alpha = 0.95f),
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Start,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.height(18.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .clip(buttonShape)
                                .background(Brush.verticalGradient(colors = buttonBgColors))
                                .border(1.5.dp, Color(0xFFE5C158), buttonShape)
                                .clickable { showRules = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Got it",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}
