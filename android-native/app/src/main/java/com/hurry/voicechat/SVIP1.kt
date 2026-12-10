package com.hurry.voicechat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

private const val SVIP1_RAW_BASE =
    "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"

@Composable
fun SVIP1Page(onBack: () -> Unit = {}) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // The supplied artwork remains the base layer; the supplied video is
        // rendered above it using the existing looping, muted transparent player.
        AsyncImage(
            model = SVIP1_RAW_BASE + "file_00000000ead481fa95bb49d73d3834f5.png",
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            SvipVideoPlayer(
                videoUrl = SVIP1_RAW_BASE + "gemini_generated_video_05474da8~2.mp4"
            )
        }

        Icon(
            imageVector = Icons.Default.ArrowBack,
            contentDescription = "Back",
            tint = Color.White,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 14.dp, top = 10.dp)
                .size(28.dp)
                .clickable { onBack() }
        )
    }
}
