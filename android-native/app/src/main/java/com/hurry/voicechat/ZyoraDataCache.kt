package com.hurry.voicechat

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Cache-first coordinator for read-only API snapshots.
 *
 * - Reuses fresh data across screen recreation and tab navigation.
 * - Coalesces concurrent refreshes for the same key.
 * - Persists snapshots in the existing local SQLite profile_cache table.
 * - Returns stale data if refresh fails, while never caching mutations.
 *
 * Callers must use account/identity-scoped keys for private data and must not
 * put one-time or financial mutation responses through this cache.
 */
internal object ZyoraDataCache {
    private data class Entry(val payload: String, val savedAt: Long)

    private const val DB_PREFIX = "zyora_api_snapshot:"
    private const val MAX_MEMORY_ENTRIES = 128

    private val memory = object : LinkedHashMap<String, Entry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val refreshScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshJobs = ConcurrentHashMap<String, Job>()
    private val generations = ConcurrentHashMap<String, AtomicLong>()

    suspend fun getJson(
        context: Context,
        key: String,
        maxAgeMs: Long,
        forceRefresh: Boolean = false,
        staleWhileRevalidate: Boolean = false,
        fetch: suspend () -> JSONObject?
    ): JSONObject? {
        if (key.isBlank()) return null
        val dbKey = DB_PREFIX + key
        val now = System.currentTimeMillis()
        var cached = synchronized(memory) { memory[key] }

        if (cached == null) {
            val persisted = runCatching {
                NativeIndexDatabase(context.applicationContext).loadProfile(dbKey)
            }.getOrNull()
            if (persisted != null) {
                val savedAt = persisted.optLong("_zyoraCacheSavedAt", 0L)
                val payload = persisted.optJSONObject("_zyoraCachePayload")
                if (payload != null && savedAt > 0L) {
                    cached = Entry(payload.toString(), savedAt)
                    synchronized(memory) { memory[key] = cached!! }
                }
            }
        }

        val age = cached?.let { now - it.savedAt } ?: Long.MAX_VALUE
        if (!forceRefresh && cached != null && age in 0..maxAgeMs) {
            return runCatching { JSONObject(cached!!.payload) }.getOrNull()
        }

        // Show an existing snapshot immediately even after its freshness window.
        // Refresh once in the background; never make a screen wait on Render just
        // because a local snapshot is a few seconds old.
        if (!forceRefresh && staleWhileRevalidate && cached != null && age > maxAgeMs) {
            val refreshJob = refreshJobs.computeIfAbsent(key) {
                refreshScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        getJson(
                            context = context.applicationContext,
                            key = key,
                            maxAgeMs = maxAgeMs,
                            forceRefresh = true,
                            staleWhileRevalidate = false,
                            fetch = fetch
                        )
                    } finally {
                        refreshJobs.remove(key)
                    }
                }
            }
            refreshJob.start()
            return runCatching { JSONObject(cached!!.payload) }.getOrNull()
        }

        val mutex = locks.computeIfAbsent(key) { Mutex() }
        val result = mutex.withLock {
            val latest = synchronized(memory) { memory[key] }
            val latestAge = latest?.let { System.currentTimeMillis() - it.savedAt } ?: Long.MAX_VALUE
            if (!forceRefresh && latest != null && latestAge in 0..maxAgeMs) {
                return@withLock runCatching { JSONObject(latest.payload) }.getOrNull()
            }

            val generation = generations.computeIfAbsent(key) { AtomicLong(0L) }.get()
            val fresh = runCatching { fetch() }.getOrNull()
            if (fresh != null) {
                val payload = fresh.toString()
                val savedAt = System.currentTimeMillis()
                // Do not let a GET that started before a successful mutation repopulate
                // the cache with an older snapshot after that mutation invalidated it.
                if (generations[key]?.get() == generation) {
                    synchronized(memory) { memory[key] = Entry(payload, savedAt) }
                    runCatching {
                        val stored = JSONObject()
                            .put("_zyoraCacheSavedAt", savedAt)
                            .put("_zyoraCachePayload", fresh)
                        NativeIndexDatabase(context.applicationContext).saveProfileIfChanged(dbKey, stored)
                    }
                }
                return@withLock runCatching { JSONObject(payload) }.getOrNull()
            }

            // Stale-while-revalidate fallback: never blank a screen just because
            // the network is temporarily unavailable.
            latest?.let { runCatching { JSONObject(it.payload) }.getOrNull() }
                ?: cached?.let { runCatching { JSONObject(it.payload) }.getOrNull() }
        }
        if (!mutex.isLocked) locks.remove(key, mutex)
        return result
    }

    fun invalidate(key: String, context: Context? = null) {
        generations.computeIfAbsent(key) { AtomicLong(0L) }.incrementAndGet()
        synchronized(memory) { memory.remove(key) }
        if (context != null) runCatching {
            NativeIndexDatabase(context.applicationContext).deleteProfile(DB_PREFIX + key)
        }
    }

    fun invalidatePrefix(prefix: String, context: Context? = null) {
        val knownKeys = locks.keys + synchronized(memory) { memory.keys.toList() }
        knownKeys.filter { it.startsWith(prefix) }.distinct().forEach { key ->
            generations.computeIfAbsent(key) { AtomicLong(0L) }.incrementAndGet()
        }
        synchronized(memory) {
            val keys = memory.keys.filter { it.startsWith(prefix) }
            keys.forEach(memory::remove)
        }
        if (context != null) runCatching {
            NativeIndexDatabase(context.applicationContext).deleteProfilesWithPrefix(DB_PREFIX + prefix)
        }
    }
}

internal fun appContext(): Context = ZyoraApplication.appContext
