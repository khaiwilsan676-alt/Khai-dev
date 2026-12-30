package com.hurry.voicechat

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.AsyncImagePainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest

/**
 * Keeps an assigned DP visible while loading. If it is absent or fails,
 * use the matching gender artwork; unknown gender retains the legacy fallback.
 *
 * Static files in the repository's public directory use GitHub Raw. Dynamic
 * uploads/API routes remain on the active Zyora backend.
 */
const val ZYORA_DEFAULT_AVATAR_URL = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/file_00000000d0408211a5b096ee1cc2d12a.png"

private const val ZYORA_RAW_PUBLIC = "https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/main/public/"
private const val ZYORA_ACTIVE_API = "https://zyora-group-voice-chat.onrender.com"

private fun normalizeZyoraAvatarSource(raw: String): String {
    val source = raw.trim()
    if (source.isBlank() || source.equals("null", true) || source.equals("undefined", true)) return ""
    if (source.startsWith("data:", true) || source.startsWith("content:", true) || source.startsWith("file:", true)) return source

    if (source.startsWith("http://", true) || source.startsWith("https://", true)) {
        return source.replace(
            Regex("^https?://(?:zyora-group-voice-chat|zyora-server(?:-[a-z0-9]+)?)\\.onrender\\.com", RegexOption.IGNORE_CASE),
            ZYORA_ACTIVE_API
        )
    }

    // API routes and uploaded user/room DPs are dynamic backend media, not
    // repository assets. Treat relative and absolute storage paths identically;
    // otherwise "room-dp/..." and "user-dp/..." are incorrectly requested from
    // GitHub Raw and every room surface receives a broken image URL.
    val dynamicPrefixes = listOf(
        "api/", "uploads/", "storage/", "user-uploads/",
        "room-dp/", "user-dp/", "room-images/", "profile-images/",
        "profile-image/", "user-images/"
    )
    val relativePath = source.trimStart('/')
    if (dynamicPrefixes.any { relativePath.startsWith(it, true) }) {
        return "$ZYORA_ACTIVE_API/$relativePath"
    }

    // Plain asset names (including a leading "public/") are immutable static files.
    val assetPath = relativePath.removePrefix("public/")
    if (!assetPath.contains("..")) return ZYORA_RAW_PUBLIC + assetPath
    return "$ZYORA_ACTIVE_API/$relativePath"
}

@Composable
fun FallbackAsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    gender: String = ""
) {
    val context = LocalContext.current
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

    val requestedSource = if (validSource) normalizedModel else genderFallback
    val imageRequest = remember(requestedSource, context) {
        ImageRequest.Builder(context)
            .data(requestedSource)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED)
            .build()
    }
    val painter = rememberAsyncImagePainter(model = imageRequest)
    val painterState by painter.state.collectAsState()
    val fallbackRequest = remember(genderFallback, context) {
        ImageRequest.Builder(context)
            .data(genderFallback)
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            .networkCachePolicy(CachePolicy.ENABLED)
            .build()
    }
    val fallbackPainter = rememberAsyncImagePainter(model = fallbackRequest)
    val displayedPainter = if (!validSource || painterState is AsyncImagePainter.State.Error) fallbackPainter else painter

    Image(
        painter = displayedPainter,
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale
    )
}
