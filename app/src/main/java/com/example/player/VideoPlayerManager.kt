package com.example.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.example.data.remote.ResolvedStream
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
  private var frameSafetyJob: Job? = null
  private var resolveWatchdogJob: Job? = null
  private var exoWatchdogJob: Job? = null
  private var lastSyncedIsPlaying: Boolean? = null
  private var hasStartedService: Boolean = false

  var webCommandHandler: ((String) -> Unit)? = null
  var onVideoEndedCallback: (() -> Unit)? = null
  var onNextCallback: (() -> Unit)? = null
  var onPreviousCallback: (() -> Unit)? = null

  private val listener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER) return
        _playbackState.update { it.copy(isPlaying = isPlaying) }
        if (isPlaying) {
          startProgressLoop()
          startForegroundPlaybackService()
        } else {
          stopProgressLoop()
        }
      }

      override fun onRenderedFirstFrame() {
        if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER) return
        exoWatchdogJob?.cancel()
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
        exoWatchdogJob?.cancel()
        if (ytId != null && _playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) {
          // If direct stream failed/expired, fall back immediately to YouTube embed player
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
    SharedPlayerHolder.onExternalNext = { onNextCallback?.invoke() }
    SharedPlayerHolder.onExternalPrevious = { onPreviousCallback?.invoke() }
    if (exoPlayer.isPlaying) {
      startProgressLoop()
    }
  }

  /**
   * Prepares playback for a local URI, direct MP4 URL, or YouTube video ID.
   * For YouTube videos, waits up to 4.8s in buffering state while ViewModel resolves a verified
   * native ExoPlayer stream, and falls back to YouTube WebView if resolution or video rendering stalls.
   */
  fun playMedia(
    urlOrUri: String,
    youtubeVideoId: String? = null,
    resolvedStream: ResolvedStream? = null,
    title: String = "StreamTube Video",
    artist: String = "StreamTube",
    artworkThumbRes: Int? = null,
    artworkUrl: String? = null,
    loop: Boolean = false,
    startPositionMs: Long = 0L,
  ) {
    SharedPlayerHolder.currentTitle = title
    SharedPlayerHolder.currentArtist = artist
    SharedPlayerHolder.currentArtworkRes = artworkThumbRes
    SharedPlayerHolder.currentArtworkUrl = artworkUrl
    currentYoutubeId = youtubeVideoId
    frameSafetyJob?.cancel()
    resolveWatchdogJob?.cancel()
    exoWatchdogJob?.cancel()
    exoPlayer.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF

    if (youtubeVideoId != null && resolvedStream == null) {
      // Stop any previous media cleanly and show buffering state until stream resolves
      stopProgressLoop()
      currentSource = null
      SharedPlayerHolder.isExternalWebPlayback = false
      SharedPlayerHolder.externalIsPlaying = false
      exoPlayer.stop()
      exoPlayer.clearMediaItems()
      _playbackState.update {
        it.copy(
          engineMode = PlaybackEngineMode.EXOPLAYER,
          activeYoutubeVideoId = youtubeVideoId,
          isPlaying = false,
          isBuffering = true,
          hasRenderedFirstFrame = false,
          currentPositionMs = 0L,
          durationMs = 0L,
          errorMessage = null,
        )
      }
      resolveWatchdogJob =
        scope.launch {
          delay(3_600L)
          if (currentYoutubeId == youtubeVideoId &&
            _playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER
          ) {
            switchToYouTubeWeb(youtubeVideoId, PlaybackEngineMode.YOUTUBE_EMBED)
          }
        }
      return
    }

    if (resolvedStream != null) {
      playResolvedStreamInExoPlayer(
        youtubeVideoId = youtubeVideoId,
        stream = resolvedStream,
        loop = loop,
        startPositionMs = startPositionMs,
      )
      return
    }

    // Local URI or direct MP4 URL
    SharedPlayerHolder.isExternalWebPlayback = false
    SharedPlayerHolder.externalIsPlaying = false
    val isSameSource =
      currentSource == urlOrUri && _playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER
    if (!isSameSource) {
      currentSource = urlOrUri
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
      exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(urlOrUri)))
      if (startPositionMs > 0L) {
        exoPlayer.seekTo(startPositionMs)
      }
      exoPlayer.prepare()
    }
    exoPlayer.playWhenReady = true
    exoPlayer.play()
    startForegroundPlaybackService()
  }

  fun onYouTubeStreamResolved(youtubeVideoId: String, stream: ResolvedStream?) {
    if (currentYoutubeId != youtubeVideoId) return
    if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER) return
    resolveWatchdogJob?.cancel()
    if (stream != null) {
      playResolvedStreamInExoPlayer(
        youtubeVideoId = youtubeVideoId,
        stream = stream,
        loop = exoPlayer.repeatMode == Player.REPEAT_MODE_ONE,
        startPositionMs = 0L,
      )
    } else {
      switchToYouTubeWeb(youtubeVideoId, PlaybackEngineMode.YOUTUBE_EMBED)
    }
  }

  @OptIn(UnstableApi::class)
  private fun playResolvedStreamInExoPlayer(
    youtubeVideoId: String?,
    stream: ResolvedStream,
    loop: Boolean,
    startPositionMs: Long,
  ) {
    SharedPlayerHolder.isExternalWebPlayback = false
    SharedPlayerHolder.externalIsPlaying = false
    currentSource = stream.videoUrl
    exoWatchdogJob?.cancel()
    exoPlayer.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF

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

    val httpFactory =
      DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(6_000)
        .setReadTimeoutMs(7_000)
        .apply {
          if (!stream.userAgent.isNullOrBlank()) {
            setUserAgent(stream.userAgent)
          }
        }
    val failFastPolicy = DefaultLoadErrorHandlingPolicy(1)
    val looksLikeHls =
      stream.isHls ||
        stream.videoUrl.contains(".m3u8", ignoreCase = true) ||
        stream.videoUrl.contains("manifest/hls", ignoreCase = true)

    if (looksLikeHls) {
      val hlsSource =
        HlsMediaSource.Factory(httpFactory)
          .setLoadErrorHandlingPolicy(failFastPolicy)
          .createMediaSource(MediaItem.fromUri(Uri.parse(stream.videoUrl)))
      exoPlayer.setMediaSource(hlsSource)
    } else {
      val progressiveFactory =
        ProgressiveMediaSource.Factory(httpFactory)
          .setLoadErrorHandlingPolicy(failFastPolicy)
      val videoSource = progressiveFactory.createMediaSource(MediaItem.fromUri(Uri.parse(stream.videoUrl)))

      if (!stream.audioUrl.isNullOrBlank()) {
        val audioSource =
          progressiveFactory.createMediaSource(MediaItem.fromUri(Uri.parse(stream.audioUrl)))
        exoPlayer.setMediaSource(MergingMediaSource(videoSource, audioSource))
      } else {
        exoPlayer.setMediaSource(videoSource)
      }
    }

    if (startPositionMs > 0L) {
      exoPlayer.seekTo(startPositionMs)
    }
    exoPlayer.prepare()
    exoPlayer.playWhenReady = true
    exoPlayer.play()
    startForegroundPlaybackService()

    if (youtubeVideoId != null) {
      exoWatchdogJob =
        scope.launch {
          delay(4_500L)
          if (currentYoutubeId == youtubeVideoId &&
            _playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER &&
            !_playbackState.value.hasRenderedFirstFrame
          ) {
            switchToYouTubeWeb(youtubeVideoId, PlaybackEngineMode.YOUTUBE_EMBED)
          }
        }
    }
  }

  fun switchToYouTubeWeb(youtubeVideoId: String, mode: PlaybackEngineMode) {
    stopProgressLoop()
    frameSafetyJob?.cancel()
    resolveWatchdogJob?.cancel()
    exoWatchdogJob?.cancel()
    exoPlayer.pause()
    exoPlayer.clearMediaItems()
    currentSource = null
    currentYoutubeId = youtubeVideoId
    lastSyncedIsPlaying = null

    SharedPlayerHolder.isExternalWebPlayback = true
    SharedPlayerHolder.externalIsPlaying = true
    SharedPlayerHolder.externalPositionMs = 0L

    _playbackState.update {
      it.copy(
        engineMode = mode,
        activeYoutubeVideoId = youtubeVideoId,
        isPlaying = true,
        isBuffering = true,
        hasRenderedFirstFrame = false,
        currentPositionMs = 0L,
        errorMessage = null,
      )
    }
    frameSafetyJob =
      scope.launch {
        delay(10_000L)
        if (_playbackState.value.engineMode != PlaybackEngineMode.EXOPLAYER &&
          !_playbackState.value.hasRenderedFirstFrame &&
          _playbackState.value.errorMessage == null
        ) {
          SharedPlayerHolder.externalIsPlaying = false
          _playbackState.update {
            it.copy(
              isPlaying = false,
              isBuffering = false,
              errorMessage = "YouTube player is taking too long on this network.",
            )
          }
        }
      }
    when (mode) {
      PlaybackEngineMode.YOUTUBE_EMBED -> webCommandHandler?.invoke("loadEmbed:$youtubeVideoId")
      PlaybackEngineMode.YOUTUBE_MOBILE_WEB -> webCommandHandler?.invoke("loadWatch:$youtubeVideoId")
      PlaybackEngineMode.EXOPLAYER -> Unit
    }
    startForegroundPlaybackService()
  }

  fun onWebFirstFrameRendered() {
    if (_playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) return
    frameSafetyJob?.cancel()
    _playbackState.update { it.copy(hasRenderedFirstFrame = true, isBuffering = false) }
  }

  fun onWebPlayerStateUpdate(
    isPlaying: Boolean,
    isBuffering: Boolean,
    positionMs: Long,
    durationMs: Long,
  ) {
    if (_playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) return
    val activelyPlaying = (isPlaying && !isBuffering) || positionMs > 120L
    if (activelyPlaying) {
      frameSafetyJob?.cancel()
    }
    SharedPlayerHolder.externalIsPlaying = isPlaying
    SharedPlayerHolder.externalPositionMs = positionMs
    SharedPlayerHolder.externalDurationMs = durationMs
    _playbackState.update {
      it.copy(
        isPlaying = isPlaying,
        isBuffering = if (activelyPlaying) false else isBuffering,
        hasRenderedFirstFrame = it.hasRenderedFirstFrame || activelyPlaying,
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
    if (_playbackState.value.engineMode == PlaybackEngineMode.YOUTUBE_EMBED) {
      switchToYouTubeWeb(ytId, PlaybackEngineMode.YOUTUBE_MOBILE_WEB)
    }
  }

  fun onWebPlaybackBlocked(reason: String) {
    if (_playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) return
    frameSafetyJob?.cancel()
    SharedPlayerHolder.externalIsPlaying = false
    _playbackState.update {
      it.copy(
        isPlaying = false,
        isBuffering = false,
        hasRenderedFirstFrame = false,
        errorMessage = reason,
      )
    }
    syncForegroundNotification()
  }

  fun onWebPlayerEnded() {
    if (_playbackState.value.engineMode == PlaybackEngineMode.EXOPLAYER) return
    SharedPlayerHolder.externalIsPlaying = false
    _playbackState.update { it.copy(isPlaying = false, isBuffering = false) }
    onVideoEndedCallback?.invoke()
  }

  private fun startForegroundPlaybackService() {
    runCatching {
      hasStartedService = true
      val intent =
        Intent(appContext, PlaybackService::class.java).apply {
          action = PlaybackService.ACTION_START
        }
      ContextCompat.startForegroundService(appContext, intent)
    }
  }

  private fun syncForegroundNotification() {
    if (!hasStartedService) return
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
    frameSafetyJob?.cancel()
    resolveWatchdogJob?.cancel()
    exoWatchdogJob?.cancel()
    currentSource = null
    currentYoutubeId = null
    lastSyncedIsPlaying = null
    SharedPlayerHolder.isExternalWebPlayback = false
    SharedPlayerHolder.externalIsPlaying = false
    hasStartedService = false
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
    val active =
      exoPlayer.isPlaying ||
        (SharedPlayerHolder.isExternalWebPlayback && SharedPlayerHolder.externalIsPlaying)
    if (!active) {
      SharedPlayerHolder.release()
    }
  }
}
