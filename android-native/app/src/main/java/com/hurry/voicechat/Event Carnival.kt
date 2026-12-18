package com.hurry.voicechat

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage

private const val EVENT_CARNIVAL_RAW =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"
private const val EVENT_CARNIVAL_APPLY_URL =
    "https://gjpug8cim254.jp.larksuite.com/share/base/form/shrjpaj9hgmzU05OQYQuINfDk9d"

private val EventCarnivalBackground = Color(0xFF190223)
private val EventCarnivalCardTop = Color(0xFF43085D)
private val EventCarnivalCardMid = Color(0xFF36054C)
private val EventCarnivalCardBottom = Color(0xFF2B033E)
private val EventCarnivalBorderTop = Color(0xFFC59EDB)
private val EventCarnivalBorderMid = Color(0xFF8C5EA6)
private val EventCarnivalBorderBottom = Color(0xFFA778C2)

@Composable
fun EventCarnival(
    onBack: () -> Unit = {},
    onApply: () -> Unit = {}
 ) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EventCarnivalBackground)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(430.dp)
        ) {
            AsyncImage(
                model = EVENT_CARNIVAL_RAW + "file_00000000497081f68f7c30b0cc950eed.png",
                contentDescription = "Event Carnival banner",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            // Top image ke bottom edge par 5% mix fade
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.05f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                EventCarnivalBackground
                            )
                        )
                    )
            )
        }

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
                .padding(horizontal = 18.dp, vertical = 22.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "WELCOME TO ZYORA EVENTS!",
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                EventSectionTitle("ZYORA EVENT RULES")
                Spacer(modifier = Modifier.height(8.dp))
                EventBodyText(
                    """
                    1. All events must follow Zyora Community Guidelines.
                    2. No abusive, hateful or inappropriate content.
                    3. No fake events or misleading information.
                    4. No harassment, bullying or personal attacks.
                    5. No sharing of private information.
                    6. Event hosts are responsible for maintaining a safe environment.
                    7. No spam or promotional abuse.
                    8. Respect all event participants.
                    9. Zyora reserves the right to remove events that violate these rules.
                    10. Repeated violations may result in event creation restrictions.
                    """.trimIndent()
                )

                EventSectionDivider()

                EventSectionTitle("EVENT CATEGORIES")
                Spacer(modifier = Modifier.height(8.dp))
                EventBodyText(
                    """
                    1. PK Battle
                    2. Singing
                    3. Shayari
                    4. Poetry
                    5. Debate
                    """.trimIndent()
                )

                EventSectionDivider()

                EventSectionTitle("WINNER REWARDS")
                Spacer(modifier = Modifier.height(8.dp))
                EventBodyText(
                    """
                    Winners of Zyora Events will receive surprise gifts from the Official Zyora Team!

                    Surprise Rewards May Include:

                    - Coins
                    - Exclusive Frames
                    - Special Gifts
                    """.trimIndent()
                )

                EventSectionDivider()

                EventSectionTitle("OFFICIAL SUPPORT")
                Spacer(modifier = Modifier.height(8.dp))
                EventBodyText(
                    """
                    - The Official Zyora Team will provide support for approved events.
                    - Event hosts will receive an host Frame
                    - Event banners will be displayed to promote their events.
                    - The Event Winner will be Decide By Zyora Official Team & Rewards
                    """.trimIndent()
                )

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "CREATE EVENT ,WIN EXCITING REWARDS",
                    color = EventCarnivalBorderTop,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Regard Zyora Team,",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Scroll ke sabse last mein clean 3D Apply Button (floating nahi)
        Apply3DButton(
            onClick = {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(EVENT_CARNIVAL_APPLY_URL))
                )
                onApply()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 22.dp)
        )
    }
}

@Composable
private fun EventSectionTitle(title: String) {
    Text(
        text = title,
        color = EventCarnivalBorderTop,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun EventBodyText(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.92f),
        fontSize = 13.5.sp,
        lineHeight = 20.sp
    )
}

@Composable
private fun EventSectionDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp)
            .height(1.dp)
            .background(EventCarnivalBorderMid.copy(alpha = 0.45f))
    )
}

@Composable
private fun Apply3DButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val buttonShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .height(52.dp)
            .shadow(
                elevation = 10.dp,
                shape = buttonShape,
                ambientColor = EventCarnivalBorderMid,
                spotColor = EventCarnivalCardTop
            )
            .clip(buttonShape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF7417A0),
                        EventCarnivalCardTop,
                        EventCarnivalCardMid,
                        EventCarnivalCardBottom
                    )
                )
            )
            .border(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        EventCarnivalBorderTop,
                        EventCarnivalBorderMid,
                        EventCarnivalBorderBottom
                    )
                ),
                shape = buttonShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        // Top glossy 3D highlight
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.45f)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.18f),
                            Color.Transparent
                        )
                    )
                )
        )

        Text(
            text = "Apply",
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp
        )
    }
}
