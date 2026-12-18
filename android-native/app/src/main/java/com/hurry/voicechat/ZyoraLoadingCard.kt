package com.hurry.voicechat

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

/** One visible slow-load card per app process; resets naturally on a fresh app launch. */
private object ZyoraLoadingSession {
    private val shown = AtomicBoolean(false)
    fun claim(): Boolean = shown.compareAndSet(false, true)
}

/**
 * Compact app-wide loading card.
 * Brief requests do not flash a loader; it appears only after loading persists.
 * No dim/grey scrim is applied to the page behind the card.
 */
@Composable
fun ZyoraLoadingCard(
    loading: Boolean,
    modifier: Modifier = Modifier
) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (!loading) {
            visible = false
        } else {
            delay(400)
            visible = ZyoraLoadingSession.claim()
        }
    }
    if (!visible) return

    val transition = rememberInfiniteTransition(label = "zyoraLoadingDots")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "zyoraLoadingDotsWave"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {},
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(104.dp)
                .height(76.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (index in 0..2) {
                    val phase = ((progress - index * 0.22f) % 1f + 1f) % 1f
                    val wave = (kotlin.math.sin(phase * 2.0 * kotlin.math.PI).toFloat() + 1f) * 0.5f
                    val dotScale = 0.42f + 0.68f * wave
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .graphicsLayer {
                                scaleX = dotScale
                                scaleY = dotScale
                            }
                            .background(Color(0xFF2563EB), CircleShape)
                    )
                }
            }
        }
    }
}
