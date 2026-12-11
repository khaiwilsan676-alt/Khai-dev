package com.hurry.voicechat

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Persists SVIP artwork and source videos in app-private storage.
 * The first visit downloads once; later visits use the same local file.
 * SVIP video chroma-key remains applied by the existing OpenGL renderer.
 */
@Composable
fun rememberSvipCachedMedia(url: String, cacheName: String): String {
    val context = LocalContext.current
    var localPath by remember(url, cacheName) { mutableStateOf<String?>(null) }

    LaunchedEffect(url, cacheName) {
        localPath = withContext(Dispatchers.IO) {
            runCatching { cacheSvipMedia(context.applicationContext, url, cacheName).absolutePath }.getOrNull()
        }
    }

    return localPath ?: url
}

private fun cacheSvipMedia(context: Context, url: String, cacheName: String): File {
    val directory = File(context.filesDir, "svip_media").apply { mkdirs() }
    val target = File(directory, cacheName)
    if (target.isFile && target.length() > 0L) return target

    val temporary = File(directory, "$cacheName.download")
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 20000
        readTimeout = 30000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "Zyora-Android")
    }
    try {
        connection.connect()
        if (connection.responseCode !in 200..299) error("Media download failed: ${connection.responseCode}")
        connection.inputStream.use { input ->
            temporary.outputStream().buffered().use { output -> input.copyTo(output) }
        }
        if (!temporary.isFile || temporary.length() <= 0L) error("Downloaded media is empty")
        if (target.exists()) target.delete()
        if (!temporary.renameTo(target)) {
            temporary.copyTo(target, overwrite = true)
            temporary.delete()
        }
        return target
    } finally {
        connection.disconnect()
        if (temporary.exists()) temporary.delete()
    }
}
