package com.hurry.voicechat

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil3.compose.AsyncImage
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.AsyncImagePainter
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.client.Ack
import io.socket.emitter.Emitter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

private object LeaderboardChromaCache {
    val images = object : LruCache<String, ImageBitmap>(16 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            ((value.width.toLong() * value.height.toLong() * 4L) / 1024L)
                .coerceAtLeast(1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

// SMART MEMORY + DISK CACHE (Baar-baar loading na ho, aur cache se fast load ho)
private object LeaderboardSmartCache {
    private const val PREF_NAME = "zyora_leaderboard_smart_cache_v1"
    private val lock = Any()
    private val memory = linkedMapOf<String, ZyoraLeaderboardData>()
    @Volatile
    var initialSplashCompleted: Boolean = false
    @Volatile
    private var diskHydrated: Boolean = false

    fun snapshot(): Map<String, ZyoraLeaderboardData> = synchronized(lock) {
        memory.toMap()
    }

    fun get(key: String): ZyoraLeaderboardData? = synchronized(lock) {
        memory[key]
    }

    fun hasAllTabs(period: String): Boolean = synchronized(lock) {
        memory.containsKey("honour|$period") &&
            memory.containsKey("charm|$period") &&
            memory.containsKey("room|$period")
    }

    fun putIfChanged(context: Context, key: String, incoming: ZyoraLeaderboardData): Pair<ZyoraLeaderboardData, Boolean> {
        val result: Pair<ZyoraLeaderboardData, Boolean> = synchronized(lock) {
            val previous = memory[key]
            val merged = reconcileLeaderboardData(previous, incoming)
            val changed = previous == null || merged !== previous
            if (changed) {
                memory[key] = merged
            }
            merged to changed
        }
        if (result.second) {
            saveKeyToDisk(context, key, result.first)
        }
        return result
    }

    fun hydrateFromDiskIfNeeded(context: Context): Map<String, ZyoraLeaderboardData> {
        if (diskHydrated) return snapshot()
        val loaded = linkedMapOf<String, ZyoraLeaderboardData>()
        runCatching {
            val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            for ((key, value) in prefs.all) {
                val rawJson = value as? String ?: continue
                parseLeaderboardData(rawJson)?.let { loaded[key] = it }
            }
        }
        synchronized(lock) {
            for ((k, v) in loaded) {
                if (!memory.containsKey(k)) {
                    memory[k] = v
                }
            }
            diskHydrated = true
            return memory.toMap()
        }
    }

    private fun saveKeyToDisk(context: Context, key: String, data: ZyoraLeaderboardData) {
        runCatching {
            val root = JSONObject().apply {
                put("endsAt", data.endsAt)
                val arr = JSONArray()
                data.rows.forEach { row ->
                    arr.put(
                        JSONObject().apply {
                            put("id", row.id)
                            put("name", row.name)
                            put("image", row.image)
                            put("coins", row.coins)
                            put("country", row.country)
                            put("gender", row.gender)
                            put("level", row.level)
                            put("ownerId", row.ownerId)
                            put("ownerName", row.ownerName)
                            put("isRoom", row.isRoom)
                            put("rank", row.rank)
                        }
                    )
                }
                put("rows", arr)
            }
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(key, root.toString())
                .apply()
        }
    }

    private fun parseLeaderboardData(rawJson: String): ZyoraLeaderboardData? = runCatching {
        val obj = JSONObject(rawJson)
        val endsAt = obj.optLong("endsAt", 0L)
        val arr = obj.optJSONArray("rows") ?: JSONArray()
        val rows = ArrayList<ZyoraRank>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            rows.add(
                ZyoraRank(
                    id = item.optString("id"),
                    name = item.optString("name"),
                    image = item.optString("image"),
                    coins = item.optLong("coins"),
                    country = item.optString("country"),
                    gender = item.optString("gender"),
                    level = item.optInt("level"),
                    ownerId = item.optString("ownerId"),
                    ownerName = item.optString("ownerName"),
                    isRoom = item.optBoolean("isRoom"),
                    rank = item.optInt("rank")
                )
            )
        }
        ZyoraLeaderboardData(rows, endsAt)
    }.getOrNull()
}

// SMART DIFF RECONCILER: Poora list rewrite/reload nahi karega, sirf + / - / changed user update karega
private fun reconcileLeaderboardData(
    existing: ZyoraLeaderboardData?,
    incoming: ZyoraLeaderboardData
): ZyoraLeaderboardData {
    if (existing == null) return incoming
    val existingByKey = HashMap<String, ZyoraRank>(existing.rows.size)
    existing.rows.forEachIndexed { idx, row ->
        val stableKey = row.id.ifBlank { "empty_${row.rank.takeIf { it > 0 } ?: (idx + 1)}" }
        existingByKey[stableKey] = row
    }
    var anyRowChanged = incoming.rows.size != existing.rows.size
    val mergedRows = ArrayList<ZyoraRank>(incoming.rows.size)
    incoming.rows.forEachIndexed { idx, newRow ->
        val stableKey = newRow.id.ifBlank { "empty_${newRow.rank.takeIf { it > 0 } ?: (idx + 1)}" }
        val oldRow = existingByKey[stableKey]
        val finalRow = if (oldRow != null && oldRow == newRow) oldRow else newRow
        if (!anyRowChanged && (idx >= existing.rows.size || existing.rows[idx] !== finalRow)) {
            anyRowChanged = true
        }
        mergedRows.add(finalRow)
    }
    if (!anyRowChanged && existing.endsAt == incoming.endsAt) {
        return existing
    }
    return ZyoraLeaderboardData(mergedRows, incoming.endsAt)
}

// IMAGE JAISA SAME-TO-SAME WHITE SPLASH LOADING PAGE
@Composable
private fun LeaderboardSplashLoadingPage(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "leaderboardSplashProgress"
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {},
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFC5C7C9))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(animatedProgress.coerceIn(0.03f, 1f))
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF3BD5E6))
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Loading...",
                color = Color(0xFF707070),
                fontSize = 17.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                textAlign = TextAlign.Center
            )
        }
    }
}

// FIXED LEVEL BADGE (Lv.1 aur Lv.10+ exact same X, Y slot me, 0.5dp upar)
@Composable
private fun LeaderboardLevelBadge(level: Int, raw: String) {
    val badgeFontSize = when {
        level >= 10 -> 6.6.sp
        else -> 7.sp
    }
    Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = Modifier.height(16.dp).width(34.dp)
    ) {
        AsyncImage(
            model = raw + zyoraLevelBadgeAsset(level),
            contentDescription = "Level",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
            colorFilter = zyoraLevelColorFilter(level)
        )
        Box(
            modifier = Modifier
                .padding(end = 4.dp)
                .offset(x = if (level >= 10) 0.dp else 1.dp, y = if (level < 10) (-3.5).dp else (-2.5).dp)
                .width(14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Lv.$level",
                color = Color.White,
                fontSize = badgeFontSize,
                letterSpacing = if (level >= 10) (-0.2).sp else 0.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center
            )
        }
    }
}

// BLACK CARD ORNATE GOLDEN CORNER BORDER (Same as Image)
@Composable
private fun OrnateCardCornerDecoration(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val goldLight = Color(0xFFF3DFA2)
        val goldMain = Color(0xFFD4AF37)
        val goldDark = Color(0xFF8C6B23)
        val strokeThin = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val strokeMed = Stroke(width = 3.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Inner top horizontal subtle golden line
        drawLine(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.15f to goldMain.copy(alpha = 0.7f),
                0.5f to goldLight.copy(alpha = 0.85f),
                0.85f to goldMain.copy(alpha = 0.7f),
                1f to Color.Transparent
            ),
            start = Offset(w * 0.14f, 12f),
            end = Offset(w * 0.86f, 12f),
            strokeWidth = 1.8f
        )

        // Helper to draw symmetrical corner flourish (dir = 1f for left, -1f for right)
        fun drawCorner(isRight: Boolean) {
            fun px(x: Float) = if (isRight) w - x else x

            // Outer sweeping top-to-side curl
            val mainCurl = Path().apply {
                moveTo(px(14f), 20f)
                cubicTo(px(34f), 10f, px(64f), 8f, px(108f), 14f)
            }
            drawPath(mainCurl, color = goldLight, style = strokeMed)

            // Secondary top leaf curve
            val topLeaf = Path().apply {
                moveTo(px(18f), 16f)
                cubicTo(px(42f), 28f, px(66f), 22f, px(84f), 12f)
            }
            drawPath(topLeaf, color = goldMain, style = strokeThin)

            // Inner small top scroll
            val innerTopScroll = Path().apply {
                moveTo(px(48f), 16f)
                cubicTo(px(58f), 6f, px(72f), 6f, px(70f), 16f)
            }
            drawPath(innerTopScroll, color = goldLight, style = strokeThin)

            // Outer vertical sweeping curve going down the side
            val sideSweep = Path().apply {
                moveTo(px(14f), 20f)
                cubicTo(px(10f), 60f, px(16f), 110f, px(12f), 175f)
            }
            drawPath(
                sideSweep,
                brush = Brush.verticalGradient(
                    0f to goldLight,
                    0.7f to goldMain,
                    1f to Color.Transparent
                ),
                style = strokeMed
            )

            // Inner side leaf 1 (upper)
            val sideLeaf1 = Path().apply {
                moveTo(px(15f), 24f)
                cubicTo(px(36f), 36f, px(44f), 62f, px(26f), 86f)
                cubicTo(px(20f), 70f, px(24f), 46f, px(15f), 24f)
            }
            drawPath(sideLeaf1, color = goldLight, style = strokeThin)

            // Inner side leaf 2 (middle)
            val sideLeaf2 = Path().apply {
                moveTo(px(14f), 78f)
                cubicTo(px(32f), 92f, px(34f), 122f, px(16f), 148f)
            }
            drawPath(sideLeaf2, color = goldMain, style = strokeThin)

            // Inner side leaf 3 (lower taper)
            val sideLeaf3 = Path().apply {
                moveTo(px(14f), 118f)
                cubicTo(px(26f), 134f, px(24f), 156f, px(13f), 178f)
            }
            drawPath(
                sideLeaf3,
                brush = Brush.verticalGradient(
                    0f to goldMain,
                    1f to Color.Transparent
                ),
                style = strokeThin
            )

            // Corner accent dot
            drawCircle(
                color = goldDark,
                radius = 3.2f,
                center = Offset(px(20f), 20f)
            )
            drawCircle(
                color = goldLight,
                radius = 1.8f,
                center = Offset(px(20f), 20f)
            )
        }

        drawCorner(isRight = false)
        drawCorner(isRight = true)
    }
}

// COUNTDOWN KE UPAR WALA ORNATE GOLDEN DESIGN (Same as Image)
@Composable
private fun CountdownTopOrnament(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        val goldLight = Color(0xFFF3DFA2)
        val goldMain = Color(0xFFD4AF37)

        val ornamentHalfWidth = 54f
        val dotsOffset1 = ornamentHalfWidth + 10f
        val dotsOffset2 = ornamentHalfWidth + 20f
        val lineStartOffset = ornamentHalfWidth + 30f

        // Left fading golden line
        drawLine(
            brush = Brush.horizontalGradient(
                0f to Color.Transparent,
                0.45f to goldMain.copy(alpha = 0.65f),
                1f to goldLight
            ),
            start = Offset(w * 0.08f, cy),
            end = Offset(cx - lineStartOffset, cy),
            strokeWidth = 2.2f,
            cap = StrokeCap.Round
        )

        // Right fading golden line
        drawLine(
            brush = Brush.horizontalGradient(
                0f to goldLight,
                0.55f to goldMain.copy(alpha = 0.65f),
                1f to Color.Transparent
            ),
            start = Offset(cx + lineStartOffset, cy),
            end = Offset(w * 0.92f, cy),
            strokeWidth = 2.2f,
            cap = StrokeCap.Round
        )

        // Dots on left & right
        drawCircle(color = goldLight, radius = 3.2f, center = Offset(cx - dotsOffset1, cy))
        drawCircle(color = goldMain, radius = 2.2f, center = Offset(cx - dotsOffset2, cy))
        drawCircle(color = goldLight, radius = 3.2f, center = Offset(cx + dotsOffset1, cy))
        drawCircle(color = goldMain, radius = 2.2f, center = Offset(cx + dotsOffset2, cy))

        // Center symmetrical filigree swirl
        val swirlStroke = Stroke(width = 3.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val swirlThin = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)

        // Left swirl
        val leftSwirl = Path().apply {
            moveTo(cx - 2f, cy)
            cubicTo(cx - 10f, cy - 14f, cx - 28f, cy - 14f, cx - 28f, cy)
            cubicTo(cx - 28f, cy + 12f, cx - 12f, cy + 12f, cx - 14f, cy - 1f)
            cubicTo(cx - 16f, cy - 7f, cx - 22f, cy - 5f, cx - 21f, cy + 2f)
        }
        drawPath(leftSwirl, color = goldLight, style = swirlStroke)

        // Left outer wing loop
        val leftWing = Path().apply {
            moveTo(cx - 28f, cy)
            cubicTo(cx - 34f, cy - 9f, cx - 46f, cy - 7f, cx - 50f, cy)
            cubicTo(cx - 46f, cy + 7f, cx - 34f, cy + 9f, cx - 28f, cy)
        }
        drawPath(leftWing, color = goldMain, style = swirlThin)

        // Right swirl (mirror)
        val rightSwirl = Path().apply {
            moveTo(cx + 2f, cy)
            cubicTo(cx + 10f, cy - 14f, cx + 28f, cy - 14f, cx + 28f, cy)
            cubicTo(cx + 28f, cy + 12f, cx + 12f, cy + 12f, cx + 14f, cy - 1f)
            cubicTo(cx + 16f, cy - 7f, cx + 22f, cy - 5f, cx + 21f, cy + 2f)
        }
        drawPath(rightSwirl, color = goldLight, style = swirlStroke)

        // Right outer wing loop (mirror)
        val rightWing = Path().apply {
            moveTo(cx + 28f, cy)
            cubicTo(cx + 34f, cy - 9f, cx + 46f, cy - 7f, cx + 50f, cy)
            cubicTo(cx + 46f, cy + 7f, cx + 34f, cy + 9f, cx + 28f, cy)
        }
        drawPath(rightWing, color = goldMain, style = swirlThin)

        // Center diamond / jewel accent
        val centerGem = Path().apply {
            moveTo(cx, cy - 5.5f)
            lineTo(cx + 4.5f, cy)
            lineTo(cx, cy + 5.5f)
            lineTo(cx - 4.5f, cy)
            close()
        }
        drawPath(centerGem, color = goldLight)
    }
}

// Legacy decorative avatar helper retained for unrelated callers.
@Composable
fun DefaultUserAvatarIcon(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF2B1316)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize(0.62f)) {
            val iconColor = Color(0xFFB89B72)
            val headRadius = size.minDimension * 0.22f
            drawCircle(
                color = iconColor,
                radius = headRadius,
                center = Offset(size.width / 2f, size.height * 0.34f)
            )
            drawArc(
                color = iconColor,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(size.width * 0.14f, size.height * 0.58f),
                size = Size(size.width * 0.72f, size.height * 0.60f)
            )
        }
    }
}

// VIDEO PLAYER
@Composable
fun ChromaVideoPlayer(url: String, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            android.webkit.WebView(context).apply {
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)
                settings.javaScriptEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false

                val htmlData = """
                    <!DOCTYPE html>
                    <html>
                    <head>
                    <style>
                        body { margin: 0; overflow: hidden; background-color: transparent !important; }
                        canvas { width: 100%; height: 100%; object-fit: contain; background: transparent; }
                        video { display: none; }
                    </style>
                    </head>
                    <body style="background:transparent;">
                    <video id="v" src="$url" autoplay loop muted playsinline crossorigin="anonymous"></video>
                    <canvas id="c"></canvas>
                    <script>
                        const v = document.getElementById('v');
                        const c = document.getElementById('c');
                        const ctx = c.getContext('2d', { willReadFrequently: true });
                        
                        v.addEventListener('loadedmetadata', function() {
                            c.width = v.videoWidth || 400;
                            c.height = v.videoHeight || 400;
                        });
                        
                        v.addEventListener('error', function() {
                            ctx.clearRect(0, 0, c.width, c.height);
                        });

                        v.addEventListener('play', function() {
                            function step() {
                                if(v.paused || v.ended) return;
                                try {
                                    ctx.drawImage(v, 0, 0, c.width, c.height);
                                } catch(e) {
                                    ctx.clearRect(0, 0, c.width, c.height);
                                }
                                requestAnimationFrame(step);
                            }
                            requestAnimationFrame(step);
                        });
                    </script>
                    </body>
                    </html>
                """.trimIndent()
                loadDataWithBaseURL(null, htmlData, "text/html", "UTF-8", null)
            }
        }
    )
}

@Composable
private fun LeaderboardAvatarLoading(modifier: Modifier = Modifier) {
    DefaultUserAvatarIcon(modifier)
}

@Composable
private fun LeaderboardRealAvatar(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val source = model?.toString()?.trim().orEmpty()
    val valid = source.isNotBlank() && !source.equals("null", true) && !source.equals("undefined", true)
    if (!valid) {
        DefaultUserAvatarIcon(modifier)
        return
    }
    val painter = rememberAsyncImagePainter(model = model)
    val state by painter.state.collectAsState()
    if (state is AsyncImagePainter.State.Success) {
        Image(painter = painter, contentDescription = contentDescription, modifier = modifier, contentScale = contentScale)
    } else if (state is AsyncImagePainter.State.Loading || state is AsyncImagePainter.State.Empty) {
        DefaultUserAvatarIcon(modifier)
    } else {
        DefaultUserAvatarIcon(modifier)
    }
}

// IMAGE LOADER 
@Composable
private fun LeaderboardChromaImage(url: String, contentDescription: String?, modifier: Modifier, contentScale: ContentScale = ContentScale.Fit) {
    var bitmap by remember(url) { mutableStateOf(LeaderboardChromaCache.images[url]) }
    LaunchedEffect(url) {
        if (bitmap == null) {
            bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    LeaderboardChromaCache.images.get(url) ?: run {
                        val connection = ZyoraHttpGateway.openConnection(url).apply {
                            connectTimeout = 7_000
                            readTimeout = 9_000
                            useCaches = true
                        }
                        val source = connection.getInputStream().use { BitmapFactory.decodeStream(it) }
                        if (source == null) null else {
                            source.asImageBitmap().also { LeaderboardChromaCache.images.put(url, it) }
                        }
                    }
                }.getOrNull()
            }
        }
    }
    bitmap?.let { Image(bitmap=it, contentDescription=contentDescription, modifier=modifier, contentScale=contentScale) }
}

private fun leaderboardAvatarUrl(image: String, raw: String): String =
    image.trim().let { original ->
        val value = original.replace(
            Regex("^https?://(?:zyora-group-voice-chat|zyora-server(?:-[a-z0-9]+)?)\\.onrender\\.com", RegexOption.IGNORE_CASE),
            SocketIOConfig.BASE_URL.trimEnd('/')
        )
        when {
            value.isBlank() || value.equals("null", true) || value.equals("undefined", true) -> ""
            value.startsWith("data:", true) || value.startsWith("content:", true) || value.startsWith("file:", true) -> value
            value.startsWith("http://", true) || value.startsWith("https://", true) -> value
            value.startsWith("/") -> SocketIOConfig.BASE_URL.trimEnd('/') + value
            else -> raw + value.removePrefix("/")
        }
    }

@Immutable
private data class ZyoraRank(
    val id: String, val name: String, val image: String, val coins: Long,
    val country: String = "", val gender: String = "", val level: Int = 0,
    val ownerId: String = "", val ownerName: String = "", val isRoom: Boolean = false,
    val rank: Int = 0
)

private data class ZyoraOwnRoom(
    val roomId: String,
    val name: String,
    val image: String,
    val country: String = ""
)

@Immutable
private data class ZyoraLeaderboardData(val rows: List<ZyoraRank>, val endsAt: Long)

private suspend fun loadZyoraOwnRoomFromXml(userIds: Set<String>, userName: String): ZyoraOwnRoom? {
    val root = ZyoraXmlMirror.fetchLive() ?: return null
    val rooms = root.optJSONObject("rooms")?.optJSONArray("rooms") ?: return null
    for (index in 0 until rooms.length()) {
        val room = rooms.optJSONObject(index) ?: continue
        val ownerId = listOf("ownerId", "owner", "host", "creatorId", "userId")
            .firstNotNullOfOrNull { key -> room.optString(key).takeIf { it.isNotBlank() } }.orEmpty()
        val ownerName = listOf("ownerName", "hostName", "creatorName")
            .firstNotNullOfOrNull { key -> room.optString(key).takeIf { it.isNotBlank() } }.orEmpty()
        if ((ownerId.isNotBlank() && ownerId in userIds) ||
            (ownerName.isNotBlank() && ownerName.equals(userName, ignoreCase = true))) {
            return ZyoraOwnRoom(
                roomId = room.optString("accountId").ifBlank { room.optString("roomId").ifBlank { room.optString("_xmlId") } },
                name = room.optString("name").ifBlank { room.optString("roomName", "Room") },
                image = room.optString("image").ifBlank { room.optString("roomImage").ifBlank { room.optString("cover") } },
                country = room.optString("country")
            )
        }
    }
    return null
}

private suspend fun loadZyoraLeaderboardFromXml(tab: String, period: String): ZyoraLeaderboardData? {
    val root = ZyoraXmlMirror.fetchLive() ?: return null
    val board = root.optJSONObject("leaderboard") ?: return null
    val roomRows = board.optJSONObject("roomGiftContributions")?.optJSONArray("records") ?: JSONArray()
    val chatRows = board.optJSONObject("chatGiftContributions")?.optJSONArray("records") ?: JSONArray()
    val rows = when (tab) {
        "room" -> roomRows
        "charm" -> JSONArray().apply {
            for (i in 0 until roomRows.length()) put(roomRows.optJSONObject(i))
            for (i in 0 until chatRows.length()) put(chatRows.optJSONObject(i))
        }
        else -> JSONArray().apply {
            for (i in 0 until roomRows.length()) put(roomRows.optJSONObject(i))
            for (i in 0 until chatRows.length()) put(chatRows.optJSONObject(i))
        }
    }
    val profileRows = root.optJSONArray("profiles")
        ?: root.optJSONObject("profiles")?.optJSONArray("profiles")
        ?: root.optJSONObject("users")?.optJSONArray("users") ?: JSONArray()
    fun findProfile(identity: String): JSONObject? {
        if (identity.isBlank()) return null
        for (index in 0 until profileRows.length()) {
            val profile = profileRows.optJSONObject(index) ?: continue
            val matches = listOf("id", "_xmlId", "accountId", "uid", "userId", "appLongId",
                "accountNumber", "displayAccountNumber", "displayUserNumber")
                .any { key -> profile.optString(key).trim() == identity }
            if (matches) return profile
        }
        return null
    }
    val roomContainer = root.optJSONObject("rooms")
    val roomRowsSnapshot = root.optJSONArray("rooms")
        ?: roomContainer?.optJSONArray("rooms") ?: JSONArray()
    fun findRoom(identity: String): JSONObject? {
        if (identity.isBlank()) return null
        for (index in 0 until roomRowsSnapshot.length()) {
            val room = roomRowsSnapshot.optJSONObject(index) ?: continue
            if (listOf("id", "_xmlId", "accountId", "roomId").any { room.optString(it).trim() == identity }) return room
        }
        return null
    }
    val calendar = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("Asia/Kolkata")).apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
        when (period) {
            "weekly" -> set(java.util.Calendar.DAY_OF_WEEK, java.util.Calendar.MONDAY)
            "monthly" -> set(java.util.Calendar.DAY_OF_MONTH, 1)
        }
    }
    val periodEnd = (calendar.clone() as java.util.Calendar).apply {
        when (period) {
            "weekly" -> add(java.util.Calendar.DAY_OF_MONTH, 7)
            "monthly" -> add(java.util.Calendar.MONTH, 1)
            else -> add(java.util.Calendar.DAY_OF_MONTH, 1)
        }
    }.timeInMillis
    if (rows.length() == 0) return ZyoraLeaderboardData(emptyList(), periodEnd)
    val start = calendar.timeInMillis
    val totals = linkedMapOf<String, ZyoraRank>()
    for (i in 0 until rows.length()) {
        val row = rows.optJSONObject(i) ?: continue
        val kind = sequenceOf("kind", "type", "giftType", "action")
            .map { row.optString(it).trim().lowercase(Locale.ROOT) }
            .firstOrNull { it.isNotBlank() }.orEmpty()
        val recipientId = listOf(
            "recipientId", "recipientUid", "recipientAccountId", "recipientUserId",
            "receiverId", "receiverUid", "receiverAccountId", "toUserId", "toUid",
            "targetUserId", "targetAccountId", "userId", "accountId", "accountNumber",
            "displayUserNumber", "displayAccountNumber", "appLongId"
        ).firstNotNullOfOrNull { row.optString(it).takeIf(String::isNotBlank) }
            ?: row.optJSONArray("recipientAliases")?.optString(0)?.takeIf { it.isNotBlank() }
            ?: row.optJSONArray("recipientIds")?.optString(0)?.takeIf { it.isNotBlank() }
            ?: row.optString("recipientAliases").takeIf { it.isNotBlank() }.orEmpty()
        val receivedKinds = setOf("received", "receive", "gift_received", "giftreceived", "gift-received", "receiver")
        val sentKinds = setOf("sent", "send", "gift_sent", "giftsent", "gift-sent", "sender")
        if (tab == "charm" && kind in sentKinds) continue
        if (tab == "charm" && kind.isNotBlank() && kind !in receivedKinds && recipientId.isBlank()) continue
        if (tab == "charm" && recipientId.isBlank()) continue
        if (tab != "charm" && kind in receivedKinds) continue
        val coachRole = sequenceOf("role", "userType", "accountType", "profileType")
            .map { row.optString(it).trim().lowercase(Locale.ROOT) }
            .any { it == "coach" || it == "system" || it == "bot" }
        val isCoach = row.optBoolean("isCoach") || row.optBoolean("is_coach") ||
            row.optBoolean("coachAccount") || row.optBoolean("coach") ||
            kind in setOf("coach", "system", "bot") || coachRole
        if (isCoach) continue
        val rawTime = row.opt("timestamp") ?: row.opt("createdAt") ?: row.opt("created_at") ?: row.opt("time") ?: row.opt("ts")
        val timestamp = when (rawTime) {
            is Number -> if (rawTime.toLong() < 1_000_000_000_000L) rawTime.toLong() * 1000L else rawTime.toLong()
            else -> rawTime?.toString()?.toLongOrNull()?.let { if (it < 1_000_000_000_000L) it * 1000L else it }
                ?: runCatching { java.time.Instant.parse(rawTime?.toString().orEmpty()).toEpochMilli() }.getOrNull()
                ?: runCatching { java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US).parse(rawTime?.toString().orEmpty())?.time }.getOrNull()
                ?: 0L
        }
        if (timestamp > 0L && timestamp < start) continue
        val id = (if (tab == "room") row.optString("roomId") else if (tab == "charm") {
            recipientId
        } else {
            listOf("senderId", "senderUid", "senderAccountId", "senderUserId", "userId",
                "accountId", "accountNumber", "displayUserNumber", "displayAccountNumber", "appLongId")
                .firstNotNullOfOrNull { row.optString(it).takeIf(String::isNotBlank) }
        }) ?: continue
        if (id.isBlank()) continue
        val profile = if (tab == "room") null else findProfile(id)
        val roomSnapshot = if (tab == "room") findRoom(id) else null
        val profileRole = sequenceOf("role", "userType", "accountType", "profileType")
            .map { profile?.optString(it).orEmpty().trim().lowercase(Locale.ROOT) }
            .firstOrNull { it.isNotBlank() }.orEmpty()
        if (profile?.optBoolean("isCoach") == true || profile?.optBoolean("is_coach") == true ||
            profileRole == "coach" || profileRole == "system" || profileRole == "bot") continue
        val amount = (if (tab == "charm") listOf("diamondAmount", "amount", "diamonds", "diamond") else listOf("amount", "coins", "coinAmount", "coinsSpent", "giftAmount"))
            .firstNotNullOfOrNull { row.opt(it)?.toString()?.toDoubleOrNull() }?.toLong()?.coerceAtLeast(0L) ?: 0L
        if (amount <= 0L) continue
        val recipient = profile ?: row.optJSONObject("recipient") ?: row.optJSONObject("receiver")
            ?: row.optJSONObject("user") ?: row.optJSONObject("profile")
        val rowName = if (tab == "room") sequenceOf(
            row.optString("roomName"), row.optString("name"),
            roomSnapshot?.optString("name").orEmpty(), roomSnapshot?.optString("roomName").orEmpty()
        ).firstOrNull { it.isNotBlank() }.orEmpty()
            else if (tab == "charm") sequenceOf(
                row.optString("recipientName"), row.optString("receiverName"),
                recipient?.optString("name").orEmpty(), recipient?.optString("displayName").orEmpty(),
                row.optString("name")
            ).firstOrNull { it.isNotBlank() }.orEmpty()
            else sequenceOf(row.optString("senderName"), recipient?.optString("name").orEmpty(), row.optString("name"))
                .firstOrNull { it.isNotBlank() }.orEmpty()
        val rowImage = if (tab == "room") sequenceOf(
            roomSnapshot?.optString("image").orEmpty(), roomSnapshot?.optString("roomImage").orEmpty(),
            roomSnapshot?.optString("cover").orEmpty(), roomSnapshot?.optString("avatar").orEmpty(),
            row.optString("roomImage"), row.optString("image"), row.optString("cover")
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        else if (tab == "charm") sequenceOf(
            recipient?.optString("image").orEmpty(), recipient?.optString("dp").orEmpty(),
            recipient?.optString("photoURL").orEmpty(), recipient?.optString("photoUrl").orEmpty(),
            recipient?.optString("avatar").orEmpty(), recipient?.optString("avatarUrl").orEmpty(),
            row.optString("recipientImage"), row.optString("receiverImage"),
            row.optString("recipientPhotoUrl"), row.optString("receiverPhotoUrl"),
            row.optString("image"), row.optString("dp"), row.optString("photoURL"), row.optString("photoUrl")
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        else sequenceOf(
            recipient?.optString("image").orEmpty(), recipient?.optString("dp").orEmpty(),
            recipient?.optString("photoURL").orEmpty(), recipient?.optString("photoUrl").orEmpty(),
            row.optString("senderImage"), row.optString("image"), row.optString("dp"),
            row.optString("photoURL"), row.optString("photoUrl")
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        val rowCountry = sequenceOf(row.optString("country"), recipient?.optString("country").orEmpty())
            .firstOrNull { it.isNotBlank() }.orEmpty()
        val rowGender = sequenceOf(row.optString("gender"), recipient?.optString("gender").orEmpty())
            .firstOrNull { it.isNotBlank() }.orEmpty()
        val current = totals[id]
        totals[id] = if (current == null) ZyoraRank(
            id = id, name = rowName.ifBlank { "User" }, image = rowImage, coins = amount,
            country = rowCountry, gender = rowGender, level = zyoraPublicLevel(row),
            isRoom = tab == "room"
        ) else current.copy(
            coins = current.coins + amount,
            name = rowName.ifBlank { current.name },
            image = rowImage.ifBlank { current.image },
            country = rowCountry.ifBlank { current.country },
            gender = rowGender.ifBlank { current.gender }
        )
    }
    if (totals.isEmpty()) return ZyoraLeaderboardData(emptyList(), periodEnd)
    val ranked = totals.values.sortedByDescending { it.coins }
        .map { item -> item.copy(level = item.level, ownerId = item.ownerId, ownerName = item.ownerName) }
    return ZyoraLeaderboardData(ranked, periodEnd)
}

private suspend fun loadZyoraLeaderboard(tab: String, period: String): ZyoraLeaderboardData =
    withContext(Dispatchers.IO) {
        val encodedTab = URLEncoder.encode(tab, "UTF-8")
        val encodedPeriod = URLEncoder.encode(period, "UTF-8")
        val root = ZyoraDataCache.getJson(
            context = appContext(),
            key = "home-leaderboard:$tab:$period",
            maxAgeMs = 15_000L
        ) {
            val connection = (ZyoraHttpGateway.openConnection("${SocketIOConfig.BASE_URL}/api/leaderboard?tab=$encodedTab&period=$encodedPeriod&_=${System.currentTimeMillis()}") as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 12000
                useCaches = false
                setRequestProperty("Cache-Control", "no-cache, no-store")
                setRequestProperty("Pragma", "no-cache")
            }
            try {
                val status = connection.responseCode
                if (status !in 200..299) null
                else JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        } ?: throw java.io.IOException("Leaderboard API unavailable")
        val array = root.optJSONArray("leaderboard")
                ?: throw java.io.IOException("Leaderboard API response is missing leaderboard rows")
            val isRoomTab = tab == "room"
            val rows = (0 until (array?.length() ?: 0)).mapNotNull { index ->
                val item = array?.optJSONObject(index) ?: return@mapNotNull null
                val ownerObj = item.optJSONObject("owner") ?: item.optJSONObject("host")
                val parsedOwnerId = listOf("ownerId", "hostId", "creatorId", "userId", "ownerUid", "hostUid", "uid")
                    .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() } }
                    ?: ownerObj?.let { o ->
                        listOf("userId", "id", "_id", "uid").firstNotNullOfOrNull { key -> o.optString(key).takeIf { it.isNotBlank() } }
                    }.orEmpty()
                val parsedOwnerName = listOf("ownerName", "hostName", "creatorName", "userName")
                    .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() } }
                    ?: ownerObj?.optString("name").orEmpty()
                ZyoraRank(
                    id = item.optString(if (isRoomTab) "roomId" else "userId")
                        .ifBlank { item.optString("id").ifBlank { item.optString("_id") } },
                    name = item.optString("name", "User"),
                    image = item.optString("image")
                        .ifBlank { item.optString("avatar").ifBlank { item.optString("roomImage").ifBlank { item.optString("cover") } } },
                    coins = item.optLong("coins"),
                    country = item.optString("country"),
                    gender = item.optString("gender").ifBlank { "Male" },
                    level = zyoraPublicLevel(item),
                    ownerId = parsedOwnerId,
                    ownerName = parsedOwnerName,
                    isRoom = isRoomTab,
                    rank = item.optInt("rank", 0).takeIf { it > 0 } ?: (index + 1)
                )
            }
            val levelResolvedRows = rows
            val byRank = levelResolvedRows.associateBy { it.rank.takeIf { rank -> rank > 0 } ?: (levelResolvedRows.indexOf(it) + 1) }
            val maxRank = byRank.keys.maxOrNull()?.coerceAtMost(100) ?: 0
            val rankedRows = if (maxRank == 0) rows else (1..maxRank).map { rank ->
                byRank[rank] ?: ZyoraRank(
                    id = "", name = "", image = "", coins = 0L, rank = rank,
                    isRoom = isRoomTab
                )
            }
        ZyoraLeaderboardData(rankedRows, root.optLong("endsAt"))
    }

// Parse the complete server leaderboard snapshot delivered through Socket.IO.
// The server returns up to 50 ranked rows; preserve rank gaps and never trim to top 3.
private fun parseSocketLeaderboardSnapshot(root: JSONObject, tab: String): ZyoraLeaderboardData? = runCatching {
    val array = root.optJSONArray("leaderboard") ?: return@runCatching null
    val isRoomTab = tab == "room"
    val rows = (0 until minOf(array.length(), 50)).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val ownerObj = item.optJSONObject("owner") ?: item.optJSONObject("host")
        val parsedOwnerId = listOf("ownerId", "hostId", "creatorId", "userId", "ownerUid", "hostUid", "uid")
            .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() } }
            ?: ownerObj?.let { owner ->
                listOf("userId", "id", "_id", "uid").firstNotNullOfOrNull { key -> owner.optString(key).takeIf { it.isNotBlank() } }
            }.orEmpty()
        val parsedOwnerName = listOf("ownerName", "hostName", "creatorName", "userName")
            .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() } }
            ?: ownerObj?.optString("name").orEmpty()
        ZyoraRank(
            id = item.optString(if (isRoomTab) "roomId" else "userId")
                .ifBlank { item.optString("id").ifBlank { item.optString("_id") } },
            name = item.optString("name", "User"),
            image = item.optString("image")
                .ifBlank { item.optString("avatar").ifBlank { item.optString("roomImage").ifBlank { item.optString("cover") } } },
            coins = item.optLong("coins"),
            country = item.optString("country"),
            gender = item.optString("gender").ifBlank { "Male" },
            level = zyoraPublicLevel(item),
            ownerId = parsedOwnerId,
            ownerName = parsedOwnerName,
            isRoom = isRoomTab,
            rank = item.optInt("rank", 0).takeIf { it > 0 } ?: (index + 1)
        )
    }
    val byRank = rows.associateBy { it.rank }
    val maxRank = (byRank.keys.maxOrNull() ?: 0).coerceAtMost(50)
    val rankedRows = if (maxRank == 0) rows else (1..maxRank).map { rank ->
        byRank[rank] ?: ZyoraRank(
            id = "", name = "", image = "", coins = 0L, rank = rank, isRoom = isRoomTab
        )
    }
    ZyoraLeaderboardData(rankedRows.take(50), root.optLong("endsAt"))
}.getOrNull()


private suspend fun fetchLeaderboardTabData(tab: String, period: String): ZyoraLeaderboardData? =
    // All leaderboard tabs use the same Redis-backed live XML stream.
    // A tab/period switch reads the latest in-memory snapshot; socket updates
    // re-run this parser. Never issue a second HTTP leaderboard request.
    runCatching { loadZyoraLeaderboardFromXml(tab, period) }.getOrNull()

private suspend fun loadZyoraOwnRoom(ownUserIds: Set<String>, ownName: String): ZyoraOwnRoom? =
    withContext(Dispatchers.IO) {
        if (ownUserIds.isEmpty() && ownName.isBlank()) return@withContext null
        val primaryUserId = ownUserIds.firstOrNull().orEmpty()
        val endpoints = buildList {
            add("${SocketIOConfig.BASE_URL}/api/rooms")
            if (primaryUserId.isNotBlank()) {
                add("${SocketIOConfig.BASE_URL}/api/room/my?userId=${URLEncoder.encode(primaryUserId, "UTF-8")}")
            }
        }
        for (endpoint in endpoints) {
            val found = runCatching {
                val connection = (ZyoraHttpGateway.openConnection(endpoint) as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 10000
                    useCaches = false
                    setRequestProperty("Cache-Control", "no-cache, no-store")
                    setRequestProperty("Pragma", "no-cache")
                }
                try {
                    if (connection.responseCode !in 200..299) return@runCatching null
                    val body = connection.inputStream.bufferedReader().use { it.readText() }.trim()
                    if (body.isBlank()) return@runCatching null
                    val roomList = mutableListOf<JSONObject>()
                    if (body.startsWith("[")) {
                        val arr = JSONArray(body)
                        for (i in 0 until arr.length()) {
                            arr.optJSONObject(i)?.let { roomList.add(it) }
                        }
                    } else {
                        val obj = JSONObject(body)
                        val arr = obj.optJSONArray("rooms")
                            ?: obj.optJSONArray("data")
                            ?: obj.optJSONArray("list")
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { roomList.add(it) }
                            }
                        } else {
                            val single = obj.optJSONObject("room") ?: obj.optJSONObject("data") ?: obj
                            if (single.has("roomId") || single.has("name") || single.has("_id")) {
                                roomList.add(single)
                            }
                        }
                    }
                    val matched = roomList.firstOrNull { room ->
                        val ownerObj = room.optJSONObject("owner") ?: room.optJSONObject("host")
                        val rOwnerIds = buildSet {
                            listOf("ownerId", "hostId", "creatorId", "userId", "ownerUid", "hostUid", "uid").forEach { k ->
                                room.optString(k).takeIf { it.isNotBlank() }?.let { add(it) }
                            }
                            ownerObj?.let { o ->
                                listOf("userId", "id", "_id", "uid").forEach { k ->
                                    o.optString(k).takeIf { it.isNotBlank() }?.let { add(it) }
                                }
                            }
                        }
                        val rOwnerName = listOf("ownerName", "hostName", "creatorName")
                            .firstNotNullOfOrNull { k -> room.optString(k).takeIf { it.isNotBlank() } }
                            ?: ownerObj?.optString("name").orEmpty()
                        val rId = room.optString("roomId").ifBlank { room.optString("id").ifBlank { room.optString("_id") } }
                        rOwnerIds.any { it in ownUserIds } ||
                            (rId.isNotBlank() && rId in ownUserIds) ||
                            (ownName.isNotBlank() && rOwnerName.equals(ownName, ignoreCase = true))
                    } ?: return@runCatching null

                    val rId = matched.optString("roomId").ifBlank { matched.optString("id").ifBlank { matched.optString("_id") } }
                    val rName = matched.optString("name").ifBlank { matched.optString("roomName").ifBlank { matched.optString("title") } }
                    val rImage = listOf("image", "avatar", "cover", "roomImage", "dp", "icon")
                        .firstNotNullOfOrNull { k -> matched.optString(k).takeIf { it.isNotBlank() } }.orEmpty()
                    val rCountry = matched.optString("country")
                    if (rId.isBlank() && rName.isBlank()) null else ZyoraOwnRoom(rId, rName, rImage, rCountry)
                } finally {
                    connection.disconnect()
                }
            }.getOrNull()
            if (found != null) return@withContext found
        }
        null
    }

private fun leaderboardShortName(name: String): String =
    if (name.length > 9) name.take(9) + "..." else name

private fun leaderboardCoinText(value: Long): String = when {
    value >= 1_000_000_000 -> String.format(Locale.US, "%.1fB", value / 1_000_000_000.0)
    value >= 1_000_000 -> String.format(Locale.US, "%.1fM", value / 1_000_000.0)
    value >= 1_000 -> String.format(Locale.US, "%.1fK", value / 1_000.0)
    else -> value.toString()
}

private fun leaderboardFlag(country: String): String = when (country.trim().lowercase(Locale.ROOT)) {
    "india" -> "🇮🇳"
    "singapore" -> "🇸🇬"
    "saudi arabia", "saudi" -> "🇸🇦"
    "united states", "usa", "us" -> "🇺🇸"
    "united kingdom", "uk" -> "🇬🇧"
    "pakistan" -> "🇵🇰"
    "bangladesh" -> "🇧🇩"
    "nepal" -> "🇳🇵"
    "indonesia" -> "🇮🇩"
    "philippines" -> "🇵🇭"
    "thailand" -> "🇹🇭"
    "malaysia" -> "🇲🇾"
    "uae", "united arab emirates" -> "🇦🇪"
    else -> ""
}

// STABLE PER-USER ROW (Sirf wahi user recompose hoga jo + / - ya update hua hai)
@Composable
private fun LeaderboardListRow(
    user: ZyoraRank,
    displayRank: Int,
    tab: String,
    raw: String,
    onOpenProfile: (RoomUser) -> Unit
) {
    val resolvedAvatarUrl = remember(user.image, raw) { leaderboardAvatarUrl(user.image, raw) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 14.dp)
            .clickable(enabled = tab != "room") {
                onOpenProfile(
                    RoomUser(
                        id = user.id,
                        uid = user.id,
                        accountId = user.id,
                        name = user.name,
                        image = user.image,
                        gender = user.gender,
                        country = user.country
                    )
                )
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "$displayRank",
            color = Color(0xFFE7B865),
            fontSize = 18.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            modifier = Modifier.width(32.dp),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.width(6.dp))
        LeaderboardRealAvatar(
            model = resolvedAvatarUrl,
            contentDescription = "Avatar",
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(50))
                .border(1.5.dp, Color(0x33FFFFFF), RoundedCornerShape(50)),
            contentScale = ContentScale.Crop,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = leaderboardShortName(user.name),
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                if (tab == "room") {
                    Text(leaderboardFlag(user.country), fontSize = 14.sp)
                } else if (user.gender.isNotBlank()) {
                    Box(
                        Modifier
                            .size(20.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (user.gender.equals("female", true)) Color(0xFFFF5874) else Color(0xFF3B82F6)),
                        contentAlignment = Alignment.Center
                    ) {
                        CustomGenderIcon(user.gender.equals("female", true), Modifier.size(10.dp))
                    }
                }
            }
            if (tab != "room") {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LeaderboardLevelBadge(level = user.level, raw = raw)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = leaderboardCoinText(user.coins),
                color = Color(0xFFE7B865),
                fontSize = 14.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
            )
            Spacer(Modifier.width(4.dp))
            AsyncImage(
                model = raw + "file_00000000e56882119c217d508b6733dc.png",
                contentDescription = "Coins Icon",
                modifier = Modifier.size(16.dp),
                contentScale = ContentScale.Fit
            )
        }
    }
}

@Composable
fun Leaderboard(onBack:()->Unit={}, initialTab:String="honour", onOpenProfile:(RoomUser)->Unit = {}) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(initialTab) }
    LaunchedEffect(initialTab) {
        tab = when (initialTab.lowercase()) {
            "charm" -> "charm"
            "room" -> "room"
            else -> "honour"
        }
    }
    var period by remember { mutableStateOf("daily") }
    var liveRefreshSignal by remember { mutableIntStateOf(0) }
    var showRules by remember { mutableStateOf(false) }

    // Warm in-memory + disk cache so screen doesn't reload again & again
    var leaderboardCache by remember { mutableStateOf(LeaderboardSmartCache.snapshot()) }
    var initialPreloadReady by remember {
        mutableStateOf(LeaderboardSmartCache.initialSplashCompleted && LeaderboardSmartCache.hasAllTabs("daily"))
    }
    var showSplashLoading by remember {
        mutableStateOf(!LeaderboardSmartCache.initialSplashCompleted)
    }
    var splashProgress by remember {
        mutableFloatStateOf(if (LeaderboardSmartCache.hasAllTabs("daily")) 0.45f else 0.14f)
    }

    var leaderboardSocket by remember { mutableStateOf<Socket?>(null) }
    var leaderboardSocketConnected by remember { mutableStateOf(false) }
    val latestLeaderboardPeriod = rememberUpdatedState(period)
    val leaderboardScope = rememberCoroutineScope()
    DisposableEffect(Unit) {
        val options = IO.Options().apply {
            transports = arrayOf("websocket")
            reconnection = true
            reconnectionAttempts = Int.MAX_VALUE
            reconnectionDelay = 1000
            reconnectionDelayMax = 5000
        }
        val socket = IO.socket(SocketIOConfig.BASE_URL, options)
        val mainHandler = Handler(Looper.getMainLooper())
        var refreshRunnable: Runnable? = null

        fun requestTabSnapshot(tabName: String, periodName: String) {
            val request = JSONObject().put("tab", tabName).put("period", periodName)
            socket.emit("leaderboard_snapshot_request", request, Ack { ackArgs ->
                val envelope = ackArgs.firstOrNull() as? JSONObject ?: return@Ack
                if (!envelope.optBoolean("ok")) return@Ack
                val snapshot = envelope.optJSONObject("snapshot") ?: return@Ack
                val parsed = parseSocketLeaderboardSnapshot(snapshot, tabName) ?: return@Ack
                mainHandler.post {
                    leaderboardScope.launch {
                        val key = "$tabName|$periodName"
                        val (merged, changed) = LeaderboardSmartCache.putIfChanged(context, key, parsed)
                        if (changed) leaderboardCache = leaderboardCache + (key to merged)
                        if (periodName == latestLeaderboardPeriod.value && !initialPreloadReady) {
                            val hasCurrentPeriod = listOf("honour", "charm", "room").all { LeaderboardSmartCache.get("$it|$periodName") != null }
                            if (hasCurrentPeriod) {
                                initialPreloadReady = true
                                LeaderboardSmartCache.initialSplashCompleted = true
                                showSplashLoading = false
                                splashProgress = 1f
                            }
                        }
                    }
                }
            })
        }

        fun requestCurrentPeriod() {
            val requestedPeriod = latestLeaderboardPeriod.value
            listOf("honour", "charm", "room").forEach { requestTabSnapshot(it, requestedPeriod) }
        }

        val connectListener = Emitter.Listener {
            mainHandler.post {
                leaderboardSocketConnected = true
                requestCurrentPeriod()
            }
        }
        val disconnectListener = Emitter.Listener {
            mainHandler.post { leaderboardSocketConnected = false }
        }
        val leaderboardUpdateListener = Emitter.Listener {
            mainHandler.post {
                refreshRunnable?.let(mainHandler::removeCallbacks)
                refreshRunnable = Runnable { requestCurrentPeriod() }
                mainHandler.postDelayed(refreshRunnable!!, 300L)
            }
        }
        val dailyResetListener = Emitter.Listener {
            mainHandler.post {
                listOf("honour", "charm", "room").forEach { requestTabSnapshot(it, "daily") }
                if (latestLeaderboardPeriod.value != "daily") requestCurrentPeriod()
            }
        }
        socket.on(Socket.EVENT_CONNECT, connectListener)
        socket.on(Socket.EVENT_DISCONNECT, disconnectListener)
        socket.on("leaderboard_updated", leaderboardUpdateListener)
        socket.on("leaderboard_daily_reset", dailyResetListener)
        leaderboardSocket = socket
        socket.connect()

        onDispose {
            refreshRunnable?.let(mainHandler::removeCallbacks)
            socket.off(Socket.EVENT_CONNECT, connectListener)
            socket.off(Socket.EVENT_DISCONNECT, disconnectListener)
            socket.off("leaderboard_updated", leaderboardUpdateListener)
            socket.off("leaderboard_daily_reset", dailyResetListener)
            socket.disconnect()
            socket.close()
            leaderboardSocket = null
            leaderboardSocketConnected = false
        }
    }
    LaunchedEffect(period, leaderboardSocketConnected) {
        if (leaderboardSocketConnected) {
            listOf("honour", "charm", "room").forEach { tabName ->
                leaderboardSocket?.emit(
                    "leaderboard_snapshot_request",
                    JSONObject().put("tab", tabName).put("period", period),
                    Ack { ackArgs ->
                        val envelope = ackArgs.firstOrNull() as? JSONObject ?: return@Ack
                        if (!envelope.optBoolean("ok")) return@Ack
                        val snapshot = envelope.optJSONObject("snapshot") ?: return@Ack
                        val parsed = parseSocketLeaderboardSnapshot(snapshot, tabName) ?: return@Ack
                        Handler(Looper.getMainLooper()).post {
                            leaderboardScope.launch {
                                val key = "$tabName|$period"
                                val (merged, changed) = LeaderboardSmartCache.putIfChanged(context, key, parsed)
                                if (changed) leaderboardCache = leaderboardCache + (key to merged)
                            }
                        }
                    }
                )
            }
        }
    }
    val leaderboardKey = "$tab|$period"
    val cachedLeaderboard = leaderboardCache[leaderboardKey]
    val leaderboardRows = cachedLeaderboard?.rows.orEmpty()
    val leaderboardEndsAt = cachedLeaderboard?.endsAt ?: 0L
    var leaderboardNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var ownRoom by remember { mutableStateOf<ZyoraOwnRoom?>(null) }

    val tabs=listOf("honour" to "Honour","charm" to "Charm","room" to "Room")
    val periods=listOf("daily" to "Daily","weekly" to "Weekly","monthly" to "Monthly")
    val raw = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"

    val topTitleGradient = Brush.horizontalGradient(
        colors = listOf(Color.White, Color(0xFFFCE28B), Color(0xFFE5B83B))
    )

    val topImage = when (tab) {
        "charm" -> "IMG_20261105_230141.png"
        "room" -> "IMG_20261105_230309.png"
        else -> "IMG_20261105_230210.png"
    }

    val authPrefs = remember { context.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE) }
    val ownUserId = authPrefs.getString("userId", authPrefs.getString("id", "")).orEmpty()
    val ownUserIds = remember(authPrefs) {
        listOf("userId", "id", "_id", "uid", "accountId")
            .mapNotNull { authPrefs.getString(it, null)?.trim()?.takeIf { v -> v.isNotBlank() } }
            .toSet()
    }
    val ownName = authPrefs.getString("name", authPrefs.getString("displayName", "You")).orEmpty().ifBlank { "You" }
    val ownGender = authPrefs.getString("gender", "Male").orEmpty().ifBlank { "Male" }
    val ownProfileAvatar = sequenceOf(
        "image", "dp", "photo", "photoURL", "photoUrl", "avatar", "avatarUrl",
        "profileImage", "profileImageUrl", "profile_image", "imageUrl", "picture"
    ).mapNotNull { key ->
        authPrefs.getString(key, null)?.trim()?.takeIf {
            it.isNotBlank() && !it.equals("null", true) && !it.equals("undefined", true)
        }
    }.firstOrNull().orEmpty()
    val ownLeaderboardAvatar = leaderboardRows.getOrNull(
        leaderboardRows.indexOfFirst {
            !it.isRoom && (
                (ownUserId.isNotBlank() && it.id == ownUserId) ||
                it.id in ownUserIds ||
                (ownName.isNotBlank() && it.name.equals(ownName, ignoreCase = true))
            )
        }
    )?.image.orEmpty()
    val ownAvatarSource = ownLeaderboardAvatar.takeIf {
        it.isNotBlank() && !it.equals("null", true) && !it.equals("undefined", true)
    } ?: ownProfileAvatar
    val ownAvatar = leaderboardAvatarUrl(ownAvatarSource, raw)

    val savedRoomId = remember(authPrefs) {
        listOf("roomId", "myRoomId", "ownRoomId")
            .firstNotNullOfOrNull { authPrefs.getString(it, null)?.trim()?.takeIf { v -> v.isNotBlank() } }.orEmpty()
    }
    val savedRoomName = remember(authPrefs) {
        listOf("roomName", "myRoomName", "ownRoomName")
            .firstNotNullOfOrNull { authPrefs.getString(it, null)?.trim()?.takeIf { v -> v.isNotBlank() } }.orEmpty()
    }
    val savedRoomImage = remember(authPrefs) {
        listOf("roomImage", "myRoomImage", "roomAvatar", "roomCover")
            .firstNotNullOfOrNull { authPrefs.getString(it, null)?.trim()?.takeIf { v -> v.isNotBlank() } }.orEmpty()
    }

    LaunchedEffect(ownUserIds, ownName, liveRefreshSignal) {
        val fetched = runCatching { loadZyoraOwnRoomFromXml(ownUserIds, ownName) }.getOrNull()
        if (fetched != null && fetched != ownRoom) ownRoom = fetched
    }

    val ownIndex = leaderboardRows.indexOfFirst { !it.isRoom && ((ownUserId.isNotBlank() && it.id == ownUserId) || it.id in ownUserIds || it.name.equals(ownName, ignoreCase = true)) }
    val ownRankText = if (ownIndex >= 0) "${ownIndex + 1}" else "-"
    val ownLevel = leaderboardRows.getOrNull(ownIndex)?.level ?: 0
    val ownCoins = if (ownIndex >= 0) leaderboardRows[ownIndex].coins else 0L

    val effectiveRoomId = ownRoom?.roomId?.ifBlank { savedRoomId } ?: savedRoomId
    val effectiveRoomName = ownRoom?.name?.ifBlank { savedRoomName } ?: savedRoomName
    val effectiveRoomImage = ownRoom?.image?.ifBlank { savedRoomImage } ?: savedRoomImage

    val ownRoomIndex = leaderboardRows.indexOfFirst { row ->
        row.isRoom && (
            (effectiveRoomId.isNotBlank() && row.id == effectiveRoomId) ||
            (row.ownerId.isNotBlank() && row.ownerId in ownUserIds) ||
            (row.id.isNotBlank() && row.id in ownUserIds) ||
            (row.ownerName.isNotBlank() && row.ownerName.equals(ownName, ignoreCase = true)) ||
            (effectiveRoomName.isNotBlank() && row.name.equals(effectiveRoomName, ignoreCase = true))
        )
    }
    val matchedOwnRoom = leaderboardRows.getOrNull(ownRoomIndex)

    val bottomRankText = if (tab == "room") {
        if (ownRoomIndex >= 0) "${ownRoomIndex + 1}" else "-"
    } else {
        ownRankText
    }
    val bottomAvatar = if (tab == "room") {
        val roomImg = matchedOwnRoom?.image?.ifBlank { effectiveRoomImage } ?: effectiveRoomImage
        leaderboardAvatarUrl(roomImg, raw).ifBlank { ownAvatar }
    } else {
        ownAvatar
    }
    val bottomName = if (tab == "room") {
        matchedOwnRoom?.name?.ifBlank { effectiveRoomName }?.ifBlank { ownName } ?: ownName
    } else {
        ownName
    }
    val bottomCoins = if (tab == "room") {
        matchedOwnRoom?.coins ?: 0L
    } else {
        ownCoins
    }

    // SMART INITIAL PRELOAD: Honour + Charm + Room teeno ka data aane par hi splash hatayega.
    // Agar cache mein pehle se data hai toh splash super fast complete hoga, aur background me sirf diff sync hoga.
    LaunchedEffect(Unit) {
        val hydrated = withContext(Dispatchers.IO) {
            LeaderboardSmartCache.hydrateFromDiskIfNeeded(context)
        }
        if (hydrated.isNotEmpty()) {
            leaderboardCache = hydrated
        }

        val preloadPeriod = period
        val requiredTabs = listOf("honour", "charm", "room")
        val allCachedNow = LeaderboardSmartCache.hasAllTabs(preloadPeriod)

        if (LeaderboardSmartCache.initialSplashCompleted && allCachedNow) {
            // Session mein already loaded hai: dobara loading bilkul nahi dikhani
            showSplashLoading = false
            initialPreloadReady = true
            // Silent incremental background sync (+ / - only)
            coroutineScope {
                requiredTabs.forEach { t ->
                    launch {
                        val latest = fetchLeaderboardTabData(t, preloadPeriod)
                        if (latest != null) {
                            val key = "$t|$preloadPeriod"
                            val (merged, changed) = LeaderboardSmartCache.putIfChanged(context, key, latest)
                            if (changed) {
                                leaderboardCache = leaderboardCache + (key to merged)
                            }
                        }
                    }
                }
            }
        } else if (allCachedNow) {
            // Disk cache se data ready hai -> Fast smooth loading splash!
            splashProgress = 0.62f
            delay(80L)
            splashProgress = 1f
            delay(130L)
            LeaderboardSmartCache.initialSplashCompleted = true
            showSplashLoading = false
            initialPreloadReady = true
            // Background mein silent incremental sync (+ / - only)
            coroutineScope {
                requiredTabs.forEach { t ->
                    launch {
                        val latest = fetchLeaderboardTabData(t, preloadPeriod)
                        if (latest != null) {
                            val key = "$t|$preloadPeriod"
                            val (merged, changed) = LeaderboardSmartCache.putIfChanged(context, key, latest)
                            if (changed) {
                                leaderboardCache = leaderboardCache + (key to merged)
                            }
                        }
                    }
                }
            }
        } else {
            // Fresh load: teeno (Honour, Charm, Room) parallel fetch honge, sab aane par hi splash hatega
            showSplashLoading = true
            splashProgress = 0.16f
            var doneCount = 0
            coroutineScope {
                val smoothTicker = launch {
                    while (doneCount < requiredTabs.size && splashProgress < 0.88f) {
                        delay(180L)
                        val cap = when (doneCount) {
                            0 -> 0.34f
                            1 -> 0.62f
                            else -> 0.88f
                        }
                        if (splashProgress < cap) {
                            splashProgress = (splashProgress + 0.04f).coerceAtMost(cap)
                        }
                    }
                }
                val jobs = requiredTabs.map { t ->
                    async {
                        val latest = fetchLeaderboardTabData(t, preloadPeriod)
                        if (latest != null) {
                            val key = "$t|$preloadPeriod"
                            val (merged, changed) = LeaderboardSmartCache.putIfChanged(context, key, latest)
                            if (changed) {
                                leaderboardCache = leaderboardCache + (key to merged)
                            }
                        }
                        doneCount++
                        splashProgress = when (doneCount) {
                            1 -> maxOf(splashProgress, 0.45f)
                            2 -> maxOf(splashProgress, 0.78f)
                            else -> 1f
                        }
                    }
                }
                jobs.forEach { it.await() }
                smoothTicker.cancel()
            }
            splashProgress = 1f
            delay(150L)
            LeaderboardSmartCache.initialSplashCompleted = true
            showSplashLoading = false
            initialPreloadReady = true
        }
    }

    // INCREMENTAL REFRESH & TAB/PERIOD SWITCH (Kabhi poora reload/rewrite ya splash dobara nahi chalayega)
    var lastHandledRefreshKey by remember { mutableStateOf("$tab|$period|0") }
    LaunchedEffect(tab, period, liveRefreshSignal, initialPreloadReady) {
        if (!initialPreloadReady) return@LaunchedEffect
        val signature = "$tab|$period|$liveRefreshSignal"
        val requestedKey = "$tab|$period"
        if (signature == lastHandledRefreshKey && requestedKey in leaderboardCache) return@LaunchedEffect
        lastHandledRefreshKey = signature

        val latest = fetchLeaderboardTabData(tab, period)
        if (latest != null) {
            val (merged, changed) = LeaderboardSmartCache.putIfChanged(context, requestedKey, latest)
            if (changed) {
                leaderboardCache = leaderboardCache + (requestedKey to merged)
            }
        }
    }

    LaunchedEffect(Unit) {
        while (true) { leaderboardNow = System.currentTimeMillis(); delay(1000) }
    }
    val remainingSeconds = ((leaderboardEndsAt - leaderboardNow) / 1000L).coerceAtLeast(0L)
    val remainingDays = remainingSeconds / 86400L
    val leaderboardCountdown = if (period == "daily") {
        String.format(Locale.US, "%02d:%02d:%02d",
            remainingSeconds / 3600L, (remainingSeconds % 3600L) / 60L, remainingSeconds % 60L)
    } else {
        String.format(Locale.US, "%dd %02d:%02d:%02d",
            remainingDays, (remainingSeconds % 86400L) / 3600L,
            (remainingSeconds % 3600L) / 60L, remainingSeconds % 60L)
    }

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val screenWidthDp = LocalConfiguration.current.screenWidthDp

    val podiumTopWidth = (screenWidthDp * 0.55f).coerceAtMost(240f).dp

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF1A0204))
            .pointerInput(tab, period) {
                var horizontalDistance = 0f
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (horizontalDistance <= -72f) {
                            val periodIndex = periods.indexOfFirst { it.first == period }
                            if (periodIndex < periods.lastIndex) {
                                period = periods[periodIndex + 1].first
                            } else {
                                val tabIndex = tabs.indexOfFirst { it.first == tab }
                                if (tabIndex < tabs.lastIndex) {
                                    tab = tabs[tabIndex + 1].first
                                    period = "daily"
                                }
                            }
                        } else if (horizontalDistance >= 72f) {
                            val periodIndex = periods.indexOfFirst { it.first == period }
                            if (periodIndex > 0) {
                                period = periods[periodIndex - 1].first
                            } else {
                                val tabIndex = tabs.indexOfFirst { it.first == tab }
                                if (tabIndex > 0) {
                                    tab = tabs[tabIndex - 1].first
                                    period = "daily"
                                }
                            }
                        }
                        horizontalDistance = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        horizontalDistance += dragAmount
                        change.consume()
                    }
                )
            }
    ) {
        Box(Modifier.fillMaxWidth().height(screenHeight * 0.60f).align(Alignment.TopCenter)) {
            AsyncImage(
                model = raw + topImage,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.45f to Color(0x331A0204),
                        1f to Color(0xFF1A0204)
                    )
                )
            )
        }

        Column(Modifier.fillMaxSize().statusBarsPadding()) {

            // TOP ROW
            Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 12.dp), verticalAlignment=Alignment.CenterVertically) {
                AsyncImage(
                    model = raw + "file_0000000051d881f5af4f9cf84a56dcd3.png",
                    contentDescription = "Back",
                    modifier = Modifier.size(32.dp).clickable(onClick=onBack),
                    contentScale = ContentScale.Fit
                )

                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    tabs.forEach { (id, label) ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.clickable { tab = id }.padding(horizontal = 8.dp)
                        ) {
                            if (tab == id) {
                                Text(
                                    text = label,
                                    style = TextStyle(
                                        brush = topTitleGradient,
                                        fontSize = 16.sp,
                                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                    )
                                )
                            } else {
                                Text(
                                    text = label,
                                    color = Color(0xFFAAAAAA),
                                    fontSize = 16.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                                )
                            }
                            if (tab == id) {
                                Canvas(modifier = Modifier.offset(y = (-2).dp).size(width = 24.dp, height = 6.dp)) {
                                    drawArc(
                                        brush = topTitleGradient,
                                        startAngle = 0f,
                                        sweepAngle = 180f,
                                        useCenter = false,
                                        style = Stroke(width = 5f, cap = StrokeCap.Round)
                                    )
                                }
                            } else {
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                }

                AsyncImage(
                    model = raw + "file_0000000073ec820b832b6dafb168dabe.png",
                    contentDescription = "Leaderboard rules",
                    modifier = Modifier.size(32.dp).clickable { showRules = true },
                    contentScale = ContentScale.Fit
                )
            }

            // SECOND ROW (Left Corner)
            Row(Modifier.fillMaxWidth().offset(y = (-2).dp).padding(horizontal = 12.dp, vertical = 2.dp), horizontalArrangement = Arrangement.Start) {
                Row(
                    Modifier.width(220.dp).height(30.dp)
                        .border(1.dp, Color(0xFFD4AF37), RoundedCornerShape(24.dp))
                        .background(Color(0xCC110A07), RoundedCornerShape(24.dp))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    periods.forEach { (id, label) ->
                        Box(
                            Modifier.weight(1f).fillMaxHeight()
                                .clip(RoundedCornerShape(22.dp))
                                .background(
                                    if (period == id) Brush.verticalGradient(
                                        listOf(Color(0xFFE7B865), Color(0xFFBA7627), Color(0xFF743410))
                                    ) else Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                                )
                                .clickable { period = id },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = if(period == id) Color.White else Color(0xFF8A857D),
                                fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                        }
                    }
                }
            }

            LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(bottom=0.dp),verticalArrangement=Arrangement.spacedBy(0.dp)) {
                // Podium Section
                item {
                    Column(Modifier.fillMaxWidth().padding(top=18.dp, bottom=0.dp),horizontalAlignment=Alignment.CenterHorizontally) {

                        // TOP 1 BOX 
                        val rank1 = leaderboardRows.getOrNull(0)
                        Box(
                            modifier = Modifier.width(podiumTopWidth).height(260.dp).offset(y = (-35).dp)
                                .clickable(enabled = tab != "room" && rank1 != null) { rank1?.let { onOpenProfile(RoomUser(id = it.id, uid = it.id, accountId = it.id, name = it.name, image = it.image, gender = it.gender, country = it.country)) } }, 
                            contentAlignment = Alignment.Center
                        ) {
                            val rank1Img = rank1?.image?.let { leaderboardAvatarUrl(it, raw) }?.takeIf { it.isNotBlank() }
                            if (rank1 != null && rank1Img != null) {
                                LeaderboardRealAvatar(
                                    model = rank1Img,
                                    contentDescription = "Rank 1 Avatar",
                                    modifier = Modifier
                                        .offset(y = (-9).dp)
                                        .size(100.dp)
                                        .clip(RoundedCornerShape(50)),
                                    contentScale = ContentScale.Crop,
                                )
                            } else {
                                LeaderboardAvatarLoading(
                                    modifier = Modifier
                                        .offset(y = (-9).dp)
                                        .size(100.dp)
                                )
                            }
                            LeaderboardChromaImage(
                                url = raw + "file_000000006bc882118206787e86f026f0.png",
                                contentDescription = "Rank 1 Frame",
                                modifier = Modifier.offset(y = 2.dp).requiredSize(300.dp)
                            )
                        }

                        // TOP 1 INFO
                        if (rank1 != null) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.offset(y = (-43).dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(leaderboardShortName(rank1.name), color = Color.White, fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (tab == "room") {
                                        Text(leaderboardFlag(rank1.country), fontSize = 14.sp)
                                    } else {
                                        if (rank1.gender.isNotBlank()) {
                                            Box(Modifier.size(20.dp).clip(RoundedCornerShape(50)).background(if (rank1.gender.equals("female", true)) Color(0xFFFF5874) else Color(0xFF3B82F6)), contentAlignment = Alignment.Center) {
                                                CustomGenderIcon(rank1.gender.equals("female", true), Modifier.size(10.dp))
                                            }
                                        }
                                        LeaderboardLevelBadge(level = rank1.level, raw = raw)
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AsyncImage(model = raw + "file_00000000e56882119c217d508b6733dc.png", contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(text = leaderboardCoinText(rank1.coins), color = Color(0xFFE7B865), fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                }
                            }
                        }

                        Spacer(Modifier.height(5.dp)) 

                        // Rank 2 and 3 Section (Edge-to-Edge, zero left/right gap)
                        Row(
                            Modifier.fillMaxWidth().offset(y = (-42).dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            // Rank 2 Column (Avatar + Frame overlapping, Info below frame same as Top 1)
                            val rank2 = leaderboardRows.getOrNull(1)
                            Column(
                                modifier = Modifier.weight(1f).clickable(enabled = tab != "room" && rank2 != null) { rank2?.let { onOpenProfile(RoomUser(id = it.id, uid = it.id, accountId = it.id, name = it.name, image = it.image, gender = it.gender, country = it.country)) } },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(modifier = Modifier.fillMaxWidth().height(175.dp), contentAlignment = Alignment.Center) {
                                    val rank2Img = rank2?.image?.let { leaderboardAvatarUrl(it, raw) }?.takeIf { it.isNotBlank() }
                                    if (rank2 != null && rank2Img != null) {
                                        LeaderboardRealAvatar(
                                            model = rank2Img,
                                            contentDescription = "Rank 2 Avatar",
                                            modifier = Modifier
                                                .offset(y = (-6).dp)
                                                .size(65.dp)
                                                .clip(RoundedCornerShape(50)),
                                            contentScale = ContentScale.Crop,
                                        )
                                    } else {
                                        LeaderboardAvatarLoading(
                                            modifier = Modifier
                                                .offset(y = (-6).dp)
                                                .size(65.dp)
                                        )
                                    }
                                    LeaderboardChromaImage(
                                        url = raw + "IMG_20261119_021124.png",
                                        contentDescription = "Rank 2 frame",
                                        modifier = Modifier.fillMaxWidth().requiredHeight(225.dp),
                                        contentScale = ContentScale.FillWidth
                                    )
                                }

                                // TOP 2 INFO (Frame ke niche)
                                if (rank2 != null) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.offset(y = (-14).dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(leaderboardShortName(rank2.name), color = Color.White, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (tab == "room") {
                                                Text(leaderboardFlag(rank2.country), fontSize = 12.sp)
                                            } else {
                                                if (rank2.gender.isNotBlank()) {
                                                    Box(Modifier.size(20.dp).clip(RoundedCornerShape(50)).background(if (rank2.gender.equals("female", true)) Color(0xFFFF5874) else Color(0xFF3B82F6)), contentAlignment = Alignment.Center) {
                                                        CustomGenderIcon(rank2.gender.equals("female", true), Modifier.size(10.dp))
                                                    }
                                                }
                                                LeaderboardLevelBadge(level = rank2.level, raw = raw)
                                            }
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            AsyncImage(model = raw + "file_00000000e56882119c217d508b6733dc.png", contentDescription = null, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(2.dp))
                                            Text(text = leaderboardCoinText(rank2.coins), color = Color(0xFFE7B865), fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            // Rank 3 Column (Avatar + Frame overlapping, Info below frame same as Top 1)
                            val rank3 = leaderboardRows.getOrNull(2)
                            Column(
                                modifier = Modifier.weight(1f).clickable(enabled = tab != "room" && rank3 != null) { rank3?.let { onOpenProfile(RoomUser(id = it.id, uid = it.id, accountId = it.id, name = it.name, image = it.image, gender = it.gender, country = it.country)) } },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(modifier = Modifier.fillMaxWidth().height(175.dp), contentAlignment = Alignment.Center) {
                                    val rank3Img = rank3?.image?.let { leaderboardAvatarUrl(it, raw) }?.takeIf { it.isNotBlank() }
                                    if (rank3 != null && rank3Img != null) {
                                        LeaderboardRealAvatar(
                                            model = rank3Img,
                                            contentDescription = "Rank 3 Avatar",
                                            modifier = Modifier
                                                .offset(y = (-6).dp)
                                                .size(65.dp) 
                                                .clip(RoundedCornerShape(50)),
                                            contentScale = ContentScale.Crop,
                                        )
                                    } else {
                                        LeaderboardAvatarLoading(
                                            modifier = Modifier
                                                .offset(y = (-6).dp)
                                                .size(65.dp)
                                        )
                                    }
                                    LeaderboardChromaImage(
                                        url = raw + "file_000000006f108211a4a5d64cb1ecf702.png",
                                        contentDescription = "Rank 3 frame",
                                        modifier = Modifier.fillMaxWidth().requiredHeight(215.dp),
                                        contentScale = ContentScale.FillWidth
                                    )
                                }

                                // TOP 3 INFO (Frame ke niche)
                                if (rank3 != null) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.offset(y = (-14).dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(leaderboardShortName(rank3.name), color = Color.White, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (tab == "room") {
                                                Text(leaderboardFlag(rank3.country), fontSize = 12.sp)
                                            } else {
                                                if (rank3.gender.isNotBlank()) {
                                                    Box(Modifier.size(20.dp).clip(RoundedCornerShape(50)).background(if (rank3.gender.equals("female", true)) Color(0xFFFF5874) else Color(0xFF3B82F6)), contentAlignment = Alignment.Center) {
                                                        CustomGenderIcon(rank3.gender.equals("female", true), Modifier.size(10.dp))
                                                    }
                                                }
                                                LeaderboardLevelBadge(level = rank3.level, raw = raw)
                                            }
                                        }
                                        Spacer(Modifier.height(2.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            AsyncImage(model = raw + "file_00000000e56882119c217d508b6733dc.png", contentDescription = null, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(2.dp))
                                            Text(text = leaderboardCoinText(rank3.coins), color = Color(0xFFE7B865), fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Card and Timer Block (4 to 50 rank list)
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .offset(y = (-16).dp)
                            .defaultMinSize(minHeight = 450.dp)
                            .background(Color(0xE60A0505), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                            .border(1.dp, Color(0xFFD4AF37), RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                    ) {
                        // Ornate Golden Corner Border Overlay
                        OrnateCardCornerDecoration(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .align(Alignment.TopCenter)
                        )

                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Countdown se pehle wala Ornate Design
                            Spacer(Modifier.height(14.dp))
                            CountdownTopOrnament(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(18.dp)
                                    .padding(horizontal = 24.dp)
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 12.dp)
                                    .background(
                                        Brush.horizontalGradient(
                                            0.0f to Color.Transparent,
                                            0.2f to Color(0xFF4A2511), 
                                            0.8f to Color(0xFF4A2511), 
                                            1.0f to Color.Transparent
                                        )
                                    )
                                    .padding(vertical = 4.dp), 
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "⏳$leaderboardCountdown (GMT 5:30+)",
                                    color = Color(0xFFD4AF37),
                                    fontSize = 12.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                                )
                            }

                            val remainingUsers = remember(leaderboardRows) {
                                leaderboardRows.drop(3).take(47).filter { it.id.isNotBlank() }
                            }

                            // EMPTY STATE CHECK (Agar 4 se leke 50 tak koi na ho)
                            if (remainingUsers.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(250.dp), 
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000777481f588df50d28908ce63.png",
                                        contentDescription = "No Users",
                                        modifier = Modifier.size(100.dp), 
                                        alpha = 0.5f, 
                                        colorFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(
                                            androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) } 
                                        ),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                            } else {
                                // DATA STATE (Keyed per user ID: sirf + / - / updated row render hogi)
                                remainingUsers.forEachIndexed { index, user ->
                                    val displayRank = user.rank.takeIf { it > 0 } ?: (index + 4)
                                    key(user.id) {
                                        LeaderboardListRow(
                                            user = user,
                                            displayRank = displayRank,
                                            tab = tab,
                                            raw = raw,
                                            onOpenProfile = onOpenProfile
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(180.dp)) 
                        }
                    }
                }
            }
        }

        // BOTTOM BAR
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .offset(y = 24.dp) 
                .height(150.dp) 
        ) {
            AsyncImage(
                model = raw + "IMG_20261106_021443.png",
                contentDescription = "Bottom Bar Background",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp)
                    .padding(top = 30.dp), 
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = bottomRankText,
                    color = Color(0xFFE7B865),
                    fontSize = 16.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.width(28.dp),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.width(6.dp))
                LeaderboardRealAvatar(
                    model = bottomAvatar,
                    contentDescription = if (tab == "room") "Your room avatar" else "Your avatar",
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(50)),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = leaderboardShortName(bottomName), 
                            color = Color.White, 
                            fontSize = 15.sp, 
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, 
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (tab != "room") {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier.size(20.dp).clip(RoundedCornerShape(50)).background(if (ownGender.equals("female", true)) Color(0xFFFF5874) else Color(0xFF3B82F6)),
                                contentAlignment = Alignment.Center
                            ) {
                                CustomGenderIcon(ownGender.equals("female", true), Modifier.size(10.dp))
                            }
                        }
                    }
                    if (tab != "room") {
                        Spacer(Modifier.height(4.dp))
                        LeaderboardLevelBadge(level = ownLevel, raw = raw)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(
                        model = raw + "file_00000000e56882119c217d508b6733dc.png",
                        contentDescription = "Coins Icon",
                        modifier = Modifier.size(16.dp),
                        contentScale = ContentScale.Fit
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = leaderboardCoinText(bottomCoins), 
                        color = Color(0xFFE7B865), 
                        fontSize = 15.sp, 
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                    )
                }
            }
        }

        // SAME-TO-SAME WHITE SPLASH LOADING PAGE (3-dot ZyoraLoadingCard hata diya)
        AnimatedVisibility(
            visible = showSplashLoading,
            exit = fadeOut(animationSpec = tween(durationMillis = 180))
        ) {
            LeaderboardSplashLoadingPage(
                progress = splashProgress,
                modifier = Modifier.fillMaxSize()
            )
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

                val ruleTitle = when (tab) {
                    "charm" -> "Charm"
                    "room" -> "Room"
                    else -> "Rich"
                }
                val ruleBody = when (tab) {
                    "charm" -> "Charm Raking is determined by the number of diamonds You receive Lucky gift Only count 10% of diamond value"
                    "room" -> "Room Raking is determined by the number of Coins You Received in the room Lucky gift Only count 10% of Coins value"
                    else -> "Rich Raking is determined by the number of Coins You Send Lucky gift Only count 10% of Coins value"
                }
                val cardBgColors = when (tab) {
                    "charm" -> listOf(Color(0xFF9E1B5E), Color(0xFF6E0D3E), Color(0xFF450625))
                    "room" -> listOf(Color(0xFF0B4182), Color(0xFF072957), Color(0xFF041A3B))
                    else -> listOf(Color(0xFF6B3A18), Color(0xFF4A250E), Color(0xFF2E1506))
                }
                val buttonBgColors = when (tab) {
                    "charm" -> listOf(Color(0xFFC42577), Color(0xFF8A1450))
                    "room" -> listOf(Color(0xFF1055A3), Color(0xFF0A3973))
                    else -> listOf(Color(0xFF8C4E22), Color(0xFF5E3111))
                }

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
                            .padding(horizontal = 22.dp, vertical = 26.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = ruleTitle,
                                style = TextStyle(
                                    brush = Brush.horizontalGradient(
                                        colors = listOf(Color.White, Color(0xFFFCE28B), Color(0xFFE5B83B))
                                    ),
                                    fontSize = 21.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                ),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(bottom = 22.dp)
                            )

                            Text(
                                text = ruleBody,
                                color = Color.White.copy(alpha = 0.95f),
                                fontSize = 14.sp,
                                lineHeight = 22.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(28.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(buttonShape)
                                    .background(Brush.verticalGradient(colors = buttonBgColors))
                                    .border(1.5.dp, Color(0xFFE5C158), buttonShape)
                                    .clickable { showRules = false },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Got it",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
