package com.hurry.voicechat

import com.google.firebase.auth.FirebaseAuth
import io.socket.client.IO
import io.socket.client.Ack
import io.socket.client.Socket
import org.json.JSONObject
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Single source of truth for the native Android Socket.IO server URL.
 * Keep Socket.IO namespaces (for example /game) as suffixes at call sites.
 */
object SocketIOConfig {
    const val BASE_URL = "https://zyora-group-voice-chat.onrender.com"
    const val GAME_URL = "${BASE_URL}/game"

    suspend fun getFirebaseIdToken(): String? {
        val user = FirebaseAuth.getInstance().currentUser ?: return null
        return runCatching {
            suspendCancellableCoroutine<String?> { continuation ->
                user.getIdToken(false)
                    .addOnSuccessListener { result ->
                        if (continuation.isActive) continuation.resume(result.token)
                    }
                    .addOnFailureListener { error ->
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    suspend fun requestGameWallet(socket: Socket?, event: String, payload: JSONObject): JSONObject {
        val active = socket ?: error("Game connection unavailable")
        return withTimeout(15000L) {
            suspendCancellableCoroutine { continuation ->
                val ack = Ack { args ->
                    if (!continuation.isActive) return@Ack
                    val result = args.firstOrNull() as? JSONObject
                    if (result == null) continuation.resumeWithException(IllegalStateException("Invalid game wallet response"))
                    else if (!result.optBoolean("success")) continuation.resumeWithException(IllegalStateException(result.optString("error", "Game wallet request failed")))
                    else continuation.resume(result)
                }
                active.emit(event, payload, ack)
            }
        }
    }

    // Reference-counted Socket.IO leases. Screens sharing a profile reuse one
    // physical namespace socket; disposing one screen cannot disconnect others.
    private data class SharedSocketEntry(val socket: Socket, var leases: Int)
    private val sharedSocketLock = Any()
    private val sharedSockets = mutableMapOf<String, SharedSocketEntry>()

    fun acquireSharedSocket(profile: String, options: IO.Options): Socket =
        synchronized(sharedSocketLock) {
            val existing = sharedSockets[profile]
            if (existing != null) {
                existing.leases += 1
                existing.socket
            } else {
                // Force WebSocket transport for every shared app socket.
                // Socket.IO's default transport starts with HTTP long-polling,
                // which creates recurring HTTP requests when a screen is idle.
                val socketOptions = options.apply {
                    forceNew = true
                    transports = arrayOf("websocket")
                }
                val socket = IO.socket(BASE_URL, socketOptions)
                sharedSockets[profile] = SharedSocketEntry(socket, 1)
                socket
            }
        }

    fun releaseSharedSocket(profile: String, socket: Socket) {
        val shouldClose = synchronized(sharedSocketLock) {
            val entry = sharedSockets[profile]
            if (entry == null || entry.socket !== socket) false
            else {
                entry.leases -= 1
                if (entry.leases <= 0) {
                    sharedSockets.remove(profile)
                    true
                } else false
            }
        }
        if (shouldClose) runCatching { socket.disconnect(); socket.close() }
    }

    // Reuse one authenticated WebSocket for all read snapshots and commands.
    // Previously every page request opened a fresh TLS/WebSocket connection;
    // after reinstall, many pages doing this sequentially caused long startup delays.
    private val authenticatedRequestSocketMutex = Mutex()
    @Volatile private var authenticatedRequestSocket: Socket? = null
    @Volatile private var authenticatedRequestToken: String = ""

    // A persistent authenticated socket must never survive logout/account switch.
    @Volatile private var authenticatedSocketGeneration: Long = 0L

    private val authenticatedSocketAuthListener = FirebaseAuth.AuthStateListener { auth ->
        if (auth.currentUser == null) resetAuthenticatedSession()
    }

    init {
        FirebaseAuth.getInstance().addAuthStateListener(authenticatedSocketAuthListener)
    }

    /**
     * Synchronously invalidates the previous account's reusable command socket.
     * Called before Firebase sign-out so a rapid next login cannot inherit a
     * socket that is already closing or still carries the previous user's token.
     */
    fun resetAuthenticatedSession() {
        // Invalidate in-flight connection attempts as well as the currently cached
        // socket. A login immediately after logout must never inherit that socket.
        authenticatedSocketGeneration += 1L
        val stale = authenticatedRequestSocket
        authenticatedRequestSocket = null
        authenticatedRequestToken = ""
        runCatching { stale?.off(); stale?.disconnect(); stale?.close() }
    }

    private suspend fun sharedAuthenticatedRequestSocket(token: String): Socket =
        authenticatedRequestSocketMutex.withLock {
            val sessionGeneration = authenticatedSocketGeneration
            var active = authenticatedRequestSocket
            // Logout/auth-state changes clear the cached reference before closing it.
            // A token mismatch also requires a fresh Manager for the new account.
            if (active != null && authenticatedRequestToken != token) {
                if (authenticatedRequestSocket === active) {
                    authenticatedRequestSocket = null
                    authenticatedRequestToken = ""
                }
                runCatching { active.off(); active.disconnect(); active.close() }
                active = null
            }
            if (active == null || authenticatedRequestToken != token) {
                runCatching { active?.disconnect(); active?.close() }
                active = IO.socket(BASE_URL, IO.Options().apply {
                    forceNew = true
                    transports = arrayOf("websocket")
                    reconnection = true
                    reconnectionAttempts = Int.MAX_VALUE
                    reconnectionDelay = 500
                    reconnectionDelayMax = 3000
                    timeout = 10_000
                    extraHeaders = mapOf("Authorization" to listOf("Bearer $token"))
                })
                authenticatedRequestSocket = active
                authenticatedRequestToken = token
                // New users: warm room catalogue + daily leaderboard immediately so
                // Home/Leaderboard are not stuck on empty caches / Loading.
                runCatching {
                    val ctx = runCatching { ZyoraApplication.appContext }.getOrNull()
                    if (ctx != null) ZyoraStartupWarm.warmAfterLogin(ctx)
                }
            }
            val socket = active ?: error("Server connection unavailable")
            if (sessionGeneration != authenticatedSocketGeneration) {
                runCatching { socket.off(); socket.disconnect(); socket.close() }
                throw IllegalStateException("Authentication session changed. Please sign in again.")
            }
            if (!socket.connected()) {
                try {
                    withTimeout(12_000L) {
                        suspendCancellableCoroutine<Unit> { continuation ->
                            val connected = io.socket.emitter.Emitter.Listener {
                                if (continuation.isActive) continuation.resume(Unit)
                            }
                            val failed = io.socket.emitter.Emitter.Listener { args ->
                                if (continuation.isActive) continuation.resumeWithException(
                                    IllegalStateException(args.firstOrNull()?.toString() ?: "Server connection failed")
                                )
                            }
                            socket.once(Socket.EVENT_CONNECT, connected)
                            socket.once(Socket.EVENT_CONNECT_ERROR, failed)
                            socket.connect()
                            continuation.invokeOnCancellation {
                                socket.off(Socket.EVENT_CONNECT, connected)
                                socket.off(Socket.EVENT_CONNECT_ERROR, failed)
                            }
                        }
                    }
                } catch (error: Throwable) {
                    if (authenticatedRequestSocket === socket) {
                        authenticatedRequestSocket = null
                        authenticatedRequestToken = ""
                    }
                    runCatching { socket.disconnect(); socket.close() }
                    throw error
                }
            }
            if (sessionGeneration != authenticatedSocketGeneration ||
                authenticatedRequestSocket !== socket || authenticatedRequestToken != token) {
                runCatching { socket.off(); socket.disconnect(); socket.close() }
                throw IllegalStateException("Authentication session changed. Please sign in again.")
            }
            socket
        }

    // Reuse the authenticated command/snapshot transport for long-lived wallet events.
    // The Firebase auth listener owns its lifetime and closes it on logout.
    suspend fun acquireAuthenticatedEventSocket(): Socket? {
        val token = getFirebaseIdToken() ?: return null
        return runCatching { sharedAuthenticatedRequestSocket(token) }.getOrNull()
    }

    private suspend fun emitAuthenticatedAck(
        event: String,
        payload: JSONObject,
        successField: String,
        timeoutMs: Long
    ): JSONObject {
        val token = getFirebaseIdToken() ?: error("Please sign in again.")
        val socket = sharedAuthenticatedRequestSocket(token)
        val requestPayload = JSONObject(payload.toString()).put("token", token)
        return withTimeout(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                socket.emit(event, requestPayload, Ack { args ->
                    if (!continuation.isActive) return@Ack
                    val response = args.firstOrNull() as? JSONObject
                    if (response == null || !response.optBoolean(successField)) {
                        continuation.resumeWithException(
                            IllegalStateException(
                                response?.optString("error")?.ifBlank { null }
                                    ?: "Server request failed"
                            )
                        )
                    } else continuation.resume(response)
                })
                continuation.invokeOnCancellation {
                    // Do not close the shared connection; other pages may be using it.
                }
            }
        }
    }

    /**
     * Read-only application snapshots use the shared authenticated WebSocket.
     * No HTTP fallback or polling loop is introduced.
     */
    suspend fun requestAuthenticatedSnapshot(event: String, payload: JSONObject): JSONObject =
        emitAuthenticatedAck(event, payload, "ok", 15_000L)

    /** Authenticated one-shot command over the same shared WebSocket. */
    suspend fun requestAuthenticatedCommand(event: String, payload: JSONObject): JSONObject =
        emitAuthenticatedAck(event, payload, "success", 20_000L)

    // Social follow reads and mutations use the exact same authenticated core
    // socket as snapshots/commands. The mutex serializes follow mutations only;
    // it does not create another Socket.IO Manager or TLS/WebSocket connection.
    private val socialFollowCommandMutex = Mutex()

    suspend fun requestSocialFollowCommand(event: String, payload: JSONObject): JSONObject =
        socialFollowCommandMutex.withLock {
            val token = getFirebaseIdToken() ?: error("Please sign in again.")
            val commandSocket = sharedAuthenticatedRequestSocket(token)
            val command = JSONObject(payload.toString()).put("token", token)
            withTimeout(12_000L) {
                suspendCancellableCoroutine { continuation ->
                    commandSocket.emit(event, command, Ack { args ->
                        if (!continuation.isActive) return@Ack
                        val response = args.firstOrNull() as? JSONObject
                        if (response == null || !response.optBoolean("success")) {
                            continuation.resumeWithException(
                                IllegalStateException(
                                    response?.optString("error")?.ifBlank { null }
                                        ?: "Follow update failed"
                                )
                            )
                        } else continuation.resume(response)
                    })
                }
            }
        }

    suspend fun createAuthenticatedSocket(): Socket? {
        val token = getFirebaseIdToken() ?: return null
        // Warm room catalogue + daily leaderboard as soon as auth transport is up
        // so new users are not stuck on empty caches / Loading screens.
        runCatching {
            val ctx = runCatching { ZyoraApplication.appContext }.getOrNull()
            if (ctx != null) ZyoraStartupWarm.warmAfterLogin(ctx)
        }
        return runCatching {
            IO.socket(BASE_URL, IO.Options().apply {
                forceNew = true
                transports = arrayOf("websocket")
                reconnection = true
                reconnectionAttempts = Int.MAX_VALUE
                reconnectionDelay = 1000
                reconnectionDelayMax = 5000
                timeout = 12000
                extraHeaders = mapOf("Authorization" to listOf("Bearer $token"))
            }).also { it.connect() }
        }.getOrNull()
    }

    suspend fun createAuthenticatedGameSocket(): Socket? {
        val token = getFirebaseIdToken() ?: return null

        return runCatching {
            IO.socket(GAME_URL, IO.Options().apply {
                forceNew = true
                transports = arrayOf("websocket")
                reconnection = true
                reconnectionAttempts = Int.MAX_VALUE
                reconnectionDelay = 1000
                reconnectionDelayMax = 5000
                extraHeaders = mapOf("Authorization" to listOf("Bearer $token"))
            })
        }.getOrNull()
    }
}
