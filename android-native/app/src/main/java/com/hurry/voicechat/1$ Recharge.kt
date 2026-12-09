package com.hurry.voicechat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

private const val ONE_DOLLAR_RECHARGE_RAW =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"

private val OneDollarRechargeBackground = Color(0xFF4A081B)

@Composable
fun OneDollarRecharge(onBack: () -> Unit = {}) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OneDollarRechargeBackground)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(390.dp)
        ) {
            AsyncImage(
                model = ONE_DOLLAR_RECHARGE_RAW + "file_000000002a20824393cd535aab661417.png",
                contentDescription = "1 dollar recharge banner",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter
            )

            // Top banner image ke bottom par 2% mix fade
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.02f)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                OneDollarRechargeBackground
                            )
                        )
                    )
            )

            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 8.dp, top = 8.dp)
                    .size(44.dp)
            ) {
                AsyncImage(
                    model = ONE_DOLLAR_RECHARGE_RAW + "IMG_20261119_225146.png",
                    contentDescription = "Back",
                    modifier = Modifier.size(32.dp),
                    contentScale = ContentScale.Fit
                )
            }
        }

        AsyncImage(
            model = ONE_DOLLAR_RECHARGE_RAW + "IMG_20261208_133026.png",
            contentDescription = "1 dollar recharge details",
            modifier = Modifier
                .padding(top = 36.dp)
                .fillMaxWidth(0.92f)
                .align(Alignment.CenterHorizontally)
                .wrapContentHeight()
                .clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.FillWidth
        )
    }
}
