package com.hurry.voicechat

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.IRtcEngineEventHandler.AudioVolumeInfo
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.socket.client.Ack
import io.socket.client.Socket
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicInteger

/**
 * Agora transports room microphone audio. Socket.IO is used only to request a
 * short-lived, seat-authorized RTC token; the audio itself never traverses it.
 *
 * Keep one Agora engine for the complete room session. Seat/mute changes update
 * the channel role with a fresh server-authorized token instead of destroying
 * and recreating the engine, which caused avoidable audio gaps for every seat
 * state transition. The socket connect listener also covers rooms whose socket
 * connects after this composable first enters composition.
 */
@Composable
fun AgoraRoomVoice(
    context: Context,
    roomId: String,
    roomSocket: Socket?,
    canPublish: Boolean,
    onSpeakingChanged: (Boolean) -> Unit = {}
) {
    val latestCanPublish = rememberUpdatedState(canPublish)
    val latestSpeakingChanged = rememberUpdatedState(onSpeakingChanged)
    var refreshAgoraRole by remember(context, roomId, roomSocket) {
        mutableStateOf<(() -> Unit)?>(null)
    }

    // Seat occupancy and mute state can change while the room remains open.
    // Sync the role on those changes without restarting the Agora engine.
    LaunchedEffect(canPublish, roomSocket, roomId) {
        refreshAgoraRole?.invoke()
    }

    DisposableEffect(context, roomId, roomSocket) {
        if (roomSocket == null || roomId.isBlank()) {
            latestSpeakingChanged.value(false)
            return@DisposableEffect onDispose { }
        }

        val alive = AtomicBoolean(true)
        val tokenRequestPending = AtomicBoolean(false)
        val retryAttempts = AtomicInteger(0)
        val retryHandler = Handler(Looper.getMainLooper())
        val engine = AtomicReference<RtcEngine?>(null)
        val channelJoined = AtomicBoolean(false)
        val joinedAsPublisher = AtomicReference<Boolean?>(null)
        lateinit var requestTokenAndSync: () -> Unit
        fun scheduleTokenRetry() {
            if (!alive.get() || !roomSocket.connected()) return
            val attempt = retryAttempts.incrementAndGet()
            if (attempt > 8) return
            val delayMs = (500L shl (attempt - 1).coerceAtMost(3)).coerceAtMost(4000L)
            retryHandler.postDelayed({ requestTokenAndSync() }, delayMs)
        }

        val eventHandler = object : IRtcEngineEventHandler() {
            override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                channelJoined.set(true)
                latestSpeakingChanged.value(false)
            }

            override fun onLeaveChannel(stats: IRtcEngineEventHandler.RtcStats?) {
                channelJoined.set(false)
                latestSpeakingChanged.value(false)
            }

            override fun onAudioVolumeIndication(
                speakers: Array<out AudioVolumeInfo>?,
                totalVolume: Int
            ) {
                val localVolume = speakers?.firstOrNull { it.uid == 0 }?.volume ?: 0
                val speaking = latestCanPublish.value && localVolume > 5
                latestSpeakingChanged.value(speaking)
                if (roomSocket.connected()) {
                    roomSocket.emit(
                        "room_voice_activity",
                        JSONObject().put("roomId", roomId).put("speaking", speaking)
                    )
                }
            }

            override fun onConnectionLost() {
                latestSpeakingChanged.value(false)
            }

            override fun onRequestToken() {
                requestTokenAndSync()
            }

            override fun onTokenPrivilegeWillExpire(token: String?) {
                requestTokenAndSync()
            }

            override fun onError(err: Int) {
                latestSpeakingChanged.value(false)
            }
        }

        requestTokenAndSync = request@{
            if (!alive.get() || !roomSocket.connected() ||
                !tokenRequestPending.compareAndSet(false, true)
            ) {
                return@request
            }
            roomSocket.emit(
                "room_agora_token",
                JSONObject().put("roomId", roomId),
                Ack { args ->
                    try {
                        if (!alive.get()) return@Ack
                        val payload = args.firstOrNull() as? JSONObject
                        if (payload == null || !payload.optBoolean("ok")) {
                            scheduleTokenRetry()
                            return@Ack
                        }
                        retryAttempts.set(0)
                        val appId = payload.optString("appId")
                        val channel = payload.optString("channelName")
                        val token = payload.optString("token")
                        val uid = payload.optInt("uid")
                        val serverCanPublish = payload.optBoolean("canPublish")
                        if (appId.isBlank() || channel.isBlank() || token.isBlank() || uid <= 0) {
                            scheduleTokenRetry()
                            return@Ack
                        }

                        val shouldPublish = serverCanPublish && latestCanPublish.value
                        val previousRole = joinedAsPublisher.get()
                        val roleChanged = previousRole != null && previousRole != shouldPublish
                        var activeEngine = engine.get()

                        if (activeEngine == null) {
                            val config = RtcEngineConfig().apply {
                                mContext = context.applicationContext
                                mAppId = appId
                                mEventHandler = eventHandler
                            }
                            activeEngine = RtcEngine.create(config)
                            engine.set(activeEngine)
                            activeEngine.enableAudio()
                            activeEngine.enableAudioVolumeIndication(200, 3, true)
                            activeEngine.setAudioProfile(
                                Constants.AUDIO_PROFILE_SPEECH_STANDARD,
                                Constants.AUDIO_SCENARIO_CHATROOM
                            )
                        }

                        val options = ChannelMediaOptions().apply {
                            channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
                            clientRoleType = if (shouldPublish) {
                                Constants.CLIENT_ROLE_BROADCASTER
                            } else {
                                Constants.CLIENT_ROLE_AUDIENCE
                            }
                            publishMicrophoneTrack = shouldPublish
                            autoSubscribeAudio = true
                            autoSubscribeVideo = false
                        }

                        if (!channelJoined.get() || previousRole == null) {
                            val result = activeEngine.joinChannel(token, channel, uid, options)
                            if (result == 0) {
                                channelJoined.set(true)
                                joinedAsPublisher.set(shouldPublish)
                            } else {
                                latestSpeakingChanged.value(false)
                                scheduleTokenRetry()
                            }
                        } else {
                            // Keep the existing RTC channel and remote subscriptions alive.
                            // A fresh server token plus a role/media-options update avoids
                            // a leave/join audio gap whenever a user takes or leaves a seat.
                            activeEngine.renewToken(token)
                            if (roleChanged) {
                                val roleResult = activeEngine.setClientRole(
                                    if (shouldPublish) Constants.CLIENT_ROLE_BROADCASTER
                                    else Constants.CLIENT_ROLE_AUDIENCE
                                )
                                val optionsResult = activeEngine.updateChannelMediaOptions(options)
                                if (roleResult == 0 && optionsResult == 0) {
                                    joinedAsPublisher.set(shouldPublish)
                                } else {
                                    latestSpeakingChanged.value(false)
                                }
                            }
                        }
                    } catch (_: Throwable) {
                        latestSpeakingChanged.value(false)
                        scheduleTokenRetry()
                        if (engine.get() == null) {
                            runCatching { RtcEngine.destroy() }
                        }
                    } finally {
                        tokenRequestPending.set(false)
                    }
                }
            )
        }

        val connectListener = io.socket.emitter.Emitter.Listener {
            requestTokenAndSync()
        }
        val disconnectListener = io.socket.emitter.Emitter.Listener {
            tokenRequestPending.set(false)
            retryHandler.removeCallbacksAndMessages(null)
        }
        roomSocket.on(Socket.EVENT_CONNECT, connectListener)
        roomSocket.on(Socket.EVENT_DISCONNECT, disconnectListener)
        refreshAgoraRole = { requestTokenAndSync() }

        // Do not abandon Agora setup if the room socket is still connecting.
        // Its connect listener above will request the token as soon as it is ready.
        if (roomSocket.connected()) requestTokenAndSync()

        onDispose {
            alive.set(false)
            refreshAgoraRole = null
            roomSocket.off(Socket.EVENT_CONNECT, connectListener)
            roomSocket.off(Socket.EVENT_DISCONNECT, disconnectListener)
            retryHandler.removeCallbacksAndMessages(null)
            latestSpeakingChanged.value(false)
            if (channelJoined.get()) runCatching { engine.get()?.leaveChannel() }
            engine.getAndSet(null)
            channelJoined.set(false)
            joinedAsPublisher.set(null)
            runCatching { RtcEngine.destroy() }
        }
    }
}
