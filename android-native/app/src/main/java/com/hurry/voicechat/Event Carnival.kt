package com.hurry.voicechat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

private const val EVENT_CARNIVAL_RAW =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"

private val EventCarnivalBackground = Color(0xFF190223)
private val EventCarnivalCardTop = Color(0xFF43085D)
private val EventCarnivalCardMid = Color(0xFF36054C)
private val EventCarnivalCardBottom = Color(0xFF2B033E)
private val EventCarnivalBorderTop = Color(0xFFC59EDB)
private val EventCarnivalBorderMid = Color(0xFF8C5EA6)
private val EventCarnivalBorderBottom = Color(0xFFA778C2)

@Composable
fun EventCarnival(onBack: () -> Unit = {}) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EventCarnivalBackground)
    ) {
        AsyncImage(
            model = EVENT_CARNIVAL_RAW + "file_00000000497081f68f7c30b0cc950eed.png",
            contentDescription = "Event Carnival banner",
            modifier = Modifier
                .fillMaxWidth()
                .height(430.dp),
            contentScale = ContentScale.Crop
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 16.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            EventCarnivalCardTop,
                            EventCarnivalCardMid,
                            EventCarnivalCardBottom
                        )
                    )
                )
                .border(
                    1.dp,
                    Brush.verticalGradient(
                        listOf(
                            EventCarnivalBorderTop,
                            EventCarnivalBorderMid,
                            EventCarnivalBorderBottom
                        )
                    ),
                    RoundedCornerShape(18.dp)
                )
                .padding(horizontal = 18.dp, vertical = 22.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Event Carnival",
                color = Color.White,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
    }
}
