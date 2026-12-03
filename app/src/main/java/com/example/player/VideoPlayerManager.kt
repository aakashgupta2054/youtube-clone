package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.model.PlaybackEngineMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackState(
  val isPlaying: Boolean = false,
  val isBuffering: Boolean = false,
  val hasRenderedFirstFrame: Boolean = false,
  val currentPositionMs: Long = 0L,
  val durationMs: Long = 0L,
  val bufferedPercent: Int = 0,
  val playbackSpeed: Float = 1.0f,
  val isMuted: Boolean = false,
  val engineMode: PlaybackEngineMode = PlaybackEngineMode.EXOPLAYER,
  val activeYoutubeVideoId: String? = null,
  val errorMessage: String? = null,
)

class VideoPlayerManager(context: Context) {
  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  val exoPlayer: ExoPlayer = SharedPlayerHolder.getOrCreatePlayer(appContext)

  private val _playerFlow = MutableStateFlow<Player?>(exoPlayer)
  val playerFlow: StateFlow<Player?> = _playerFlow.asStateFlow()

  private val _playbackState = MutableStateFlow(PlaybackState())
  val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

  private var currentSource: String? = null
  private var currentYoutubeId: String? = null
  private var progressJob: Job? = null

  var webCommandHandler: ((String) -> Unit)? = null
  var onVideoEndedCallback: (() -> Unit)? = null

  private val listener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER) return
        _playbackState.update { it.copy(isPlaying = isPlaying) }
        if (isPlaying) startProgressLoop() else stopProgressLoop()
      }

      override fun onRenderedFirstFrame() {
        if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER) return
        _playbackState.update { it.copy(hasRenderedFirstFrame = true, isBuffering = false) }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER) return
        val buffering = playbackState == Player.STATE_BUFFERING
        val duration = exoPlayer.duration.takeIf { it > 0 } ?: _playbackState.value.durationMs
        _playbackState.update {
          it.copy(
            isBuffering = buffering,
            durationMs = duration,
            bufferedPercent = exoPlayer.bufferedPercentage,
          )
        }
        if (playbackState == Player.STATE_ENDED) {
          onVideoEndedCallback?.invoke()
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        val ytId = currentYoutubeId
        if (ytId != null && _playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) {
          // Direct googlevideo URL failed or returned 403 -> switch to full YouTube Embed WebView
          switchToYouTubeWeb(ytId, PlaybackEngineMode.YOUTUBE_EMBED)
        } else {
          _playbackState.update {
            it.copy(
              isBuffering = false,
              isPlaying = false,
              errorMessage = "Unable to play video",
            )
          }
        }
      }
    }

  init {
    exoPlayer.addListener(listener)
    SharedPlayerHolder.onExternalTogglePlayPause = { togglePlayPause() }
    SharedPlayerHolder.onExternalSeekBy = { delta -> seekBy(delta) }
    SharedPlayerHolder.onExternalSeekTo = { pos -> seekTo(pos) }
    SharedPlayerHolder.onExternalStop = { pause() }
    if (exoPlayer.isPlaying) {
      startProgressLoop()
    }
  }

  /**
   * Plays either a direct/local URI via ExoPlayer OR a real YouTube video ID via
   * direct stream (if provided) with automatic fallback to YouTube IFrame / Mobile Web player.
   * Never cuts off to an 8-second clip.
   */
  fun playMedia(
    urlOrUri: String,
    youtubeVideoId: String? = null,
    directStreamUrl: String? = null,
    title: String = "StreamTube Video",
    artist: String = "StreamTube",
    artworkThumbRes: Int? = null,
    loop: Boolean = false,
    startPositionMs: Long = 0L,
  ) {
    SharedPlayerHolder.currentTitle = title
    SharedPlayerHolder.currentArtist = artist
    SharedPlayerHolder.currentArtworkRes = artworkThumbRes
    currentYoutubeId = youtubeVideoId

    // If this is a real YouTube video and we don't have a verified direct stream yet,
    // immediately play it in YouTube Embed WebView for instant full-length playback.
    if (youtubeVideoId != null && directStreamUrl.isNullOrBlank()) {
      switchToYouTubeWeb(youtubeVideoId, PlaybackEngineMode.YOUTUBE_EMBED)
      return
    }

    val playableSource = directStreamUrl ?: urlOrUri
    SharedPlayerHolder.isExternalWebPlayback = false
    SharedPlayerHolder.externalIsPlaying = false

    val isSameSource = currentSource == playableSource &&
      _playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER

    exoPlayer.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF

    if (!isSameSource) {
      currentSource = playableSource
      _playbackState.update {
        it.copy(
          engineMode = PlaybackEngineMode.EXOPLAYER,
          activeYoutubeVideoId = youtubeVideoId,
          hasRenderedFirstFrame = false,
          isBuffering = true,
          errorMessage = null,
          currentPositionMs = 0L,
        )
      }
      exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(playableSource)))
      if (startPositionMs > 0L) {
        exoPlayer.seekTo(startPositionMs)
      }
      exoPlayer.prepare()
    }
    exoPlayer.playWhenReady = true
    exoPlayer.play()
    startForegroundPlaybackService()
  }

  fun upgradeYouTubeStreamIfReady(youtubeVideoId: String, directStreamUrl: String) {
    if (currentYoutubeId != youtubeVideoId) return
    // Only upgrade if the user hasn't already progressed far in WebView (first 2.5s)
    if (_playbackState.value.currentPositionMs > 2500L) return
    playMedia(
      urlOrUri = directStreamUrl,
      youtubeVideoId = youtubeVideoId,
      directStreamUrl = directStreamUrl,
      title = SharedPlayerHolder.currentTitle,
      artist = SharedPlayerHolder.currentArtist,
      artworkThumbRes = SharedPlayerHolder.currentArtworkRes,
      loop = exoPlayer.repeatMode == Player.REPEAT_MODE_ONE,
    )
  }

  fun switchToYouTubeWeb(youtubeVideoId: String, mode: PlaybackEngineMode) {
    stopProgressLoop()
    exoPlayer.pause()
    exoPlayer.clearMediaItems()
    currentSource = null
    currentYoutubeId = youtubeVideoId

    SharedPlayerHolder.isExternalWebPlayback = true
    SharedPlayerHolder.externalIsPlaying = true
    SharedPlayerHolder.externalPositionMs = 0L

    _playbackState.update {
      it.copy(
        engineMode = mode,
        activeYoutubeVideoId = youtubeVideoId,
        isPlaying = true,
        isBuffering = mode == PlaybackEngineMode.YOUTUBE_EMBED,
        hasRenderedFirstFrame = true,
        currentPositionMs = 0L,
        errorMessage = null,
      )
    }
    startForegroundPlaybackService()
  }

  private var lastSyncedIsPlaying: Boolean? = null

  fun onWebPlayerStateUpdate(
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
  ) {
    if (_playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) return
    SharedPlayerHolder.externalIsPlaying = isPlaying
    SharedPlayerHolder.externalPositionMs = positionMs
    SharedPlayerHolder.externalDurationMs = durationMs
    _playbackState.update {
      it.copy(
        isPlaying = isPlaying,
        isBuffering = isBuffering,
        hasRenderedFirstFrame = true,
        currentPositionMs = positionMs.coerceAtLeast(0L),
        durationMs = durationMs.coerceAtLeast(it.durationMs),
      )
    }
    if (lastSyncedIsPlaying != isPlaying) {
      lastSyncedIsPlaying = isPlaying
      if (isPlaying) startForegroundPlaybackService() else syncForegroundNotification()
    }
  }

  fun onWebPlayerError(errorCode: Int) {
    val ytId = currentYoutubeId ?: return
    // Errors 101 / 150 / 152 / 153 = embedding restricted/config issue -> fall back to full mobile YouTube watch page!
    if (_playbackState.value.engineMode == PlaybackEngineMode.YOUTUBE_EMBED) {
      switchToYouTubeWeb(ytId, PlaybackEngineMode.YOUTUBE_MOBILE_WEB)
    }
  }

  fun onWebPlayerEnded() {
    if (_playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) return
    SharedPlayerHolder.externalIsPlaying = false
    _playbackState.update { it.copy(isPlaying = false, isBuffering = false) }
    onVideoEndedCallback?.invoke()
  }

  private fun startForegroundPlaybackService() {
    runCatching {
      val intent =
        Intent(appContext, PlaybackService::class.java).apply {
          action = PlaybackService.ACTION_START
        }
      ContextCompat.startForegroundService(appContext, intent)
    }
  }

  private fun syncForegroundNotification() {
    runCatching {
      val intent =
        Intent(appContext, PlaybackService::class.java).apply {
          action = PlaybackService.ACTION_SYNC
        }
      appContext.startService(intent)
    }
  }

  fun togglePlayPause() {
    when (_playbackState.value.engineMode) {
      PlaybackEngineMode.EXOPLAYER -> {
        if (exoPlayer.isPlaying) {
          exoPlayer.pause()
        } else {
          if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
          }
          exoPlayer.play()
          startForegroundPlaybackService()
        }
      }
      PlaybackEngineMode.YOUTUBE_EMBED,
      PlaybackEngineMode.YOUTUBE_MOBILE_WEB -> {
        val nextPlay = !_playbackState.value.isPlaying
        webCommandHandler?.invoke(if (nextPlay) "play" else "pause")
        SharedPlayerHolder.externalIsPlaying = nextPlay
        _playbackState.update { it.copy(isPlaying = nextPlay) }
        if (nextPlay) startForegroundPlaybackService() else syncForegroundNotification()
      }
    }
  }

  fun pause() {
    when (_playbackState.value.engineMode) {
      PlaybackEngineMode.EXOPLAYER -> exoPlayer.pause()
      PlaybackEngineMode.YOUTUBE_EMBED,
      PlaybackEngineMode.YOUTUBE_MOBILE_WEB -> {
        webCommandHandler?.invoke("pause")
        SharedPlayerHolder.externalIsPlaying = false
        _playbackState.update { it.copy(isPlaying = false) }
        syncForegroundNotification()
      }
    }
  }

  fun seekTo(positionMs: Long) {
    when (_playbackState.value.engineMode) {
      PlaybackEngineMode.EXOPLAYER -> {
        val duration = exoPlayer.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, duration)
        exoPlayer.seekTo(clamped)
        _playbackState.update { it.copy(currentPositionMs = clamped) }
      }
      PlaybackEngineMode.YOUTUBE_EMBED,
      PlaybackEngineMode.YOUTUBE_MOBILE_WEB -> {
        val duration = _playbackState.value.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, duration)
        webCommandHandler?.invoke("seekTo:${clamped / 1000.0}")
        _playbackState.update { it.copy(currentPositionMs = clamped) }
      }
    }
  }

  fun seekBy(deltaMs: Long) {
    val base =
      if (_playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) exoPlayer.currentPosition
      else _playbackState.value.currentPositionMs
    seekTo(base + deltaMs)
  }

  fun setSpeed(speed: Float) {
    exoPlayer.playbackParameters = PlaybackParameters(speed)
    if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER) {
      webCommandHandler?.invoke("speed:$speed")
    }
    _playbackState.update { it.copy(playbackSpeed = speed) }
  }

  fun toggleMute() {
    val nextMuted = !_playbackState.value.isMuted
    exoPlayer.volume = if (nextMuted) 0f else 1f
    if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER) {
      webCommandHandler?.invoke(if (nextMuted) "mute" else "unmute")
    }
    _playbackState.update { it.copy(isMuted = nextMuted) }
  }

  fun stopAndReset() {
    stopProgressLoop()
    currentSource = null
    currentYoutubeId = null
    SharedPlayerHolder.isExternalWebPlayback = false
    SharedPlayerHolder.externalIsPlaying = false
    exoPlayer.stop()
    exoPlayer.clearMediaItems()
    webCommandHandler?.invoke("stop")
    _playbackState.value = PlaybackState()
    runCatching {
      appContext.stopService(Intent(appContext, PlaybackService::class.java))
    }
  }

  private fun startProgressLoop() {
    if (progressJob?.isActive == true) return
    progressJob =
      scope.launch {
        while (isActive) {
          val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
          val dur = exoPlayer.duration.takeIf { it > 0 } ?: _playbackState.value.durationMs
          _playbackState.update {
            it.copy(
              currentPositionMs = pos,
              durationMs = dur,
              bufferedPercent = exoPlayer.bufferedPercentage,
            )
          }
          delay(250L)
        }
      }
  }

  private fun stopProgressLoop() {
    progressJob?.cancel()
    progressJob = null
  }

  fun release() {
    stopProgressLoop()
    exoPlayer.removeListener(listener)
    val active = exoPlayer.isPlaying || (SharedPlayerHolder.isExternalWebPlayback && SharedPlayerHolder.externalIsPlaying)
    if (!active) {
      SharedPlayerHolder.release()
    }
  }
}
