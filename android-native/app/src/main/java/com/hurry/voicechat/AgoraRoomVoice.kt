package com.hurry.voicechat

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.IRtcEngineEventHandler.AudioVolumeInfo
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.socket.client.Ack
import io.socket.client.Socket
import org.json.JSONObject

/**
 * Agora transports room microphone audio. Socket.IO is used only to request a
 * short-lived, seat-authorized RTC token; the audio itself never traverses it.
 */
@Composable
fun AgoraRoomVoice(
    context: Context,
    roomId: String,
    roomSocket: Socket?,
    canPublish: Boolean,
    onSpeakingChanged: (Boolean) -> Unit = {}
) {
    val latestSpeakingChanged = rememberUpdatedState(onSpeakingChanged)
    DisposableEffect(context, roomId, roomSocket, canPublish) {
        if (roomSocket == null || !roomSocket.connected() || roomId.isBlank()) {
            latestSpeakingChanged.value(false)
            return@DisposableEffect onDispose { }
        }

        var engine: RtcEngine? = null
        var joined = false
        var localRtcUid = 0
        val alive = java.util.concurrent.atomic.AtomicBoolean(true)
        val eventHandler = object : IRtcEngineEventHandler() {
            override fun onJoinChannelSuccess(channel: String?, uid: Int, elapsed: Int) {
                joined = true
                latestSpeakingChanged.value(false)
            }
            override fun onAudioVolumeIndication(
                speakers: Array<out AudioVolumeInfo>?,
                totalVolume: Int
            ) {
                val localVolume = speakers?.firstOrNull { it.uid == localRtcUid }?.volume ?: 0
                val speaking = canPublish && localVolume > 5
                latestSpeakingChanged.value(speaking)
                if (roomSocket.connected()) {
                    roomSocket.emit("room_voice_activity", JSONObject()
                        .put("roomId", roomId)
                        .put("speaking", speaking))
                }
            }
            override fun onConnectionLost() {
                latestSpeakingChanged.value(false)
            }
            override fun onRequestToken() {
                if (!roomSocket.connected()) return
                roomSocket.emit("room_agora_token", JSONObject().put("roomId", roomId), Ack { args ->
                    val renewed = args.firstOrNull() as? JSONObject ?: return@Ack
                    val newToken = renewed.optString("token")
                    if (renewed.optBoolean("ok") && newToken.isNotBlank()) {
                        runCatching { engine?.renewToken(newToken) }
                    }
                })
            }
            override fun onTokenPrivilegeWillExpire(token: String?) {
                onRequestToken()
            }
            override fun onError(err: Int) {
                latestSpeakingChanged.value(false)
            }
        }

        roomSocket.emit("room_agora_token", JSONObject().put("roomId", roomId), Ack { args ->
            if (!alive.get()) return@Ack
            val payload = args.firstOrNull() as? JSONObject ?: return@Ack
            if (!payload.optBoolean("ok")) return@Ack
            val appId = payload.optString("appId")
            val channel = payload.optString("channelName")
            val token = payload.optString("token")
            val uid = payload.optInt("uid")
            val serverCanPublish = payload.optBoolean("canPublish")
            localRtcUid = uid
            if (appId.isBlank() || channel.isBlank() || token.isBlank() || uid <= 0) return@Ack

            try {
                val config = RtcEngineConfig().apply {
                    mContext = context.applicationContext
                    mAppId = appId
                    mEventHandler = eventHandler
                }
                val created = RtcEngine.create(config)
                engine = created
                created.enableAudio()
                created.enableAudioVolumeIndication(200, 3, true)
                created.setAudioProfile(Constants.AUDIO_PROFILE_SPEECH_STANDARD, Constants.AUDIO_SCENARIO_CHATROOM)
                val options = ChannelMediaOptions().apply {
                    channelProfile = Constants.CHANNEL_PROFILE_COMMUNICATION
                    clientRoleType = if (serverCanPublish && canPublish) {
                        Constants.CLIENT_ROLE_BROADCASTER
                    } else {
                        Constants.CLIENT_ROLE_AUDIENCE
                    }
                    publishMicrophoneTrack = serverCanPublish && canPublish
                    autoSubscribeAudio = true
                    autoSubscribeVideo = false
                }
                created.joinChannel(token, channel, uid, options)
            } catch (_: Throwable) {
                latestSpeakingChanged.value(false)
                runCatching { engine?.leaveChannel() }
                runCatching { RtcEngine.destroy() }
                engine = null
            }
        })

        onDispose {
            alive.set(false)
            latestSpeakingChanged.value(false)
            if (joined) runCatching { engine?.leaveChannel() }
            runCatching { RtcEngine.destroy() }
            engine = null
        }
    }
}
