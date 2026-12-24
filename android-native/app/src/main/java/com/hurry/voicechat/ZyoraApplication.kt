package com.hurry.voicechat

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.network.DeDupeConcurrentRequestStrategy
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.SingletonImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import okio.Path.Companion.toPath

/**
 * Shared image loader for the native app.
 *
 * Keep one loader across navigation so avatars and artwork are reused instead of
 * repeatedly downloaded and decoded. Cache budgets are smaller on Android devices
 * that identify themselves as low-RAM, which reduces memory pressure and OOM risk
 * on older phones without disabling image caching.
 */
class ZyoraApplication : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        appContext = applicationContext
    }

    companion object {
        @Volatile
        internal lateinit var appContext: Context
            private set
    }
    @OptIn(ExperimentalCoilApi::class)
    override fun newImageLoader(context: PlatformContext): ImageLoader {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRamDevice = activityManager?.isLowRamDevice == true
        val memoryCacheFraction = if (lowRamDevice) 0.10 else 0.16
        val diskCacheBytes = if (lowRamDevice) {
            128L * 1024L * 1024L
        } else {
            384L * 1024L * 1024L
        }

        return ImageLoader.Builder(context)
            // Multiple UI surfaces often request the same avatar at the same time.
            // Coalesce those in-flight requests by diskCacheKey so one DP is downloaded
            // once and all waiting composables reuse the cached result.
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        concurrentRequestStrategy = { DeDupeConcurrentRequestStrategy() }
                    )
                )
            }
            .memoryCachePolicy(CachePolicy.ENABLED)
            .diskCachePolicy(CachePolicy.ENABLED)
            // Keep HTTP response caching enabled too. Disabling this bypasses the
            // network cache and can cause remote profile images to be fetched again
            // whenever a screen is recreated or the user returns to the profile.
            .networkCachePolicy(CachePolicy.ENABLED)
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, memoryCacheFraction)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(filesDir.resolve("zyora_image_cache").absolutePath.toPath())
                    .maxSizeBytes(diskCacheBytes)
                    .build()
            }
            .build()
    }
}
