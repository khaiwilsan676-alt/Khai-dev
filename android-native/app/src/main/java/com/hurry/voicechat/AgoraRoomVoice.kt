package com.hurry.voicechat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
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
    hasActiveSpeaker: Boolean,
    roomMemberCount: Int,
    playbackEnabled: Boolean = true,
    onSpeakingChanged: (Boolean) -> Unit = {}
) {
    var hasMicPermission by remember(context) {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val micPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasMicPermission = granted || ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }
    LaunchedEffect(canPublish, hasMicPermission) {
        if (canPublish && !hasMicPermission) micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
    val latestCanPublish = rememberUpdatedState(canPublish)
    val latestRoomMemberCount = rememberUpdatedState(roomMemberCount.coerceAtLeast(0))
    val latestPlaybackEnabled = rememberUpdatedState(playbackEnabled)
    val latestMicPermission = rememberUpdatedState(hasMicPermission)
    val latestSpeakingChanged = rememberUpdatedState(onSpeakingChanged)
    var refreshAgoraRole by remember(context, roomId, roomSocket) {
        mutableStateOf<(() -> Unit)?>(null)
    }

    // Seat occupancy and mute state can change while the room remains open.
    // Sync the role on those changes without restarting the Agora engine.
    LaunchedEffect(canPublish, hasActiveSpeaker, hasMicPermission, playbackEnabled, roomMemberCount, roomSocket, roomId) {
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
        val localAgoraUid = AtomicInteger(0)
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
                localAgoraUid.set(uid)
                channelJoined.set(true)
                Log.i("ZyoraAgora", "Joined channel=$channel uid=$uid")
                // Re-apply the listener subscription state after the channel is
                // actually joined. This avoids a first-join race where audience
                // clients join successfully but remote audio stays muted until a
                // later role change (for example, taking and leaving a seat).
                runCatching { engine.get()?.muteAllRemoteAudioStreams(!latestPlaybackEnabled.value) }
                latestSpeakingChanged.value(false)
            }

            override fun onUserJoined(uid: Int, elapsed: Int) {
                // Explicitly subscribe each newly discovered speaker. Seat status
                // controls local publishing only; it must never gate listening.
                runCatching { engine.get()?.muteRemoteAudioStream(uid, !latestPlaybackEnabled.value) }
            }

            override fun onLeaveChannel(stats: IRtcEngineEventHandler.RtcStats?) {
                channelJoined.set(false)
                latestSpeakingChanged.value(false)
            }

            override fun onAudioVolumeIndication(
                speakers: Array<out AudioVolumeInfo>?,
                totalVolume: Int
            ) {
                val expectedUid = localAgoraUid.get()
                val localVolume = speakers?.firstOrNull { it.uid == expectedUid }?.volume ?: 0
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
                Log.e("ZyoraAgora", "RTC error=$err")
                latestSpeakingChanged.value(false)
            }
        }

        requestTokenAndSync = request@{
            // Connect RTC only when at least two distinct users are in this room.
            // Keep the engine reusable, but fully leave the channel while alone.
            if (latestRoomMemberCount.value < 2) {
                if (channelJoined.getAndSet(false)) runCatching { engine.get()?.leaveChannel() }
                joinedAsPublisher.set(null)
                latestSpeakingChanged.value(false)
                return@request
            }
            // Seat/mute state controls local publishing only, never remote listening.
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
                            // Wait for room_presence to report the second member; do not
                            // run token retries while the room contains only one user.
                            if (payload?.optString("error") != "room_needs_two_members") scheduleTokenRetry()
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

                        val shouldPublish = serverCanPublish && latestCanPublish.value && latestMicPermission.value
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
                                Constants.AUDIO_SCENARIO_GAME_STREAMING
                            )
                        }

                        val options = ChannelMediaOptions().apply {
                            // Zyora rooms have seated publishers and listening audience members.
                            // Live-broadcasting mode is required for Agora audience/broadcaster roles.
                            channelProfile = Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
                            clientRoleType = if (shouldPublish) Constants.CLIENT_ROLE_BROADCASTER else Constants.CLIENT_ROLE_AUDIENCE
                            publishMicrophoneTrack = shouldPublish
                            autoSubscribeAudio = latestPlaybackEnabled.value
                            autoSubscribeVideo = false
                        }

                        if (!channelJoined.get() || previousRole == null) {
                            val result = activeEngine.joinChannel(token, channel, uid, options)
                            if (result == 0) {
                                channelJoined.set(true)
                                joinedAsPublisher.set(shouldPublish)
                                runCatching { activeEngine.muteAllRemoteAudioStreams(!latestPlaybackEnabled.value) }
                            } else {
                                Log.e("ZyoraAgora", "joinChannel failed result=$result")
                                latestSpeakingChanged.value(false)
                                scheduleTokenRetry()
                            }
                        } else {
                            // Keep the existing RTC channel and remote subscriptions alive.
                            // A fresh server token plus a role/media-options update avoids
                            // a leave/join audio gap whenever a user takes or leaves a seat.
                            val tokenResult = activeEngine.renewToken(token)
                            // Always refresh media options after token renewal. In
                            // particular, keep audience audio subscription enabled
                            // independently from microphone/seat publishing changes.
                            val optionsResult = activeEngine.updateChannelMediaOptions(options)
                            runCatching { activeEngine.muteAllRemoteAudioStreams(!latestPlaybackEnabled.value) }
                            if (roleChanged) {
                                if (tokenResult == 0 && optionsResult == 0) {
                                    joinedAsPublisher.set(shouldPublish)
                                } else {
                                    latestSpeakingChanged.value(false)
                                    scheduleTokenRetry()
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
