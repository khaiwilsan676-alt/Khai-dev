package com.hurry.voicechat

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val ReportsTopGradient = Brush.verticalGradient(
    0.0f  to Color(0xFF2563EB),
    0.97f to Color(0xFFEFF6FF),
    1.0f  to Color(0xFFF9FAFB)
)

private val ReportBlue = Color(0xFF2563EB)
private val FieldBgColor = Color(0xFFF5F6F8)
private val PlaceholderColor = Color(0xFFBDBDBD)
private val LabelTextColor = Color(0xFF374151)
private val OptionTextColor = Color(0xFF1F2937)
private val RequiredRed = Color(0xFFE53935)
private val RadioBorderColor = Color(0xFFD1D5DB)

data class ReportNative(
    val id: String = "",
    val senderId: String = "",
    val senderName: String = "",
    val reportedId: String = "",
    val reportedName: String = "",
    val category: String = "",
    val description: String = "",
    val proofImage: String = "",
    val timestamp: Long = 0L
)

@Composable
fun Reports(onBack: () -> Unit = {}) {
    var reportId by remember { mutableStateOf("") }
    var selectedType by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<ReportNative?>(null) }
    val reports = remember { mutableStateListOf<ReportNative>() }

    val reportTypes = listOf(
        "Porn",
        "Harassment",
        "Violence",
        "Fraud",
        "Voice violation",
        "Low-quality",
        "Political violation",
        "Hate speech",
        "Other"
    )

    if (selected != null) {
        ReportDetails(selected!!, { selected = null })
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        // Top Header - Purane gradient ke sath, Left Back Icon aur Middle Report Heading
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(ReportsTopGradient)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                BackChevronIcon(color = Color.Black)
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

        // Pure White Scrollable Form Body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            // 1. Report ID
            RequiredSectionLabel("Report ID")
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(FieldBgColor)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (reportId.isEmpty()) {
                        Text(
                            text = "Please input the report id",
                            color = PlaceholderColor,
                            fontSize = 15.sp
                        )
                    }
                    BasicTextField(
                        value = reportId,
                        onValueChange = { reportId = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = OptionTextColor,
                            fontSize = 15.sp
                        ),
                        cursorBrush = SolidColor(ReportBlue),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.width(8.dp))

                Text(
                    text = "Check",
                    color = ReportBlue,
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
            RequiredSectionLabel("Reports Type")
            Spacer(Modifier.height(10.dp))
            reportTypes.forEach { option ->
                val isSelected = selectedType == option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            indication = null,
                            interactionSource = remember { MutableInteractionSource() }
                        ) { selectedType = option }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .border(
                                width = 1.5.dp,
                                color = if (isSelected) ReportBlue else RadioBorderColor,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(ReportBlue)
                            )
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    Text(
                        text = option,
                        fontSize = 15.sp,
                        color = OptionTextColor,
                        fontWeight = FontWeight.Normal
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // 3. Description
            RequiredSectionLabel("Description")
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(FieldBgColor)
                    .padding(14.dp)
            ) {
                if (description.isEmpty()) {
                    Text(
                        text = "Describe issue in brief.",
                        color = PlaceholderColor,
                        fontSize = 15.sp
                    )
                }
                BasicTextField(
                    value = description,
                    onValueChange = { description = it },
                    textStyle = TextStyle(
                        color = OptionTextColor,
                        fontSize = 15.sp,
                        lineHeight = 20.sp
                    ),
                    cursorBrush = SolidColor(ReportBlue),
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
                    val trimmedId = reportId.trim()
                    val trimmedDesc = description.trim()
                    if (trimmedId.isNotEmpty() && selectedType.isNotEmpty() && trimmedDesc.isNotEmpty()) {
                        reports.add(
                            ReportNative(
                                id = System.currentTimeMillis().toString(),
                                reportedId = trimmedId,
                                category = selectedType,
                                description = trimmedDesc,
                                timestamp = System.currentTimeMillis()
                            )
                        )
                        reportId = ""
                        selectedType = ""
                        description = ""
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ReportBlue,
                    contentColor = Color.White,
                    disabledContainerColor = ReportBlue,
                    disabledContentColor = Color.White
                )
            ) {
                Text(
                    text = "Submit",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun RequiredSectionLabel(title: String) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = RequiredRed, fontWeight = FontWeight.Medium)) {
                append("*")
            }
            withStyle(SpanStyle(color = LabelTextColor, fontWeight = FontWeight.Medium)) {
                append(title)
            }
        },
        fontSize = 15.sp
    )
}

@Composable
private fun BackChevronIcon(color: Color) {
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

@Composable
private fun ReportDetails(report: ReportNative, onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color.White)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(ReportsTopGradient)
                .padding(top = 28.dp, start = 8.dp, end = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("‹") }
            Text("Report Details", style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item {
                Text("Types", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Violence", "Abusing", "Illegal", "Other's").forEach {
                        Text(it, Modifier.background(FieldBgColor).padding(14.dp))
                    }
                }
                Spacer(Modifier.height(20.dp))
                Text("Description", style = MaterialTheme.typography.titleMedium)
                Text(report.description.ifBlank { "No description provided" }, Modifier.fillMaxWidth().padding(vertical = 12.dp))
                Text("Uploaded Image", style = MaterialTheme.typography.titleMedium)
                Text(if (report.proofImage.isBlank()) "No Image" else report.proofImage, Modifier.padding(vertical = 12.dp))
            }
        }
    }
}
