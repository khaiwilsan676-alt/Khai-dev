package com.hurry.voicechat

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.socket.client.Socket

/**
 * Room audio transport is Agora-only.
 *
 * Keep the legacy parameter shape so RoomPage callers do not need unrelated
 * UI changes. The existing local RoomMusicService remains the local player;
 * Agora independently publishes the same selected URI to room listeners.
 */
@Composable
fun JitsiRoomAudio(
    roomId: String,
    userName: String,
    localAccountId: String = "",
    canSpeak: Boolean,
    hasActiveSpeaker: Boolean = false,
    roomMemberCount: Int = 0,
    canShareMusic: Boolean = canSpeak,
    playbackVoiceEnabled: Boolean = true,
    roomSocket: Socket?,
    musicUri: String? = null,
    musicPlaying: Boolean = false,
    onSpeakingChanged: (Boolean) -> Unit = {},
    onMusicActivityChanged: (String, Boolean) -> Unit = { _, _ -> }
) {
    AgoraRoomVoice(
        context = LocalContext.current,
        roomId = roomId,
        roomSocket = roomSocket,
        canPublish = canSpeak,
        hasActiveSpeaker = hasActiveSpeaker,
        roomMemberCount = roomMemberCount,
        playbackEnabled = playbackVoiceEnabled,
        canShareMusic = canShareMusic,
        musicUri = musicUri,
        musicPlaying = musicPlaying,
        onSpeakingChanged = onSpeakingChanged,
        onRemoteAudioActivityChanged = onMusicActivityChanged
    )
}
