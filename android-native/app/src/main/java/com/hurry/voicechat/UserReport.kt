package com.hurry.voicechat

import android.content.Context
import org.json.JSONObject
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.client.Ack
import java.util.UUID
import java.net.HttpURLConnection
import java.net.URL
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val UserReportBlue = Color(0xFF2563EB)
private val UserReportFieldBgColor = Color(0xFFF5F6F8)
private val UserReportPlaceholderColor = Color(0xFFBDBDBD)
private val UserReportLabelTextColor = Color(0xFF374151)
private val UserReportOptionTextColor = Color(0xFF1F2937)
private val UserReportRequiredRed = Color(0xFFE53935)
private val UserReportRadioBorderColor = Color(0xFFD1D5DB)

internal suspend fun updateZyoraUserBlock(context: Context, blockerId: String, blockedId: String, block: Boolean): Boolean {
    if (blockerId.isBlank() || blockedId.isBlank() || blockerId == blockedId) return false
    return runCatching {
        SocketIOConfig.requestSocialFollowCommand(
            "user_block_update",
            JSONObject()
                .put("targetId", blockedId)
                .put("action", if (block) "block" else "unblock")
        ).optBoolean("success")
    }.getOrDefault(false)
}

internal suspend fun fetchZyoraUserBlockState(viewerId: String, targetId: String): Pair<Boolean, Boolean> {
    if (viewerId.isBlank() || targetId.isBlank() || viewerId == targetId) return false to false
    return runCatching {
        val response = SocketIOConfig.requestSocialFollowCommand(
            "user_block_status_request",
            JSONObject().put("targetId", targetId)
        )
        response.optBoolean("viewerBlockedTarget") to response.optBoolean("targetBlockedViewer")
    }.getOrDefault(false to false)
}

@Composable
fun UserReport(
    targetName: String,
    targetImage: String,
    targetId: String,
    onDismiss: () -> Unit,
    idBadgeImage: String? = null,
    contextPostId: String = "",
    contextPostText: String = "",
    contextPostImages: List<String> = emptyList()
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        val authPrefs = remember { context.getSharedPreferences("hurry_auth", Context.MODE_PRIVATE) }
        val localIndexDb = remember { NativeIndexDatabase(context) }
        var reportIdInput by remember(targetId) { mutableStateOf(targetId) }
        var reportCategory by remember { mutableStateOf("") }
        var reportDescription by remember { mutableStateOf("") }
        var reportSubmitted by remember { mutableStateOf(false) }

        val reportTypes = listOf(
            "Porn",
            "Harassment",
            "Violence",
            "Fraud",
            "Abusing",
            "Gambling",
            "Fake Official",
            "Hate speech",
            "Other"
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White)
        ) {
            // Top Header - Pure White background, Left Back Icon aur Middle Report Heading
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    UserReportBackChevronIcon(color = Color.Black)
                }

                Text(
                    text = "Report",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp,
                        color = Color.Black
                    ),
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Success Screen
            if (reportSubmitted) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.White)
                        .padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFE7F8F0)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = Color(0xFF16A36A),
                            modifier = Modifier.size(38.dp)
                        )
                    }
                    Text(
                        "Thanks for letting us know",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF202633),
                        modifier = Modifier.padding(top = 20.dp)
                    )
                    Text(
                        "Your report helps us keep Zyora safe for everyone.",
                        color = Color(0xFF77808E),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 28.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = UserReportBlue)
                    ) {
                        Text("Done", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                // Pure White Scrollable Form Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(Color.White)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                ) {
                    // 1. Report ID (Grey Input Bar)
                    UserReportRequiredSectionLabel("Report ID")
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(UserReportFieldBgColor)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (reportIdInput.isEmpty()) {
                                Text(
                                    text = "Please input the report id",
                                    color = UserReportPlaceholderColor,
                                    fontSize = 15.sp
                                )
                            }
                            BasicTextField(
                                value = reportIdInput,
                                onValueChange = { reportIdInput = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = UserReportOptionTextColor,
                                    fontSize = 15.sp
                                ),
                                cursorBrush = SolidColor(UserReportBlue),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        Text(
                            text = "Check",
                            color = UserReportBlue,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) {
                                // Report ID check action yahan connect kar sakte ho
                            }
                        )
                    }

                    Spacer(Modifier.height(22.dp))

                    // 2. Reports Type
                    UserReportRequiredSectionLabel("Reports Type")
                    Spacer(Modifier.height(10.dp))
                    reportTypes.forEach { option ->
                        val isSelected = reportCategory == option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(
                                    indication = null,
                                    interactionSource = remember { MutableInteractionSource() }
                                ) { reportCategory = option }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = 1.5.dp,
                                        color = if (isSelected) UserReportBlue else UserReportRadioBorderColor,
                                        shape = CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(UserReportBlue)
                                    )
                                }
                            }

                            Spacer(Modifier.width(12.dp))

                            Text(
                                text = option,
                                fontSize = 15.sp,
                                color = UserReportOptionTextColor,
                                fontWeight = FontWeight.Normal
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // 3. Description (Grey Input Box)
                    UserReportRequiredSectionLabel("Description")
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(124.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(UserReportFieldBgColor)
                            .padding(14.dp)
                    ) {
                        if (reportDescription.isEmpty()) {
                            Text(
                                text = "Describe issue in brief.",
                                color = UserReportPlaceholderColor,
                                fontSize = 15.sp
                            )
                        }
                        BasicTextField(
                            value = reportDescription,
                            onValueChange = { if (it.length <= 500) reportDescription = it },
                            textStyle = TextStyle(
                                color = UserReportOptionTextColor,
                                fontSize = 15.sp,
                                lineHeight = 20.sp
                            ),
                            cursorBrush = SolidColor(UserReportBlue),
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Spacer(Modifier.height(20.dp))
                }

                // Fixed Bottom Submit Button - Hamesha Solid Blue, kabhi dim nahi hoga
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Button(
                        onClick = {
                            if (reportCategory.isNotBlank()) {
                                val timestamp = System.currentTimeMillis()
                                val senderId = authPrefs.getString("uid", "").orEmpty()
                                    .ifBlank { authPrefs.getString("accountId", "").orEmpty() }
                                val reportId = "report_${UUID.randomUUID()}"
                                val finalReportedId = reportIdInput.trim().ifBlank { targetId }
                                val payload = JSONObject()
                                    .put("id", reportId)
                                    .put("senderId", senderId)
                                    .put("senderName", authPrefs.getString("name", "User").orEmpty())
                                    .put("senderPhoto", authPrefs.getString("image", "").orEmpty())
                                    .put("reportedId", finalReportedId)
                                    .put("reportedName", targetName)
                                    .put("reportedPhoto", targetImage)
                                    .put("reportedPostId", contextPostId)
                                    .put("reportedPostText", contextPostText)
                                    .put("reportedPostImages", org.json.JSONArray(contextPostImages))
                                    .put("category", reportCategory)
                                    .put("description", reportDescription.trim())
                                    .put("timestamp", timestamp)
                                localIndexDb.saveUserReport(reportId, payload)
                                runCatching {
                                    val reportSocket = IO.socket(SocketIOConfig.BASE_URL, IO.Options().apply {
                                        forceNew = true
                                        transports = arrayOf("websocket")
                                    })
                                    reportSocket.on(Socket.EVENT_CONNECT) {
                                        reportSocket.emit("user_report", payload, Ack {
                                            reportSocket.disconnect()
                                            reportSocket.close()
                                        })
                                    }
                                    reportSocket.connect()
                                }
                                reportSubmitted = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = UserReportBlue,
                            contentColor = Color.White,
                            disabledContainerColor = UserReportBlue,
                            disabledContentColor = Color.White
                        )
                    ) {
                        Text(
                            "Submit",
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UserReportRequiredSectionLabel(title: String) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = UserReportRequiredRed, fontWeight = FontWeight.Medium)) {
                append("*")
            }
            withStyle(SpanStyle(color = UserReportLabelTextColor, fontWeight = FontWeight.Medium)) {
                append(title)
            }
        },
        fontSize = 15.sp
    )
}

@Composable
private fun UserReportBackChevronIcon(color: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val stroke = 2.2.dp.toPx()
        val midY = size.height / 2f
        val leftX = size.width * 0.30f
        val rightX = size.width * 0.66f
        val topY = size.height * 0.18f
        val bottomY = size.height * 0.82f

        drawLine(
            color = color,
            start = Offset(rightX, topY),
            end = Offset(leftX, midY),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(leftX, midY),
            end = Offset(rightX, bottomY),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserDangerActionMenu(
    expanded: Boolean,
    isBlocked: Boolean,
    onDismiss: () -> Unit,
    onBlockedChange: (Boolean) -> Unit,
    onReport: () -> Unit
) {
    if (!expanded) return

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        contentColor = Color.White,
        scrimColor = Color.Transparent,
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 24.dp)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
            ) {
                androidx.compose.material3.Text(
                    "Report",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            onReport()
                        }
                        .padding(vertical = 18.dp),
                    color = Color.White,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Medium
                )
                Divider(color = Color.DarkGray.copy(alpha = 0.5f), thickness = 0.5.dp)
                androidx.compose.material3.Text(
                    if (isBlocked) "Unblock" else "Block",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onBlockedChange(!isBlocked)
                            onDismiss()
                        }
                        .padding(vertical = 18.dp),
                    color = Color.White,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6)),
                shape = RoundedCornerShape(12.dp)
            ) {
                androidx.compose.material3.Text(
                    "Cancel",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
