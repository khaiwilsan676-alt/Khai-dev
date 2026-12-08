package com.hurry.voicechat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

private const val ONE_DOLLAR_RECHARGE_RAW =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"

@Composable
fun OneDollarRecharge(onBack: () -> Unit = {}) {
    BackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color(0xFF380308))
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

            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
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
                .fillMaxWidth()
                .wrapContentHeight(),
            contentScale = ContentScale.FillWidth
        )
    }
}
