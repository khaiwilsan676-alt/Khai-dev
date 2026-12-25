package com.hurry.voicechat

import com.google.firebase.auth.FirebaseAuth
import io.socket.client.IO
import io.socket.client.Socket
import io.socket.client.Ack
import io.socket.emitter.Emitter
import kotlinx.coroutines.withTimeout
import io.socket.client.Ack
import org.json.JSONObject
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.json.JSONObject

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

    /** One-shot acknowledged request on the default Socket.IO namespace. */
    suspend fun requestDefaultSocket(event: String, payload: JSONObject, timeoutMs: Long = 12000L): JSONObject {
        require(event.isNotBlank()) { "Socket event is required" }
        return withTimeout(timeoutMs) {
            suspendCancellableCoroutine { continuation ->
                val socket = try {
                    IO.socket(BASE_URL, IO.Options().apply {
                        transports = arrayOf("websocket")
                        reconnection = false
                        timeout = timeoutMs
                    })
                } catch (error: Throwable) {
                    continuation.resumeWithException(error)
                    return@suspendCancellableCoroutine
                }
                var closed = false
                lateinit var connectListener: Emitter.Listener
                lateinit var connectErrorListener: Emitter.Listener
                val closeSocket = {
                    if (!closed) {
                        closed = true
                        socket.off(Socket.EVENT_CONNECT, connectListener)
                        socket.off(Socket.EVENT_CONNECT_ERROR, connectErrorListener)
                        socket.disconnect()
                        socket.close()
                    }
                }
                connectErrorListener = Emitter.Listener { args ->
                    if (continuation.isActive) {
                        closeSocket()
                        continuation.resumeWithException(IllegalStateException(
                            args.firstOrNull()?.toString()?.takeIf { it.isNotBlank() } ?: "Socket connection failed"
                        ))
                    }
                }
                connectListener = Emitter.Listener {
                    socket.emit(event, payload, Ack { args ->
                        if (!continuation.isActive) return@Ack
                        val result = args.firstOrNull() as? JSONObject
                        closeSocket()
                        if (result == null) continuation.resumeWithException(IllegalStateException("Invalid Socket.IO acknowledgement for $event"))
                        else continuation.resume(result)
                    })
                }
                socket.on(Socket.EVENT_CONNECT, connectListener)
                socket.on(Socket.EVENT_CONNECT_ERROR, connectErrorListener)
                continuation.invokeOnCancellation { closeSocket() }
                socket.connect()
            }
        }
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
