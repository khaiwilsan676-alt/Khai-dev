package com.hurry.voicechat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * Keeps room music playback alive when the room sheet is minimized or Zyora
 * is moved to the background. This service only handles the user's selected
 * local audio track; it does not change room UI or voice-chat permissions.
 */
class RoomMusicService : Service() {
    private var player: MediaPlayer? = null
    private var currentUri: String? = null
    private var playerPrepared = false
    private var playbackVolume: Float = 1f
    private var repeatOne: Boolean = false

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Room music",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Music playing in a Zyora room" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY -> {
                val uri = intent.getStringExtra(EXTRA_URI).orEmpty()
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Room music" }
                if (uri.isBlank()) return START_NOT_STICKY
                startForeground(NOTIFICATION_ID, buildNotification(title))

                if (currentUri != uri || player == null) {
                    releasePlayer()
                    currentUri = uri
                    val activePlayer = MediaPlayer()
                    player = activePlayer
                    playerPrepared = false
                    try {
                        activePlayer.setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        activePlayer.setDataSource(this, Uri.parse(uri))
                        activePlayer.setVolume(playbackVolume, playbackVolume)
                        activePlayer.isLooping = repeatOne
                        activePlayer.setOnPreparedListener { prepared ->
                            // Ignore late callbacks from a player that was replaced/stopped.
                            if (player !== activePlayer || currentUri != uri) {
                                runCatching { prepared.release() }
                                return@setOnPreparedListener
                            }
                            playerPrepared = true
                            runCatching {
                                prepared.setVolume(playbackVolume, playbackVolume)
                                prepared.isLooping = repeatOne
                                prepared.start()
                            }.onFailure {
                                releasePlayer()
                                stopForeground(STOP_FOREGROUND_REMOVE)
                                stopSelf()
                            }
                        }
                        activePlayer.setOnCompletionListener {
                            if (player === activePlayer && !repeatOne) {
                                // Keep the foreground service alive between playlist tracks.
                                // RoomPage advances the queue and sends the next ACTION_PLAY.
                                // Stopping the service here races that command: the old
                                // player's completion can stop the service after the next
                                // track command arrives, leaving the UI "playing" but silent
                                // until the user taps Play/Pause.
                                releasePlayer()
                            }
                        }
                        activePlayer.setOnErrorListener { failedPlayer, _, _ ->
                            if (player === activePlayer) {
                                releasePlayer()
                                stopForeground(STOP_FOREGROUND_REMOVE)
                                stopSelf()
                            } else {
                                runCatching { failedPlayer.release() }
                            }
                            true
                        }
                        // Network-backed MediaPlayer.prepare() blocks the service's main
                        // thread and can trigger an ANR/force-close on slow connections.
                        // prepareAsync keeps the room UI and service command loop responsive.
                        activePlayer.prepareAsync()
                    } catch (_: Exception) {
                        if (player === activePlayer) releasePlayer()
                        else runCatching { activePlayer.release() }
                        stopForeground(STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    }
                } else if (playerPrepared && player?.isPlaying == false) {
                    runCatching { player?.start() }
                }
            }
            ACTION_PAUSE -> runCatching {
                if (playerPrepared && player?.isPlaying == true) player?.pause()
            }
            ACTION_SEEK -> runCatching {
                if (playerPrepared) {
                    val position = intent.getIntExtra(EXTRA_POSITION_MS, 0).coerceAtLeast(0)
                    player?.let { active -> active.seekTo(position.coerceAtMost(active.duration.coerceAtLeast(0))) }
                }
            }
            ACTION_REPEAT_ONE -> {
                repeatOne = intent.getBooleanExtra(EXTRA_REPEAT_ONE, false)
                runCatching { player?.isLooping = repeatOne }
            }
            ACTION_VOLUME -> runCatching {
                playbackVolume = intent.getFloatExtra(EXTRA_VOLUME, 1f).coerceIn(0f, 1f)
                player?.setVolume(playbackVolume, playbackVolume)
            }
            ACTION_STOP -> {
                releasePlayer()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            else -> return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(title: String): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = launchIntent?.let {
            PendingIntent.getActivity(
                this, 0, it,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Zyora · Room music")
            .setContentText(title)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun releasePlayer() {
        playerPrepared = false
        val oldPlayer = player
        player = null
        currentUri = null
        runCatching { oldPlayer?.setOnPreparedListener(null) }
        runCatching { oldPlayer?.setOnCompletionListener(null) }
        runCatching { oldPlayer?.setOnErrorListener(null) }
        runCatching { oldPlayer?.stop() }
        runCatching { oldPlayer?.release() }
    }

    // Swiping Zyora away from Recents means the user explicitly closed the app.
    // Stop room music then; ordinary Home/app switching does not call this.
    override fun onTaskRemoved(rootIntent: Intent?) {
        releasePlayer()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        releasePlayer()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PLAY = "com.hurry.voicechat.roommusic.PLAY"
        const val ACTION_PAUSE = "com.hurry.voicechat.roommusic.PAUSE"
        const val ACTION_STOP = "com.hurry.voicechat.roommusic.STOP"
        const val ACTION_SEEK = "com.hurry.voicechat.roommusic.SEEK"
        const val ACTION_VOLUME = "com.hurry.voicechat.roommusic.VOLUME"
        const val ACTION_REPEAT_ONE = "com.hurry.voicechat.roommusic.REPEAT_ONE"
        const val EXTRA_URI = "track_uri"
        const val EXTRA_TITLE = "track_title"
        const val EXTRA_POSITION_MS = "position_ms"
        const val EXTRA_VOLUME = "volume"
        const val EXTRA_REPEAT_ONE = "repeat_one"
        private const val CHANNEL_ID = "zyora_room_music"
        private const val NOTIFICATION_ID = 7301
    }
}
