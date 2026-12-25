package com.hurry.voicechat

import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private const val BAG_GITHUB_ASSET_BASE = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"
private fun bagAssetUrl(raw: String): String {
    val value = raw.trim()
    if (value.isBlank()) return ""
    if (value.startsWith("file:", true) || value.startsWith("content:", true)) return value
    val uri = runCatching { Uri.parse(value) }.getOrNull()
    val host = uri?.host.orEmpty().lowercase()
    if (host == "raw.githubusercontent.com" && uri?.path.orEmpty().contains("/Khai-dev/main/public/")) return value
    val path = if (uri?.scheme == "http" || uri?.scheme == "https") uri.lastPathSegment.orEmpty() else value.substringAfterLast('/')
    val filename = Uri.decode(path).trim()
    if (filename.isBlank() || filename.contains('?') || filename.contains('#')) return ""
    return BAG_GITHUB_ASSET_BASE + Uri.encode(filename)
}
private data class BagRewardItem(val id: String, val name: String, val tab: String, val image: String, val video: String, val duration: String, val expiresAt: Long)

@Composable
fun BagPage(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val authPrefs = remember { context.getSharedPreferences("hurry_auth", android.content.Context.MODE_PRIVATE) }
    val userId = remember {
        authPrefs.getString("accountId", null)?.takeIf { it.isNotBlank() }
            ?: authPrefs.getString("uid", "").orEmpty()
    }
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableStateOf("Avatar Frame") }
    var rewards by remember { mutableStateOf<List<BagRewardItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectedEntry by remember { mutableStateOf<BagRewardItem?>(null) }

    fun applyBagInventory(array: org.json.JSONArray) {
        val now = System.currentTimeMillis()
        rewards = buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val tab = item.optString("tab")
                if ((tab == "Avatar Frame" || tab == "Theme" || tab == "Entry") &&
                    item.optString("itemId").isNotBlank() &&
                    (item.optLong("expiresAt") <= 0L || item.optLong("expiresAt") > now) &&
                    item.optString("status", "active") != "pending") {
                    add(BagRewardItem(item.optString("itemId"), item.optString("name", "Reward"),
                        tab, item.optString("image"), item.optString("video"),
                        item.optString("duration"), item.optLong("expiresAt", 0L)))
                }
            }
        }
        loading = false
    }

    LaunchedEffect(userId) {
        if (userId.isBlank()) { loading = false; return@LaunchedEffect }
        val cached = withContext(Dispatchers.IO) { readNativeStoreInventoryCache(context, userId) }
        applyBagInventory(cached)
    }

    DisposableEffect(userId) {
        if (userId.isBlank()) return@DisposableEffect onDispose { }
        val socket = io.socket.client.IO.socket(SocketIOConfig.BASE_URL, io.socket.client.IO.Options().apply { transports = arrayOf("websocket"); reconnection = true })
        val applyInventory = io.socket.emitter.Emitter.Listener { args ->
            val event = args.firstOrNull() as? JSONObject ?: return@Listener
            val eventUserId = event.optString("userId")
            if (eventUserId.isNotBlank() && eventUserId != userId) return@Listener
            val items = event.optJSONArray("items") ?: return@Listener
            val snapshot = org.json.JSONArray(items.toString())
            scope.launch(Dispatchers.Main.immediate) { applyBagInventory(snapshot) }
            scope.launch(Dispatchers.IO) { writeNativeStoreInventoryCache(context, userId, snapshot) }
        }
        val connect = io.socket.emitter.Emitter.Listener {
            scope.launch {
                val token = SocketIOConfig.getFirebaseIdToken() ?: return@launch
                socket.emit("store_inventory_subscribe", JSONObject().put("userId", userId).put("token", token))
            }
        }
        socket.on("store_inventory_snapshot", applyInventory)
        socket.on("store_inventory_updated", applyInventory)
        socket.on(io.socket.client.Socket.EVENT_CONNECT, connect)
        socket.connect()
        onDispose {
            socket.off("store_inventory_snapshot", applyInventory)
            socket.off("store_inventory_updated", applyInventory)
            socket.off(io.socket.client.Socket.EVENT_CONNECT, connect)
            socket.disconnect()
            socket.close()
        }
    }


    Column(Modifier.fillMaxSize().background(Color(0xFFF5F6FA))) {
        Row(
            Modifier.fillMaxWidth().background(Color.White).statusBarsPadding().padding(horizontal = 8.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("‹", fontSize = 34.sp, color = Color(0xFF222222), modifier = Modifier.clickable(onClick = onBack))
            Spacer(Modifier.width(12.dp))
            Text("Bag", fontSize = 20.sp, color = Color(0xFF111827), fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth().background(Color.White).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            listOf("Avatar Frame", "Entry", "Theme").forEach { tab ->
                Column(Modifier.clickable { selectedTab = tab }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(when (tab) { "Avatar Frame" -> "Frame"; "Entry" -> "Entry"; else -> "Theme" }, color = if (selectedTab == tab) Color(0xFF2563EB) else Color(0xFF6B7280), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Spacer(Modifier.height(5.dp))
                    Box(Modifier.width(42.dp).height(3.dp).clip(RoundedCornerShape(3.dp)).background(if (selectedTab == tab) Color(0xFF2563EB) else Color.Transparent))
                }
            }
        }
        val visibleItems = rewards.filter { it.tab == selectedTab }
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Loading...", color = Color.Gray) }
        } else if (visibleItems.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(when (selectedTab) { "Avatar Frame" -> "No frames yet"; "Entry" -> "No entries yet"; else -> "No themes yet" }, color = Color(0xFF9CA3AF), fontSize = 14.sp)
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(visibleItems, key = { it.id }) { item ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).clickable(enabled = item.tab == "Entry" && item.video.isNotBlank()) { selectedEntry = item }.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = bagAssetUrl(item.image),
                            contentDescription = item.name,
                            modifier = Modifier.size(64.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = Color(0xFF1F2937), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            val isPermanent = item.duration.equals("PERMANENT", true) || item.expiresAt >= 4_000_000_000_000L
                            val daysLeft = if (!isPermanent && item.expiresAt > 0L) {
                                kotlin.math.ceil((item.expiresAt - System.currentTimeMillis()).coerceAtLeast(0L) / 86400000.0).toInt()
                            } else 0
                            val durationLabel = if (isPermanent) "Permanent" else item.duration.takeIf { it.isNotBlank() }
                                ?: if (item.expiresAt > 0L) {
                                    val totalDays = kotlin.math.ceil((item.expiresAt - System.currentTimeMillis()).coerceAtLeast(0L) / 86400000.0).toInt()
                                    "$totalDays Days"
                                } else "Limited-time reward"
                            Text(
                                if (daysLeft > 0) "×$durationLabel · $daysLeft day(s) left" else "×$durationLabel",
                                color = Color(0xFF9CA3AF),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }

    selectedEntry?.let { entry ->
        val videoUrl = bagAssetUrl(entry.video)
        Dialog(
            onDismissRequest = {
                selectedEntry = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                StoreVideoPreview(
                    url = videoUrl,
                    modifier = Modifier.fillMaxWidth().height(320.dp),
                    pause = false,
                    removeGreenScreen = true,
                    removeBlackBackground = false,
                    loop = true,
                    cacheVideo = true
                )
                IconButton(
                    onClick = {
                        selectedEntry = null
                    },
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close entry preview", tint = Color.White)
                }
            }
        }
    }
}
