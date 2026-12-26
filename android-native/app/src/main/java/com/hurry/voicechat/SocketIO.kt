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

    /**
     * Request a one-shot authenticated live snapshot over Socket.IO. This is for
     * read-only application snapshots that the server exposes as acknowledged
     * events; it deliberately does not create an HTTP fallback or polling loop.
     */
    suspend fun requestAuthenticatedSnapshot(event: String, payload: JSONObject): JSONObject {
        val token = getFirebaseIdToken() ?: error("Please sign in again.")
        val socket = IO.socket(BASE_URL, IO.Options().apply {
            transports = arrayOf("websocket")
            reconnection = false
            timeout = 12_000
            extraHeaders = mapOf("Authorization" to listOf("Bearer $token"))
        })
        try {
            return withTimeout(15_000L) {
                suspendCancellableCoroutine { continuation ->
                    val connectListener = io.socket.emitter.Emitter.Listener {
                        socket.emit(event, payload, Ack { args ->
                            if (!continuation.isActive) return@Ack
                            val response = args.firstOrNull() as? JSONObject
                            if (response == null || !response.optBoolean("ok")) {
                                continuation.resumeWithException(
                                    IllegalStateException(response?.optString("error")?.ifBlank { null } ?: "Snapshot request failed")
                                )
                            } else {
                                continuation.resume(response)
                            }
                        })
                    }
                    socket.once(Socket.EVENT_CONNECT, connectListener)
                    socket.connect()
                    continuation.invokeOnCancellation {
                        socket.off(Socket.EVENT_CONNECT, connectListener)
                        socket.disconnect()
                        socket.close()
                    }
                }
            }
        } finally {
            socket.disconnect()
            socket.close()
        }
    }


    /** Authenticated one-shot command over WebSocket; never falls back to HTTP. */
    suspend fun requestAuthenticatedCommand(event: String, payload: JSONObject): JSONObject {
        val token = getFirebaseIdToken() ?: error("Please sign in again.")
        val socket = IO.socket(BASE_URL, IO.Options().apply {
            transports = arrayOf("websocket")
            reconnection = false
            timeout = 12_000
            extraHeaders = mapOf("Authorization" to listOf("Bearer $token"))
        })
        try {
            return withTimeout(20_000L) {
                suspendCancellableCoroutine { continuation ->
                    val connectListener = io.socket.emitter.Emitter.Listener {
                        val command = JSONObject(payload.toString()).put("token", token)
                        socket.emit(event, command, Ack { args ->
                            if (!continuation.isActive) return@Ack
                            val response = args.firstOrNull() as? JSONObject
                            if (response == null || !response.optBoolean("success")) {
                                continuation.resumeWithException(
                                    IllegalStateException(response?.optString("error")?.ifBlank { null }
                                        ?: "Socket command failed")
                                )
                            } else continuation.resume(response)
                        })
                    }
                    socket.once(Socket.EVENT_CONNECT, connectListener)
                    socket.connect()
                    continuation.invokeOnCancellation {
                        socket.off(Socket.EVENT_CONNECT, connectListener)
                        socket.disconnect()
                        socket.close()
                    }
                }
            }
        } finally {
            socket.disconnect()
            socket.close()
        }
    }

    // Reuse one authenticated WebSocket for social follow reads and mutations.
    // Creating a fresh TLS/WebSocket connection for every tap adds avoidable latency.
    private val socialFollowCommandMutex = Mutex()
    @Volatile private var socialFollowCommandSocket: Socket? = null
    @Volatile private var socialFollowCommandToken: String = ""

    suspend fun requestSocialFollowCommand(event: String, payload: JSONObject): JSONObject =
        socialFollowCommandMutex.withLock {
            val token = getFirebaseIdToken() ?: error("Please sign in again.")
            var active = socialFollowCommandSocket
            if (active == null || !active.connected() || socialFollowCommandToken != token) {
                runCatching { active?.disconnect(); active?.close() }
                active = IO.socket(BASE_URL, IO.Options().apply {
                    transports = arrayOf("websocket")
                    reconnection = true
                    reconnectionAttempts = Int.MAX_VALUE
                    reconnectionDelay = 500
                    reconnectionDelayMax = 3000
                    timeout = 8000
                    extraHeaders = mapOf("Authorization" to listOf("Bearer $token"))
                })
                val connectingSocket = active ?: error("Follow connection unavailable")
                socialFollowCommandSocket = connectingSocket
                socialFollowCommandToken = token
                withTimeout(10_000L) {
                    suspendCancellableCoroutine<Unit> { continuation ->
                        val connected = io.socket.emitter.Emitter.Listener {
                            if (continuation.isActive) continuation.resume(Unit)
                        }
                        val failed = io.socket.emitter.Emitter.Listener { args ->
                            if (continuation.isActive) continuation.resumeWithException(
                                IllegalStateException(args.firstOrNull()?.toString() ?: "Follow connection failed")
                            )
                        }
                        connectingSocket.once(Socket.EVENT_CONNECT, connected)
                        connectingSocket.once(Socket.EVENT_CONNECT_ERROR, failed)
                        connectingSocket.connect()
                        continuation.invokeOnCancellation {
                            connectingSocket.off(Socket.EVENT_CONNECT, connected)
                            connectingSocket.off(Socket.EVENT_CONNECT_ERROR, failed)
                        }
                    }
                }
            }
            val commandSocket = active ?: error("Follow connection unavailable")
            withTimeout(12_000L) {
                suspendCancellableCoroutine { continuation ->
                    val command = JSONObject(payload.toString()).put("token", token)
                    commandSocket.emit(event, command, Ack { args ->
                        if (!continuation.isActive) return@Ack
                        val response = args.firstOrNull() as? JSONObject
                        if (response == null || !response.optBoolean("success")) {
                            continuation.resumeWithException(IllegalStateException(
                                response?.optString("error")?.ifBlank { null } ?: "Follow update failed"
                            ))
                        } else continuation.resume(response)
                    })
                }
            }
        }

    suspend fun createAuthenticatedSocket(): Socket? {
        val token = getFirebaseIdToken() ?: return null
        return runCatching {
            IO.socket(BASE_URL, IO.Options().apply {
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
