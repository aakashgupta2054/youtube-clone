package com.example.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState as PlatformPlaybackState
import android.os.Build
import android.os.IBinder
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.MainActivity
import com.example.R

object SharedPlayerHolder {
  @Volatile private var playerInstance: ExoPlayer? = null

  @Volatile var currentTitle: String = "StreamTube"
  @Volatile var currentArtist: String = "StreamTube"
  @Volatile var currentArtworkRes: Int? = null

  fun getOrCreatePlayer(context: Context): ExoPlayer {
    return playerInstance
      ?: synchronized(this) {
        playerInstance
          ?: ExoPlayer.Builder(context.applicationContext)
            .setAudioAttributes(
              AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .setUsage(C.USAGE_MEDIA)
                .build(),
              true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .also { playerInstance = it }
      }
  }

  fun release() {
    synchronized(this) {
      playerInstance?.release()
      playerInstance = null
    }
  }
}

class PlaybackService : Service() {
  private var mediaSession: MediaSession? = null
  private var exoPlayer: ExoPlayer? = null

  private val playerListener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        updateSessionAndNotification()
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        updateSessionAndNotification()
      }
    }

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
    val player = SharedPlayerHolder.getOrCreatePlayer(this)
    exoPlayer = player
    player.addListener(playerListener)

    mediaSession =
      MediaSession(this, "StreamTubeMediaSession").apply {
        setCallback(
          object : MediaSession.Callback() {
            override fun onPlay() {
              player.play()
            }

            override fun onPause() {
              player.pause()
            }

            override fun onSeekTo(pos: Long) {
              player.seekTo(pos)
              updateSessionAndNotification()
            }

            override fun onFastForward() {
              player.seekTo(player.currentPosition + 10_000L)
              updateSessionAndNotification()
            }

            override fun onRewind() {
              player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L))
              updateSessionAndNotification()
            }

            override fun onStop() {
              player.pause()
              stopForegroundCompat(removeNotification = true)
              stopSelf()
            }
          }
        )
        isActive = true
      }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    val player = exoPlayer
    when (intent?.action) {
      ACTION_TOGGLE_PLAY -> {
        if (player != null) {
          if (player.isPlaying) player.pause() else player.play()
        }
      }
      ACTION_REWIND -> {
        player?.let { it.seekTo((it.currentPosition - 10_000L).coerceAtLeast(0L)) }
      }
      ACTION_FORWARD -> {
        player?.let { it.seekTo(it.currentPosition + 10_000L) }
      }
      ACTION_STOP -> {
        player?.pause()
        stopForegroundCompat(removeNotification = true)
        stopSelf()
        return START_NOT_STICKY
      }
    }

    updateSessionAndNotification()
    return START_STICKY
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onTaskRemoved(rootIntent: Intent?) {
    val player = exoPlayer
    if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
      stopForegroundCompat(removeNotification = true)
      stopSelf()
    }
  }

  override fun onDestroy() {
    exoPlayer?.removeListener(playerListener)
    mediaSession?.release()
    mediaSession = null
    super.onDestroy()
  }

  private fun updateSessionAndNotification() {
    val player = exoPlayer ?: return
    val session = mediaSession ?: return

    val position = player.currentPosition.coerceAtLeast(0L)
    val duration = player.duration.takeIf { it > 0L } ?: 0L
    val stateCode =
      when {
        player.isPlaying -> PlatformPlaybackState.STATE_PLAYING
        player.playbackState == Player.STATE_BUFFERING -> PlatformPlaybackState.STATE_BUFFERING
        else -> PlatformPlaybackState.STATE_PAUSED
      }

    session.setPlaybackState(
      PlatformPlaybackState.Builder()
        .setActions(
          PlatformPlaybackState.ACTION_PLAY or
            PlatformPlaybackState.ACTION_PAUSE or
            PlatformPlaybackState.ACTION_PLAY_PAUSE or
            PlatformPlaybackState.ACTION_SEEK_TO or
            PlatformPlaybackState.ACTION_FAST_FORWARD or
            PlatformPlaybackState.ACTION_REWIND or
            PlatformPlaybackState.ACTION_STOP
        )
        .setState(stateCode, position, player.playbackParameters.speed)
        .build()
    )

    val artworkBitmap =
      SharedPlayerHolder.currentArtworkRes?.let { resId ->
        runCatching { BitmapFactory.decodeResource(resources, resId) }.getOrNull()
      }

    session.setMetadata(
      MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, SharedPlayerHolder.currentTitle)
        .putString(MediaMetadata.METADATA_KEY_ARTIST, SharedPlayerHolder.currentArtist)
        .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
        .apply {
          if (artworkBitmap != null) {
            putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artworkBitmap)
          }
        }
        .build()
    )

    val notification = buildNotification(session, player.isPlaying, artworkBitmap)
    if (player.isPlaying || player.playWhenReady) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startForeground(
          NOTIFICATION_ID,
          notification,
          ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
        )
      } else {
        startForeground(NOTIFICATION_ID, notification)
      }
    } else {
      stopForegroundCompat(removeNotification = false)
      val nm = getSystemService(NotificationManager::class.java)
      nm?.notify(NOTIFICATION_ID, notification)
    }
  }

  private fun buildNotification(
    session: MediaSession,
    isPlaying: Boolean,
    artwork: android.graphics.Bitmap?,
  ): Notification {
    val contentIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
          flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val rewindPending = serviceActionPendingIntent(ACTION_REWIND, 1)
    val togglePending = serviceActionPendingIntent(ACTION_TOGGLE_PLAY, 2)
    val forwardPending = serviceActionPendingIntent(ACTION_FORWARD, 3)

    val playPauseIcon =
      if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
    val playPauseLabel = if (isPlaying) "Pause" else "Play"

    val builder =
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Notification.Builder(this, CHANNEL_ID)
      } else {
        @Suppress("DEPRECATION")
        Notification.Builder(this)
      }

    return builder
      .setContentTitle(SharedPlayerHolder.currentTitle)
      .setContentText(SharedPlayerHolder.currentArtist)
      .setSmallIcon(R.drawable.ic_stat_play)
      .setLargeIcon(artwork)
      .setContentIntent(contentIntent)
      .setVisibility(Notification.VISIBILITY_PUBLIC)
      .setOngoing(isPlaying)
      .addAction(Notification.Action.Builder(android.R.drawable.ic_media_rew, "Rewind", rewindPending).build())
      .addAction(Notification.Action.Builder(playPauseIcon, playPauseLabel, togglePending).build())
      .addAction(Notification.Action.Builder(android.R.drawable.ic_media_ff, "Forward", forwardPending).build())
      .setStyle(
        Notification.MediaStyle()
          .setMediaSession(session.sessionToken)
          .setShowActionsInCompactView(0, 1, 2)
      )
      .build()
  }

  private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
    val intent = Intent(this, PlaybackService::class.java).apply { this.action = action }
    return PendingIntent.getService(
      this,
      requestCode,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun stopForegroundCompat(removeNotification: Boolean) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(removeNotification)
    }
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          "Media playback",
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = "Controls for background video and audio playback"
          setShowBadge(false)
        }
      val nm = getSystemService(NotificationManager::class.java)
      nm?.createNotificationChannel(channel)
    }
  }

  companion object {
    const val CHANNEL_ID = "streamtube_playback_channel"
    const val NOTIFICATION_ID = 1001
    const val ACTION_START = "com.example.action.PLAYBACK_START"
    const val ACTION_TOGGLE_PLAY = "com.example.action.PLAYBACK_TOGGLE"
    const val ACTION_REWIND = "com.example.action.PLAYBACK_REWIND"
    const val ACTION_FORWARD = "com.example.action.PLAYBACK_FORWARD"
    const val ACTION_STOP = "com.example.action.PLAYBACK_STOP"
  }
}
