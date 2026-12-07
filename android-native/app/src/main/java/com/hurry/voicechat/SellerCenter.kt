package com.hurry.voicechat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.emitter.Emitter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val SellerApi = "https://zyora-server-emo9.onrender.com"
private const val SellerCoinIconUrl = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000e56882119c217d508b6733dc.png"
private const val GPayIconUrl = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261030_135231.jpg"
private const val PhonePeIconUrl = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261030_135211.jpg"
private const val PaytmIconUrl = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20261030_135245.jpg"

private val SellerScreenBg = Color(0xFFF6F8FC)
private val SellerText = Color(0xFF111827)
private val SellerMuted = Color(0xFF6B7280)
private val SellerHint = Color(0xFF9CA3AF)
private val SellerBlue = Color(0xFF1D74F5)
private val SellerSoftBlueBg = Color(0xFFEAF2FF)
private val SellerLine = Color(0xFFF1F5F9)

private data class SellerUser(val uid: String, val accountId: String, val name: String, val avatar: String, val idImage: String)
private data class SellerTransfer(val accountId: String, val name: String, val avatar: String, val amount: Long, val createdAt: Long)

private suspend fun sellerRequest(path: String, method: String = "GET", body: JSONObject? = null): JSONObject = withContext(Dispatchers.IO) {
    val currentUser = FirebaseAuth.getInstance().currentUser
        ?: throw IllegalStateException("Please sign in again to continue.")
    val idToken = Tasks.await(currentUser.getIdToken(false), 30, TimeUnit.SECONDS).token
        ?.takeIf { it.isNotBlank() }
        ?: throw IllegalStateException("Could not verify your Zyora session.")
    val connection = (URL(SellerApi + path).openConnection() as HttpURLConnection).apply {
        setRequestProperty("Authorization", "Bearer $idToken")
        requestMethod = method
        connectTimeout = 12000
        readTimeout = 15000
        setRequestProperty("Accept", "application/json")
        if (body != null) {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
    }
    try {
        if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val status = connection.responseCode
        val stream = if (status in 200..299) connection.inputStream else connection.errorStream
        val response = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
        if (status !in 200..299) throw IllegalStateException(response.optString("error", "Request failed"))
        response
    } finally {
        connection.disconnect()
    }
}

private fun sellerUser(json: JSONObject): SellerUser = SellerUser(
    uid = json.optString("uid"),
    accountId = json.optString("accountId"),
    name = json.optString("name", "User"),
    avatar = json.optString("avatar"),
    idImage = json.optString("idImage")
)

private fun formatTransferDate(timestamp: Long): String {
    return runCatching {
        val sdf = SimpleDateFormat("dd MMM yyyy h:mm:ss a", Locale.ENGLISH)
        sdf.format(Date(timestamp))
            .replace("AM", "am")
            .replace("PM", "pm")
    }.getOrDefault("")
}

@Composable
fun SellerCenter(
    onBack: () -> Unit = {},
    userId: String = "",
    accountId: String = "",
    ownerName: String = "",
    ownerAvatar: String = ""
) {
    val context = LocalContext.current
    val walletCachePrefs = remember(context) { context.getSharedPreferences("zyora_seller_wallet_cache", android.content.Context.MODE_PRIVATE) }
    val walletAccountKey = accountId.ifBlank { userId }
    var showingDetails by remember { mutableStateOf(false) }
    var detailTab by remember { mutableStateOf(0) } // 0 = User Recharge, 1 = Transfer
    var showWhatsappDialog by remember { mutableStateOf(false) }
    var showPaymentMethodSheet by remember { mutableStateOf(false) }
    var whatsappNumber by remember(userId) { mutableStateOf("") }
    var paymentMethod by remember(userId) { mutableStateOf("") }
    var isSavingContact by remember { mutableStateOf(false) }
    var targetId by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var owner by remember { mutableStateOf(SellerUser(userId, accountId, ownerName.ifBlank { "User" }, ownerAvatar, "")) }
    var selectedUser by remember { mutableStateOf<SellerUser?>(null) }
    var balance by remember(userId) { mutableStateOf(walletCachePrefs.getLong("balance_$userId", 0L).coerceAtLeast(0L)) }
    var isChecking by remember { mutableStateOf(false) }
    var isTransferring by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("") }
    var transfers by remember { mutableStateOf<List<SellerTransfer>>(emptyList()) }
    var detailsLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val walletSocket = remember(userId, accountId) {
        runCatching {
            IO.socket(SocketIOConfig.BASE_URL, IO.Options().apply {
                transports = arrayOf("websocket"); reconnection = true
                reconnectionAttempts = Int.MAX_VALUE; reconnectionDelay = 1000; reconnectionDelayMax = 5000
            })
        }.getOrNull()
    }
    DisposableEffect(walletSocket, userId, accountId) {
        val registerWallet = {
            if (userId.isNotBlank()) walletSocket?.emit(
                "register", JSONObject().put("userId", userId).put("accountId", walletAccountKey)
            )
        }
        val onConnect = Emitter.Listener { registerWallet() }
        val onBalanceUpdated = Emitter.Listener { args ->
            val payload = args.firstOrNull() as? JSONObject ?: return@Listener
            val eventUserId = payload.optString("userId")
            val updated = payload.optLong("balance", -1L)
            if (eventUserId in setOf(userId, accountId) && updated >= 0L) {
                scope.launch {
                    balance = updated
                    walletCachePrefs.edit().putLong("balance_$userId", updated)
                        .putLong("last_sync_$userId", System.currentTimeMillis()).apply()
                }
            }
        }
        walletSocket?.on(Socket.EVENT_CONNECT, onConnect)
        walletSocket?.on("seller_wallet_balance_updated", onBalanceUpdated)
        if (walletSocket?.connected() == true) registerWallet() else walletSocket?.connect()
        onDispose {
            walletSocket?.off(Socket.EVENT_CONNECT, onConnect)
            walletSocket?.off("seller_wallet_balance_updated", onBalanceUpdated)
            walletSocket?.disconnect(); walletSocket?.close()
        }
    }

    LaunchedEffect(userId) {
        if (userId.isBlank()) return@LaunchedEffect
        runCatching {
            val encoded = URLEncoder.encode(userId, "UTF-8")
            val profileResponse = sellerRequest("/api/users?uid=$encoded")
            val profile = profileResponse.optJSONObject("user")
                ?: profileResponse.optJSONArray("users")?.optJSONObject(0)
            if (profile != null) {
                owner = SellerUser(
                    uid = profile.optString("uid", userId),
                    accountId = profile.optString("accountId", accountId),
                    name = profile.optString("name", ownerName.ifBlank { "User" }),
                    avatar = profile.optString("image", ownerAvatar),
                    idImage = profile.optString("idImage", profile.optString("idCardImage"))
                )
                whatsappNumber = profile.optString("whatsapp", profile.optString("whatsApp", profile.optString("whatsappNumber")))
                paymentMethod = profile.optString("paymentMethod", profile.optString("payment_method", profile.optString("sellerPaymentMethod")))
            }
            balance = sellerRequest("/api/seller/wallet/$encoded").optLong("balance", 0L).coerceAtLeast(0L)
            walletCachePrefs.edit().putLong("balance_$userId", balance).apply()
        }.onFailure { statusMessage = it.message ?: "Could not load wallet" }
    }

    Box(Modifier.fillMaxSize().background(SellerScreenBg)) {
        Column(Modifier.fillMaxSize()) {
            // Top Header
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SellerBackArrow { if (showingDetails) showingDetails = false else onBack() }
                Text(
                    when {
                        !showingDetails -> "Coin Seller Center"
                        detailTab == 0 -> "Offline Recharge"
                        else -> "Details"
                    },
                    modifier = Modifier.weight(1f),
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = SellerText,
                    textAlign = TextAlign.Center,
                    letterSpacing = 0.2.sp
                )
                Spacer(Modifier.size(38.dp))
            }

            if (showingDetails) {
                LaunchedEffect(userId, showingDetails, detailTab) {
                    if (!showingDetails || userId.isBlank()) return@LaunchedEffect
                    detailsLoading = true
                    runCatching {
                        val encoded = URLEncoder.encode(userId, "UTF-8")
                        val rows = sellerRequest("/api/seller/transfers?senderId=$encoded").optJSONArray("transfers")
                        transfers = (0 until (rows?.length() ?: 0)).mapNotNull { index ->
                            val row = rows?.optJSONObject(index) ?: return@mapNotNull null
                            SellerTransfer(
                                row.optString("recipientAccountId"),
                                row.optString("recipientName", "User"),
                                row.optString("recipientAvatar"),
                                row.optLong("amount"),
                                row.optLong("createdAt")
                            )
                        }
                    }.onFailure { statusMessage = it.message ?: "Could not load transfer history" }
                    detailsLoading = false
                }

                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Segmented Tab Pill ("User Recharge" | "Transfer")
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(Color(0xFFEEF2F8))
                            .padding(3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (detailTab == 0) {
                            Column(
                                Modifier
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable { detailTab = 0 }
                                    .padding(horizontal = 20.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "User Recharge",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SellerBlue
                                )
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    Modifier
                                        .width(42.dp)
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(SellerBlue)
                                )
                            }
                        } else {
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .clickable { detailTab = 0 }
                                    .padding(horizontal = 20.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "User Recharge",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFF9CA3AF)
                                )
                            }
                        }

                        if (detailTab == 1) {
                            Column(
                                Modifier
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable { detailTab = 1 }
                                    .padding(horizontal = 22.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    "Transfer",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SellerBlue
                                )
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    Modifier
                                        .width(42.dp)
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(SellerBlue)
                                )
                            }
                        } else {
                            Box(
                                Modifier
                                    .clip(CircleShape)
                                    .clickable { detailTab = 1 }
                                    .padding(horizontal = 22.dp, vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "Transfer",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = Color(0xFF9CA3AF)
                                )
                            }
                        }
                    }

                    if (detailTab == 0) {
                        SellerRechargeFormSection(
                            userId = userId,
                            balance = balance,
                            onBalanceUpdated = { updated ->
                                balance = updated
                                walletCachePrefs.edit().putLong("balance_$userId", updated)
                                    .putLong("last_sync_$userId", System.currentTimeMillis()).apply()
                            },
                            targetId = targetId,
                            onTargetIdChange = { targetId = it },
                            amount = amount,
                            onAmountChange = { amount = it },
                            selectedUser = selectedUser,
                            onSelectedUserChange = { selectedUser = it },
                            isChecking = isChecking,
                            onIsCheckingChange = { isChecking = it },
                            isTransferring = isTransferring,
                            onIsTransferringChange = { isTransferring = it },
                            statusMessage = statusMessage,
                            onStatusMessageChange = { statusMessage = it },
                            scope = scope
                        )
                    } else {
                        if (detailsLoading) {
                            Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = SellerBlue)
                            }
                        }

                        if (!detailsLoading && transfers.isEmpty()) {
                            Text(
                                "No transfer records",
                                fontSize = 13.sp,
                                color = SellerMuted,
                                modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp)
                            )
                        }

                        transfers.forEach { record ->
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .shadow(4.dp, RoundedCornerShape(18.dp), ambientColor = Color(0x121E3A8A), spotColor = Color(0x121E3A8A))
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(Color.White, Color(0xFFFDFEFF), Color(0xFFF4F8FF))
                                        )
                                    )
                                    .border(1.dp, Color(0xFFEBF1FA), RoundedCornerShape(18.dp))
                            ) {
                                // Subtle blue wave curves matching the Details card image
                                Canvas(Modifier.matchParentSize()) {
                                    val w = size.width
                                    val h = size.height
                                    val topRightWave = Path().apply {
                                        moveTo(w * 0.56f, 0f)
                                        cubicTo(w * 0.68f, h * 0.28f, w * 0.86f, h * 0.24f, w, h * 0.36f)
                                        lineTo(w, 0f)
                                        close()
                                    }
                                    drawPath(topRightWave, color = Color(0xFFDCEAFE).copy(alpha = 0.55f))

                                    val bottomWave = Path().apply {
                                        moveTo(0f, h * 0.78f)
                                        cubicTo(w * 0.30f, h * 0.92f, w * 0.72f, h * 0.88f, w, h * 0.76f)
                                        lineTo(w, h)
                                        lineTo(0f, h)
                                        close()
                                    }
                                    drawPath(bottomWave, color = Color(0xFFE3EEFF).copy(alpha = 0.50f))
                                }

                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp)
                                ) {
                                    // Top Pill Badge: "Transfer"
                                    Box(
                                        Modifier
                                            .clip(CircleShape)
                                            .background(Color(0xFFDCEAFE))
                                            .padding(horizontal = 14.dp, vertical = 5.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            "Transfer",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = SellerBlue
                                        )
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    // Middle Row: To User + Recipient DP Avatar + Name/ID + Coin & -Amount
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "To User",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFF4B5563)
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        SellerAvatar(record.avatar, record.name, 44)
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                record.name,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = SellerText
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                record.accountId,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = SellerMuted
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            AsyncImage(
                                                model = SellerCoinIconUrl,
                                                contentDescription = "Coins",
                                                modifier = Modifier.size(22.dp),
                                                contentScale = ContentScale.Fit
                                            )
                                            Text(
                                                "%,d".format(-record.amount),
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = SellerText
                                            )
                                        }
                                    }

                                    Spacer(Modifier.height(12.dp))

                                    // Bottom Timestamp Row
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        SellerClockIcon()
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            formatTransferDate(record.createdAt),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = SellerMuted
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .padding(top = 4.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // 1. Top Profile Card (No avatar border, No crown on right)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .shadow(4.dp, RoundedCornerShape(18.dp), ambientColor = Color(0x141E3A8A), spotColor = Color(0x141E3A8A))
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.White, Color(0xFFF6FAFF), Color(0xFFEAF2FF))
                                )
                            )
                            .border(1.dp, Color(0xFFEBF1FA), RoundedCornerShape(18.dp))
                    ) {
                        Canvas(Modifier.matchParentSize()) {
                            val w = size.width
                            val h = size.height
                            val wave1 = Path().apply {
                                moveTo(w * 0.42f, h)
                                cubicTo(w * 0.56f, h * 0.62f, w * 0.78f, h * 0.55f, w, h * 0.34f)
                                lineTo(w, h)
                                close()
                            }
                            drawPath(wave1, color = Color(0xFFDCEAFE).copy(alpha = 0.65f))

                            val wave2 = Path().apply {
                                moveTo(w * 0.58f, h)
                                cubicTo(w * 0.72f, h * 0.76f, w * 0.86f, h * 0.72f, w, h * 0.56f)
                                lineTo(w, h)
                                close()
                            }
                            drawPath(wave2, color = Color(0xFFC7DFFE).copy(alpha = 0.55f))
                        }

                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SellerAvatar(owner.avatar, owner.name, 62)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(
                                    owner.name,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = SellerText
                                )
                                Spacer(Modifier.height(4.dp))
                                if (owner.idImage.isNotBlank()) {
                                    AsyncImage(
                                        model = owner.idImage,
                                        contentDescription = "Account ID",
                                        modifier = Modifier.height(22.dp).widthIn(max = 100.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                } else {
                                    Text(
                                        "ID: ${owner.accountId}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = SellerMuted
                                    )
                                }
                            }
                        }
                    }

                    // 2. WhatsApp & Payment Method Card
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Color(0x100F172A), spotColor = Color(0x100F172A))
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(1.dp, SellerLine, RoundedCornerShape(16.dp))
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { showWhatsappDialog = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SellerWhatsappLogo()
                            Spacer(Modifier.width(12.dp))
                            Text(
                                "WhatsApp",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SellerText
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                whatsappNumber.ifBlank { "—" },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = SellerText
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                Icons.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = SellerMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .height(1.dp)
                                .background(SellerLine)
                        )

                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { showPaymentMethodSheet = true }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val selectedMethodIcon = sellerPaymentIconUrl(paymentMethod)
                            if (selectedMethodIcon != null) {
                                AsyncImage(
                                    model = selectedMethodIcon,
                                    contentDescription = paymentMethod,
                                    modifier = Modifier.size(30.dp).clip(CircleShape),
                                    contentScale = ContentScale.Crop
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            Text(
                                "Payment Method",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SellerText
                            )
                            Spacer(Modifier.weight(1f))
                            if (paymentMethod.isNotBlank()) {
                                Text(
                                    paymentMethod,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = SellerMuted
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            Icon(
                                Icons.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = SellerMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // 3. Available Balance Card
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Color(0x100F172A), spotColor = Color(0x100F172A))
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(1.dp, SellerLine, RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AsyncImage(
                            model = SellerCoinIconUrl,
                            contentDescription = "Coins",
                            modifier = Modifier.size(44.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "%,d".format(balance),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = SellerText
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "Available Balance",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = SellerMuted
                            )
                        }
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(36.dp)
                                .background(Color(0xFFE5E7EB))
                        )
                        Spacer(Modifier.width(14.dp))
                        Row(
                            Modifier
                                .clip(CircleShape)
                                .background(SellerSoftBlueBg)
                                .clickable {
                                    detailTab = 0
                                    showingDetails = true
                                }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Filled.Description,
                                contentDescription = "Recharge",
                                tint = SellerBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                "Recharge",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SellerBlue
                            )
                        }
                    }

                    // 4. Total Balance Card
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Color(0x100F172A), spotColor = Color(0x100F172A))
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .border(1.dp, SellerLine, RoundedCornerShape(16.dp))
                            .padding(horizontal = 16.dp, vertical = 15.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Total Balance:",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SellerText
                        )
                        Spacer(Modifier.weight(1f))
                        AsyncImage(
                            model = SellerCoinIconUrl,
                            contentDescription = "Coins",
                            modifier = Modifier.size(22.dp),
                            contentScale = ContentScale.Fit
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "%,d".format(balance),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = SellerText
                        )
                    }

                    // 5-8. Sales Method, User ID, Amount & Transfer Button
                    SellerRechargeFormSection(
                        userId = userId,
                        balance = balance,
                        onBalanceUpdated = { updated ->
                            balance = updated
                            walletCachePrefs.edit().putLong("balance_$userId", updated)
                                .putLong("last_sync_$userId", System.currentTimeMillis()).apply()
                        },
                        targetId = targetId,
                        onTargetIdChange = { targetId = it },
                        amount = amount,
                        onAmountChange = { amount = it },
                        selectedUser = selectedUser,
                        onSelectedUserChange = { selectedUser = it },
                        isChecking = isChecking,
                        onIsCheckingChange = { isChecking = it },
                        isTransferring = isTransferring,
                        onIsTransferringChange = { isTransferring = it },
                        statusMessage = statusMessage,
                        onStatusMessageChange = { statusMessage = it },
                        scope = scope
                    )
                }
            }
        }

        if (showPaymentMethodSheet) {
            SellerPaymentMethodSheet(
                onClose = { showPaymentMethodSheet = false },
                onSelect = { selected ->
                    scope.launch {
                        isSavingContact = true
                        runCatching {
                            sellerRequest(
                                "/api/users", "PUT", JSONObject().put("uid", userId).put("id", userId)
                                    .put("appLongId", userId).put("accountId", walletAccountKey).put("paymentMethod", selected)
                            )
                            paymentMethod = selected
                            showPaymentMethodSheet = false
                        }.onFailure { statusMessage = it.message ?: "Could not save payment method" }
                        isSavingContact = false
                    }
                }
            )
        }
    }

    if (showWhatsappDialog) {
        Dialog(onDismissRequest = { if (!isSavingContact) showWhatsappDialog = false }) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).padding(18.dp)) {
                Text("WhatsApp", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = SellerText)
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFF1F2F4)).padding(horizontal = 13.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (whatsappNumber.isEmpty()) Text("Enter WhatsApp number", fontSize = 14.sp, color = SellerMuted)
                    BasicTextField(
                        value = whatsappNumber,
                        onValueChange = { whatsappNumber = it.filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' || ch == '-' }.take(20) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = TextStyle(fontSize = 14.sp, color = SellerText)
                    )
                }
                Spacer(Modifier.height(18.dp))
                Box(
                    Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(8.dp)).background(SellerBlue)
                        .clickable(enabled = !isSavingContact) {
                            scope.launch {
                                isSavingContact = true
                                runCatching {
                                    sellerRequest(
                                        "/api/users", "PUT", JSONObject().put("uid", userId).put("id", userId)
                                            .put("appLongId", userId).put("accountId", walletAccountKey).put("whatsapp", whatsappNumber.trim())
                                    )
                                    showWhatsappDialog = false
                                }.onFailure { statusMessage = it.message ?: "Could not save WhatsApp number" }
                                isSavingContact = false
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (isSavingContact) "Saving..." else "Save", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun SellerRechargeFormSection(
    userId: String,
    balance: Long,
    onBalanceUpdated: (Long) -> Unit,
    targetId: String,
    onTargetIdChange: (String) -> Unit,
    amount: String,
    onAmountChange: (String) -> Unit,
    selectedUser: SellerUser?,
    onSelectedUserChange: (SellerUser?) -> Unit,
    isChecking: Boolean,
    onIsCheckingChange: (Boolean) -> Unit,
    isTransferring: Boolean,
    onIsTransferringChange: (Boolean) -> Unit,
    statusMessage: String,
    onStatusMessageChange: (String) -> Unit,
    scope: CoroutineScope
) {
    val canTransfer = selectedUser != null && amount.toLongOrNull()?.let { it > 0 && it <= balance } == true && !isTransferring

    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Sales Method Card
        Row(
            Modifier
                .fillMaxWidth()
                .shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Color(0x100F172A), spotColor = Color(0x100F172A))
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .border(1.dp, SellerLine, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Sales method:",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = SellerText
            )
            Spacer(Modifier.width(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(20.dp)
                        .border(2.dp, SellerBlue, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .size(10.dp)
                            .background(SellerBlue, CircleShape)
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "User",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = SellerText
                )
            }
        }

        // User ID Input Section
        Column(Modifier.fillMaxWidth()) {
            Text(
                "User ID:",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = SellerText,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .shadow(2.dp, CircleShape, ambientColor = Color(0x0D0F172A), spotColor = Color(0x0D0F172A))
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE5E7EB), CircleShape),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.width(16.dp))
                Icon(
                    Icons.Filled.Person,
                    contentDescription = null,
                    tint = Color(0xFF9CA3AF),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (targetId.isEmpty()) {
                        Text("Please input the id", fontSize = 14.sp, color = SellerHint)
                    }
                    BasicTextField(
                        value = targetId,
                        onValueChange = {
                            onTargetIdChange(it.filter(Char::isDigit))
                            onSelectedUserChange(null)
                            onStatusMessageChange("")
                        },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = SellerText),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Box(
                    Modifier
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(SellerSoftBlueBg)
                        .clickable(enabled = !isChecking) {
                            if (targetId.isNotBlank() && !isChecking) scope.launch {
                                onIsCheckingChange(true); onSelectedUserChange(null); onStatusMessageChange("")
                                runCatching {
                                    val encoded = URLEncoder.encode(targetId, "UTF-8")
                                    val found = sellerRequest("/api/seller/user/$encoded").getJSONObject("user")
                                    onSelectedUserChange(sellerUser(found))
                                }.onFailure { onStatusMessageChange(it.message ?: "User not found") }
                                onIsCheckingChange(false)
                            }
                        }
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (isChecking) "..." else "Check",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SellerBlue
                    )
                }
            }

            // Searched User Result: Only Avatar & Name
            selectedUser?.let { found ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .shadow(2.dp, RoundedCornerShape(14.dp), ambientColor = Color(0x0D0F172A), spotColor = Color(0x0D0F172A))
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .border(1.dp, SellerLine, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SellerAvatar(found.avatar, found.name, 40)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        found.name,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = SellerText
                    )
                }
            }
        }

        // Amount Input Section
        Column(Modifier.fillMaxWidth()) {
            Text(
                "Amount:",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = SellerText,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .shadow(2.dp, CircleShape, ambientColor = Color(0x0D0F172A), spotColor = Color(0x0D0F172A))
                    .clip(CircleShape)
                    .background(Color.White)
                    .border(1.dp, Color(0xFFE5E7EB), CircleShape)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(22.dp)
                        .background(Color(0xFF9CA3AF), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "$",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (amount.isEmpty()) {
                        Text("Please input the number", fontSize = 14.sp, color = SellerHint)
                    }
                    BasicTextField(
                        value = amount,
                        onValueChange = {
                            onAmountChange(it.filter(Char::isDigit))
                            onStatusMessageChange("")
                        },
                        singleLine = true,
                        textStyle = TextStyle(fontSize = 14.sp, color = SellerText),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (amount.toLongOrNull() != null && amount.toLong() > balance) {
            Text(
                "Insufficient balance",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFFEF4444),
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        if (statusMessage.isNotBlank()) {
            Text(
                statusMessage,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (statusMessage == "Transfer successful") Color(0xFF16A34A) else Color(0xFFDC2626),
                modifier = Modifier.padding(start = 6.dp)
            )
        }

        Spacer(Modifier.height(4.dp))

        // Transfer Pill Button
        Box(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .shadow(
                    elevation = if (canTransfer) 6.dp else 2.dp,
                    shape = CircleShape,
                    ambientColor = Color(0x401D74F5),
                    spotColor = Color(0x401D74F5)
                )
                .clip(CircleShape)
                .background(
                    if (canTransfer) {
                        Brush.verticalGradient(listOf(Color(0xFF42A5FF), Color(0xFF1570EF)))
                    } else {
                        Brush.verticalGradient(listOf(Color(0xFF7CB9FF), Color(0xFF4D94F6)))
                    }
                )
                .clickable(enabled = canTransfer) {
                    val recipient = selectedUser ?: return@clickable
                    val coins = amount.toLongOrNull() ?: return@clickable
                    scope.launch {
                        onIsTransferringChange(true); onStatusMessageChange("")
                        runCatching {
                            val response = sellerRequest(
                                "/api/seller/transfer", "POST", JSONObject()
                                    .put("senderId", userId)
                                    .put("recipientAccountId", recipient.accountId)
                                    .put("amount", coins)
                                    .put("transferId", UUID.randomUUID().toString())
                            )
                            val updatedBalance = response.optLong("balance", (balance - coins)).coerceAtLeast(0L)
                            onBalanceUpdated(updatedBalance)
                            onAmountChange(""); onTargetIdChange(""); onSelectedUserChange(null)
                            onStatusMessageChange("Transfer successful")
                        }.onFailure { onStatusMessageChange(it.message ?: "Transfer failed") }
                        onIsTransferringChange(false)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (isTransferring) "Transferring..." else "Transfer",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

private fun sellerPaymentIconUrl(method: String): String? {
    return when (method.trim().lowercase()) {
        "gpay", "google pay", "googlepay" -> GPayIconUrl
        "phonepe", "phone pe" -> PhonePeIconUrl
        "paytm" -> PaytmIconUrl
        else -> null
    }
}

@Composable
private fun SellerWhatsappLogo() {
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(Color(0xFF25D366)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(18.dp)) {
            val w = size.width
            val h = size.height
            val cx = w * 0.52f
            val cy = h * 0.48f
            val outerR = w * 0.44f

            // Speech bubble tail (bottom-left)
            val tail = Path().apply {
                moveTo(w * 0.14f, h * 0.88f)
                lineTo(w * 0.22f, h * 0.64f)
                lineTo(w * 0.38f, h * 0.80f)
                close()
            }
            drawPath(tail, color = Color.White)

            // Outer white bubble ring
            drawCircle(color = Color.White, radius = outerR, center = Offset(cx, cy))
            drawCircle(color = Color(0xFF25D366), radius = outerR * 0.76f, center = Offset(cx, cy))

            // White phone handset inside
            val phone = Path().apply {
                moveTo(cx - outerR * 0.34f, cy - outerR * 0.36f)
                cubicTo(
                    cx - outerR * 0.46f, cy - outerR * 0.14f,
                    cx - outerR * 0.26f, cy + outerR * 0.24f,
                    cx + outerR * 0.24f, cy + outerR * 0.42f
                )
                lineTo(cx + outerR * 0.38f, cy + outerR * 0.26f)
                lineTo(cx + outerR * 0.20f, cy + outerR * 0.14f)
                lineTo(cx + outerR * 0.10f, cy + outerR * 0.22f)
                cubicTo(
                    cx - outerR * 0.06f, cy + outerR * 0.14f,
                    cx - outerR * 0.16f, cy + outerR * 0.02f,
                    cx - outerR * 0.22f, cy - outerR * 0.12f
                )
                lineTo(cx - outerR * 0.14f, cy - outerR * 0.22f)
                lineTo(cx - outerR * 0.24f, cy - outerR * 0.38f)
                close()
            }
            drawPath(phone, color = Color.White)
        }
    }
}

@Composable
private fun SellerClockIcon() {
    Canvas(Modifier.size(16.dp)) {
        val stroke = 1.4.dp.toPx()
        val r = (size.minDimension - stroke) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = SellerMuted,
            radius = r,
            center = c,
            style = Stroke(width = stroke)
        )
        drawLine(
            color = SellerMuted,
            start = c,
            end = Offset(c.x, c.y - r * 0.52f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = SellerMuted,
            start = c,
            end = Offset(c.x + r * 0.44f, c.y + r * 0.18f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SellerPaymentMethodSheet(
    onClose: () -> Unit,
    onSelect: (String) -> Unit
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClose() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .background(Color.White)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            Text(
                "Select payment method",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = SellerText
            )
            Spacer(Modifier.height(6.dp))
            listOf("GPay", "PhonePe", "Paytm").forEach { method ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(method) }
                        .padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val iconUrl = sellerPaymentIconUrl(method)
                    if (iconUrl != null) {
                        AsyncImage(
                            model = iconUrl,
                            contentDescription = method,
                            modifier = Modifier.size(34.dp).clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Text(
                        method,
                        Modifier.padding(start = 12.dp).weight(1f),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = SellerText
                    )
                    Text(
                        "Select",
                        fontSize = 13.sp,
                        color = SellerBlue,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun SellerAvatar(url: String, name: String, size: Int) {
    Box(
        Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color(0xFFEFF6FF)),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Text(
                name.firstOrNull()?.uppercase() ?: "U",
                fontSize = (size / 2.5f).sp,
                fontWeight = FontWeight.Bold,
                color = SellerBlue
            )
        }
    }
}

@Composable
private fun SellerBackArrow(onClick: () -> Unit) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(Color(0xFFEEF2F6))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            Icons.Filled.ArrowBack,
            contentDescription = "Back",
            tint = SellerText,
            modifier = Modifier.size(20.dp)
        )
    }
}
