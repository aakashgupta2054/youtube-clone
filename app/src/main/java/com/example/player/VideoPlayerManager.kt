package com.example.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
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

private data class PlayRequest(
  val urlOrUri: String,
  val title: String,
  val artist: String,
  val artworkThumbRes: Int?,
  val fallbackRawRes: Int?,
  val loop: Boolean,
  val startPositionMs: Long,
)

class VideoPlayerManager(private val context: Context) {
  private val appContext = context.applicationContext
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

  private val _playerFlow = MutableStateFlow<Player?>(null)
  val playerFlow: StateFlow<Player?> = _playerFlow.asStateFlow()

  private val _playbackState = MutableStateFlow(PlaybackState())
  val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

  private var controllerFuture: ListenableFuture<MediaController>? = null
  private var mediaController: MediaController? = null
  private var pendingRequest: PlayRequest? = null

  private var currentSource: String? = null
  private var currentFallbackUri: String? = null
  private var currentTitle: String = ""
  private var currentArtist: String = ""
  private var currentArtworkThumbRes: Int? = null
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
        val player = mediaController ?: return
        val buffering = playbackState == Player.STATE_BUFFERING
        val duration = player.duration.takeIf { it > 0 } ?: _playbackState.value.durationMs
        _playbackState.update {
          it.copy(
            isBuffering = buffering,
            durationMs = duration,
            bufferedPercent = player.bufferedPercentage,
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
    connectToService()
  }

  private fun connectToService() {
    val sessionToken = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
    val future = MediaController.Builder(appContext, sessionToken).buildAsync()
    controllerFuture = future
    future.addListener(
      {
        runCatching { future.get() }.getOrNull()?.let { controller ->
          mediaController = controller
          controller.addListener(listener)
          _playerFlow.value = controller
          _playbackState.update {
            it.copy(
              isPlaying = controller.isPlaying,
              durationMs = controller.duration.takeIf { d -> d > 0 } ?: it.durationMs,
              currentPositionMs = controller.currentPosition.coerceAtLeast(0L),
            )
          }
          if (controller.isPlaying) startProgressLoop()
          pendingRequest?.let { req ->
            pendingRequest = null
            executePlayRequest(controller, req)
          }
        }
      },
      ContextCompat.getMainExecutor(appContext),
    )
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
    val request =
      PlayRequest(
        urlOrUri = urlOrUri,
        title = title,
        artist = artist,
        artworkThumbRes = artworkThumbRes,
        fallbackRawRes = fallbackRawRes,
        loop = loop,
        startPositionMs = startPositionMs,
      )
    val controller = mediaController
    if (controller == null) {
      pendingRequest = request
      return
    }
    executePlayRequest(controller, request)
  }

  private fun executePlayRequest(controller: Player, req: PlayRequest) {
    currentLoop = req.loop
    currentTitle = req.title
    currentArtist = req.artist
    currentArtworkThumbRes = req.artworkThumbRes

    val fallbackUri =
      req.fallbackRawRes?.let { resId ->
        "android.resource://${appContext.packageName}/$resId"
      }
    currentFallbackUri = fallbackUri

    val isSameSource =
      currentSource == req.urlOrUri || (currentSource != null && currentSource == fallbackUri)
    controller.repeatMode = if (req.loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF

    if (!isSameSource) {
      bufferTimeoutJob?.cancel()
      currentSource = req.urlOrUri
      _playbackState.update {
        it.copy(
          hasRenderedFirstFrame = false,
          isBuffering = true,
          usingLocalFallback = false,
          errorMessage = null,
          currentPositionMs = 0L,
        )
      }
      val mediaItem = buildMediaItem(req.urlOrUri, req.title, req.artist, req.artworkThumbRes)
      controller.setMediaItem(mediaItem)
      if (req.startPositionMs > 0L) {
        controller.seekTo(req.startPositionMs)
      }
      controller.prepare()

      if (fallbackUri != null &&
        (req.urlOrUri.startsWith("http://") || req.urlOrUri.startsWith("https://"))
      ) {
        bufferTimeoutJob =
          scope.launch {
            delay(3200L)
            if (!_playbackState.value.hasRenderedFirstFrame && currentSource == req.urlOrUri) {
              switchToFallback()
            }
          }
      }
    }
    controller.playWhenReady = true
    controller.play()
  }

  private fun switchToFallback(): Boolean {
    val controller = mediaController ?: return false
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
    controller.repeatMode = if (currentLoop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    controller.setMediaItem(
      buildMediaItem(fallback, currentTitle, currentArtist, currentArtworkThumbRes)
    )
    controller.prepare()
    controller.playWhenReady = true
    controller.play()
    return true
  }

  private fun buildMediaItem(
    source: String,
    title: String,
    artist: String,
    artworkThumbRes: Int?,
  ): MediaItem {
    val uri =
      if (
        source.startsWith("content://") ||
          source.startsWith("file://") ||
          source.startsWith("android.resource://")
      ) {
        Uri.parse(source)
      } else {
        Uri.parse(source)
      }
    val metadataBuilder =
      MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
    artworkThumbRes?.let { resId ->
      metadataBuilder.setArtworkUri(Uri.parse("android.resource://${appContext.packageName}/$resId"))
    }
    return MediaItem.Builder()
      .setUri(uri)
      .setMediaMetadata(metadataBuilder.build())
      .build()
  }

  fun togglePlayPause() {
    val controller = mediaController ?: return
    if (controller.isPlaying) {
      controller.pause()
    } else {
      if (controller.playbackState == Player.STATE_ENDED) {
        controller.seekTo(0L)
      }
      controller.play()
    }
  }

  fun pause() {
    mediaController?.pause()
  }

  fun seekTo(positionMs: Long) {
    val controller = mediaController ?: return
    val duration = controller.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
    val clamped = positionMs.coerceIn(0L, duration)
    controller.seekTo(clamped)
    _playbackState.update { it.copy(currentPositionMs = clamped) }
  }

  fun seekBy(deltaMs: Long) {
    val controller = mediaController ?: return
    seekTo(controller.currentPosition + deltaMs)
  }

  fun setSpeed(speed: Float) {
    mediaController?.playbackParameters = PlaybackParameters(speed)
    _playbackState.update { it.copy(playbackSpeed = speed) }
  }

  fun toggleMute() {
    val controller = mediaController ?: return
    val nextMuted = !_playbackState.value.isMuted
    controller.volume = if (nextMuted) 0f else 1f
    _playbackState.update { it.copy(isMuted = nextMuted) }
  }

  fun stopAndReset() {
    bufferTimeoutJob?.cancel()
    stopProgressLoop()
    currentSource = null
    currentFallbackUri = null
    mediaController?.let {
      it.stop()
      it.clearMediaItems()
    }
    _playbackState.value = PlaybackState()
  }

  private fun startProgressLoop() {
    if (progressJob?.isActive == true) return
    progressJob =
      scope.launch {
        while (isActive) {
          val controller = mediaController
          if (controller != null) {
            val pos = controller.currentPosition.coerceAtLeast(0L)
            val dur = controller.duration.takeIf { it > 0 } ?: _playbackState.value.durationMs
            _playbackState.update {
              it.copy(
                currentPositionMs = pos,
                durationMs = dur,
                bufferedPercent = controller.bufferedPercentage,
              )
            }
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
    mediaController?.removeListener(listener)
    mediaController = null
    controllerFuture?.let { MediaController.releaseFuture(it) }
    controllerFuture = null
  }
}
