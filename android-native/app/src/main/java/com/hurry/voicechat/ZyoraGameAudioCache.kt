package com.hurry.voicechat

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Downloads game audio from the Khai-dev GitHub public folder once and reuses
 * the app-private cached file on subsequent game launches. No Render endpoint.
 */
internal suspend fun cacheZyoraGameAudio(context: Context, githubUrl: String): File? =
    withContext(Dispatchers.IO) {
        runCatching {
            val name = githubUrl.substringAfterLast('/').substringBefore('?')
            require(name.isNotBlank())
            val dir = File(context.cacheDir, "zyora_game_audio").apply { mkdirs() }
            val target = File(dir, name)
            if (target.exists() && target.length() > 0L) return@runCatching target

            val temp = File(dir, "$name.download")
            val connection = (URL(githubUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 20000
                requestMethod = "GET"
                instanceFollowRedirects = true
            }
            try {
                connection.connect()
                check(connection.responseCode in 200..299) { "GitHub audio HTTP ${connection.responseCode}" }
                connection.inputStream.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                check(temp.length() > 0L) { "Empty GitHub audio file" }
                if (target.exists()) target.delete()
                check(temp.renameTo(target)) { "Unable to cache GitHub audio" }
                target
            } finally {
                connection.disconnect()
                if (temp.exists()) temp.delete()
            }
        }.getOrNull()
    }
