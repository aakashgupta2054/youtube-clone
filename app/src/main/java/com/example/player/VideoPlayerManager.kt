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
  val usingLocalFallback: Boolean = false,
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
  private var currentFallbackUri: String? = null
  private var currentLoop: Boolean = false
  private var progressJob: Job? = null
  private var bufferTimeoutJob: Job? = null

  private val listener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        _playbackState.update { it.copy(isPlaying = isPlaying) }
        if (isPlaying) startProgressLoop() else stopProgressLoop()
      }

      override fun onRenderedFirstFrame() {
        bufferTimeoutJob?.cancel()
        _playbackState.update { it.copy(hasRenderedFirstFrame = true, isBuffering = false) }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val buffering = playbackState == Player.STATE_BUFFERING
        val duration = exoPlayer.duration.takeIf { it > 0 } ?: _playbackState.value.durationMs
        _playbackState.update {
          it.copy(
            isBuffering = buffering,
            durationMs = duration,
            bufferedPercent = exoPlayer.bufferedPercentage,
          )
        }
        if (playbackState == Player.STATE_READY) {
          bufferTimeoutJob?.cancel()
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        if (!switchToFallback()) {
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
    if (exoPlayer.isPlaying) {
      startProgressLoop()
    }
  }

  fun playMedia(
    urlOrUri: String,
    title: String = "StreamTube Video",
    artist: String = "StreamTube",
    artworkThumbRes: Int? = null,
    fallbackRawRes: Int? = null,
    loop: Boolean = false,
    startPositionMs: Long = 0L,
  ) {
    currentLoop = loop
    SharedPlayerHolder.currentTitle = title
    SharedPlayerHolder.currentArtist = artist
    SharedPlayerHolder.currentArtworkRes = artworkThumbRes

    val fallbackUri =
      fallbackRawRes?.let { resId ->
        "android.resource://${appContext.packageName}/$resId"
      }
    currentFallbackUri = fallbackUri

    val isSameSource =
      currentSource == urlOrUri || (currentSource != null && currentSource == fallbackUri)
    exoPlayer.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF

    if (!isSameSource) {
      bufferTimeoutJob?.cancel()
      currentSource = urlOrUri
      _playbackState.update {
        it.copy(
          hasRenderedFirstFrame = false,
          isBuffering = true,
          usingLocalFallback = false,
          errorMessage = null,
          currentPositionMs = 0L,
        )
      }
      val mediaItem = buildMediaItem(urlOrUri)
      exoPlayer.setMediaItem(mediaItem)
      if (startPositionMs > 0L) {
        exoPlayer.seekTo(startPositionMs)
      }
      exoPlayer.prepare()

      if (fallbackUri != null && (urlOrUri.startsWith("http://") || urlOrUri.startsWith("https://"))) {
        bufferTimeoutJob =
          scope.launch {
            delay(3200L)
            if (!_playbackState.value.hasRenderedFirstFrame && currentSource == urlOrUri) {
              switchToFallback()
            }
          }
      }
    }
    exoPlayer.playWhenReady = true
    exoPlayer.play()
    startForegroundPlaybackService()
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

  private fun switchToFallback(): Boolean {
    val fallback = currentFallbackUri ?: return false
    if (currentSource == fallback) return false
    bufferTimeoutJob?.cancel()
    currentSource = fallback
    _playbackState.update {
      it.copy(
        hasRenderedFirstFrame = false,
        isBuffering = true,
        usingLocalFallback = true,
        errorMessage = null,
      )
    }
    exoPlayer.repeatMode = if (currentLoop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    exoPlayer.setMediaItem(buildMediaItem(fallback))
    exoPlayer.prepare()
    exoPlayer.playWhenReady = true
    exoPlayer.play()
    return true
  }

  private fun buildMediaItem(source: String): MediaItem {
    return MediaItem.fromUri(Uri.parse(source))
  }

  fun togglePlayPause() {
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

  fun pause() {
    exoPlayer.pause()
  }

  fun seekTo(positionMs: Long) {
    val duration = exoPlayer.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
    val clamped = positionMs.coerceIn(0L, duration)
    exoPlayer.seekTo(clamped)
    _playbackState.update { it.copy(currentPositionMs = clamped) }
  }

  fun seekBy(deltaMs: Long) {
    seekTo(exoPlayer.currentPosition + deltaMs)
  }

  fun setSpeed(speed: Float) {
    exoPlayer.playbackParameters = PlaybackParameters(speed)
    _playbackState.update { it.copy(playbackSpeed = speed) }
  }

  fun toggleMute() {
    val nextMuted = !_playbackState.value.isMuted
    exoPlayer.volume = if (nextMuted) 0f else 1f
    _playbackState.update { it.copy(isMuted = nextMuted) }
  }

  fun stopAndReset() {
    bufferTimeoutJob?.cancel()
    stopProgressLoop()
    currentSource = null
    currentFallbackUri = null
    exoPlayer.stop()
    exoPlayer.clearMediaItems()
    _playbackState.value = PlaybackState()
    runCatching {
      appContext.startService(
        Intent(appContext, PlaybackService::class.java).apply {
          action = PlaybackService.ACTION_STOP
        }
      )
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
    bufferTimeoutJob?.cancel()
    stopProgressLoop()
    exoPlayer.removeListener(listener)
    if (!exoPlayer.isPlaying) {
      SharedPlayerHolder.release()
    }
  }
}
