package com.hurry.voicechat

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import io.socket.client.Socket

/**
 * Room audio transport is Agora-only.
 *
 * Keep the legacy parameter shape so RoomPage callers do not need unrelated
 * UI changes. Song playback remains owned by the room's local media player;
 * no music PCM is captured, chunked, emitted, received, or played here.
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
        onSpeakingChanged = onSpeakingChanged
    )
}
