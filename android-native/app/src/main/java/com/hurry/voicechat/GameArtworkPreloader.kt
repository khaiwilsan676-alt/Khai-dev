package com.hurry.voicechat

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.CachePolicy

/**
 * Warm the Coil memory/disk cache for the artwork needed immediately by a game.
 * Requests are asynchronous and share the app-wide ImageLoader; no Render/API
 * endpoint or app-bundled copy is introduced.
 */
internal object GameArtworkPreloader {
    fun preload(context: Context, urls: List<String>) {
        val loader = SingletonImageLoader.get(context.applicationContext)
        urls.asSequence()
            .filter { it.startsWith("https://raw.githubusercontent.com/khaiwilsan676-alt/Khai-dev/") }
            .distinct()
            .forEach { url ->
                loader.enqueue(
                    ImageRequest.Builder(context.applicationContext)
                        .data(url)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .networkCachePolicy(CachePolicy.ENABLED)
                        .build()
                )
            }
    }
}
