package com.hurry.voicechat

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.AsyncImagePainter

/**
 * Keeps an assigned DP visible while loading. If it is absent or fails,
 * use the matching gender artwork; unknown gender retains the legacy fallback.
 */
const val ZYORA_DEFAULT_AVATAR_URL = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000d0408211a5b096ee1cc2d12a.png"

private fun normalizeZyoraAvatarSource(raw: String): String {
    val source = raw.trim()
    if (source.isBlank() || source.equals("null", true) || source.equals("undefined", true)) return ""
    if (source.startsWith("data:", true) || source.startsWith("content:", true) || source.startsWith("file:", true)) return source
    val activeApi = "https://zyora-group-voice-chat.onrender.com"
    if (source.startsWith("http://", true) || source.startsWith("https://", true)) {
        return source.replace(
            Regex("^https?://(?:zyora-group-voice-chat|zyora-server(?:-[a-z0-9]+)?)\\.onrender\\.com", RegexOption.IGNORE_CASE),
            activeApi
        )
    }
    if (source.startsWith("/")) return "$activeApi$source"
    return "$activeApi/${source.trimStart('/')}"
}

@Composable
fun FallbackAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    gender: String = ""
) {
    val normalizedModel: Any? = if (model is String) normalizeZyoraAvatarSource(model) else model
    val source = normalizedModel?.toString()?.trim().orEmpty()
    val validSource = source.isNotEmpty() &&
        !source.equals("null", true) &&
        !source.equals("undefined", true) &&
        !source.equals("/default-avatar.png", true) &&
        !source.equals("default-avatar.png", true) &&
        !source.substringBefore("?").endsWith("/default-avatar.png", true)

    val normalizedGender = gender.trim().lowercase()
    val genderFallback = when {
        normalizedGender in setOf("female", "woman", "f", "2") -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20260804_211013.jpg"
        normalizedGender in setOf("male", "man", "m", "1") -> "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/IMG_20260804_211031.jpg"
        else -> ZYORA_DEFAULT_AVATAR_URL
    }
    val painter = rememberAsyncImagePainter(model = if (validSource) normalizedModel else genderFallback)
    val painterState by painter.state.collectAsState()
    val fallbackPainter = rememberAsyncImagePainter(model = genderFallback)
    val displayedPainter = if (!validSource || painterState is AsyncImagePainter.State.Error) fallbackPainter else painter

    Image(
        painter = displayedPainter,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale
    )
}
