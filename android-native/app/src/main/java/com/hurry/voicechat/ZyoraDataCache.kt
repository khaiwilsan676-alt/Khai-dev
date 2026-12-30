package com.hurry.voicechat

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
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
    private const val MAX_METADATA_ENTRIES = 512

    private val memory = object : LinkedHashMap<String, Entry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val generations = ConcurrentHashMap<String, AtomicLong>()
    private val databaseMutex = Mutex()
    private val invalidatedKeys = ConcurrentHashMap.newKeySet<String>()
    private val invalidatedPrefixes = ConcurrentHashMap.newKeySet<String>()

    // Reuse one SQLiteOpenHelper for API snapshots instead of constructing a new
    // helper on every screen read/write. All disk operations below run on IO.
    @Volatile private var snapshotDatabase: NativeIndexDatabase? = null

    private fun database(context: Context): NativeIndexDatabase =
        snapshotDatabase ?: synchronized(this) {
            snapshotDatabase ?: NativeIndexDatabase(context.applicationContext).also {
                snapshotDatabase = it
            }
        }

    suspend fun getJson(
        context: Context,
        key: String,
        maxAgeMs: Long,
        forceRefresh: Boolean = false,
        fetch: suspend () -> JSONObject?
    ): JSONObject? {
        if (key.isBlank()) return null
        val dbKey = DB_PREFIX + key
        val now = System.currentTimeMillis()
        var cached = synchronized(memory) { memory[key] }

        val persistenceInvalidated = key in invalidatedKeys ||
            invalidatedPrefixes.any { key.startsWith(it) }
        if (cached == null && !persistenceInvalidated) {
            val persisted = withContext(Dispatchers.IO) {
                databaseMutex.withLock {
                    runCatching { database(context).loadProfile(dbKey) }.getOrNull()
                }
            }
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
                    withContext(Dispatchers.IO) {
                        databaseMutex.withLock {
                            runCatching {
                                // Re-check under the SQLite write lock. A mutation may
                                // invalidate this key after the in-memory generation check
                                // above but before this disk write gets the lock.
                                // Never let that older GET overwrite the newer persisted state.
                                val stillCurrent = generations[key]?.get() == generation &&
                                    key !in invalidatedKeys &&
                                    invalidatedPrefixes.none { key.startsWith(it) }
                                if (stillCurrent) {
                                    val stored = JSONObject()
                                        .put("_zyoraCacheSavedAt", savedAt)
                                        .put("_zyoraCachePayload", fresh)
                                    database(context).saveProfileIfChanged(dbKey, stored)
                                }
                            }
                        }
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
        pruneMetadataIfNeeded()
        return result
    }

    /**
     * Generations are only needed while a key is active or cached. Bound this
     * bookkeeping independently from the LRU payload cache so browsing many
     * one-off profile/search IDs cannot grow process memory forever.
     * Active keys are never pruned, preserving mutation-vs-refresh protection.
     */
    private fun pruneMetadataIfNeeded() {
        if (generations.size <= MAX_METADATA_ENTRIES) return
        val cachedKeys = synchronized(memory) { memory.keys.toHashSet() }
        generations.keys.toList().forEach { candidate ->
            if (generations.size <= MAX_METADATA_ENTRIES) return
            if (candidate !in cachedKeys && !locks.containsKey(candidate)) {
                generations.remove(candidate)
            }
        }
    }

    fun invalidate(key: String, context: Context? = null) {
        generations.computeIfAbsent(key) { AtomicLong(0L) }.incrementAndGet()
        synchronized(memory) { memory.remove(key) }
        pruneMetadataIfNeeded()
        if (context != null) {
            // Mark persistence invalid before scheduling disk cleanup. A concurrent
            // read must not resurrect the pre-mutation SQLite snapshot.
            invalidatedKeys.add(key)
            CoroutineScope(Dispatchers.IO).launch {
                databaseMutex.withLock {
                    runCatching { database(context).deleteProfile(DB_PREFIX + key) }
                }
                invalidatedKeys.remove(key)
            }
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
        pruneMetadataIfNeeded()
        if (context != null) {
            invalidatedPrefixes.add(prefix)
            CoroutineScope(Dispatchers.IO).launch {
                databaseMutex.withLock {
                    runCatching { database(context).deleteProfilesWithPrefix(DB_PREFIX + prefix) }
                }
                invalidatedPrefixes.remove(prefix)
            }
        }
    }
}

internal fun appContext(): Context = ZyoraApplication.appContext
