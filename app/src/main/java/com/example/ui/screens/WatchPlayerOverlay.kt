package com.example.ui.screens

import android.view.LayoutInflater
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.model.CommentItem
import com.example.model.PlaybackEngineMode
import com.example.model.VideoUiState
import com.example.player.PlaybackState
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.VideoFeedCard
import com.example.ui.components.VideoThumbnailImage
import com.example.ui.components.formatCompactCount
import com.example.ui.components.formatMillis
import com.example.ui.theme.StreamRed
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ExpandedWatchPlayerScreen(
  videoState: VideoUiState,
  upNextVideos: List<VideoUiState>,
  comments: List<CommentItem>,
  playbackState: PlaybackState,
  playerSurface: @Composable (Modifier) -> Unit,
  isFullscreen: Boolean,
  isFillViewport: Boolean = false,
  captionsEnabled: Boolean,
  autoplayEnabled: Boolean,
  onMinimize: () -> Unit,
  onToggleFullscreen: () -> Unit,
  onSetFillViewport: (Boolean) -> Unit = {},
  onTogglePlayPause: () -> Unit,
  onSeekTo: (Long) -> Unit,
  onSeekBy: (Long) -> Unit,
  onNextVideo: () -> Unit,
  onToggleCaptions: () -> Unit,
  onToggleAutoplay: (Boolean) -> Unit,
  onOpenSettings: () -> Unit,
  onOpenCast: () -> Unit,
  onOpenDescription: () -> Unit,
  onOpenComments: () -> Unit,
  onToggleLike: () -> Unit,
  onToggleDislike: () -> Unit,
  onShare: () -> Unit,
  onToggleDownload: () -> Unit,
  onToggleWatchLater: () -> Unit,
  onToggleSubscribe: () -> Unit,
  onToggleBell: () -> Unit,
  onChannelClick: (String) -> Unit,
  onUpNextClick: (VideoUiState) -> Unit,
  onMoreClick: (VideoUiState) -> Unit,
  onRetryPlayback: () -> Unit = {},
  onSignInToPlay: () -> Unit = {},
) {
  BackHandler {
    if (isFullscreen) onToggleFullscreen() else onMinimize()
  }

  val video = videoState.video
  val channel = videoState.channel
  var showControls by remember { mutableStateOf(true) }
  var seekFeedbackText by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(showControls, playbackState.isPlaying) {
    if (showControls && playbackState.isPlaying) {
      delay(3200L)
      showControls = false
    }
  }

  LaunchedEffect(seekFeedbackText) {
    if (seekFeedbackText != null) {
      delay(650L)
      seekFeedbackText = null
    }
  }

  val isMobileWebMode = playbackState.engineMode == PlaybackEngineMode.YOUTUBE_MOBILE_WEB

  BoxWithConstraints(
    modifier =
      Modifier
        .fillMaxSize()
        .background(
          if (isFullscreen) Color.Black
          else MaterialTheme.colorScheme.background
        ),
  ) {
    val useTwoPaneWatch =
      !isFullscreen && (maxWidth >= 840.dp || (maxWidth >= 600.dp && maxWidth > maxHeight))
    val isTallPane = maxHeight >= 540.dp
    val isCompactWidth = maxWidth < 360.dp

    val renderPlayerBox: @Composable (Modifier) -> Unit = { boxModifier ->
      Box(
        modifier =
          boxModifier
            .background(Color.Black)
            .then(
              if (isFullscreen) {
                Modifier.pointerInput(video.id) {
                  detectTransformGestures { _, _, zoom, _ ->
                    if (zoom > 1.12f) onSetFillViewport(true)
                    else if (zoom < 0.88f) onSetFillViewport(false)
                  }
                }
              } else {
                Modifier
              }
            )
            .then(
              if (!isMobileWebMode) {
                Modifier.pointerInput(video.id) {
                  detectTapGestures(
                    onTap = { showControls = !showControls },
                    onDoubleTap = { offset ->
                      if (offset.x < size.width / 2f) {
                        onSeekBy(-10_000L)
                        seekFeedbackText = "-10s"
                      } else {
                        onSeekBy(10_000L)
                        seekFeedbackText = "+10s"
                      }
                    },
                  )
                }
              } else {
                Modifier
              }
            ),
      ) {
      playerSurface(Modifier.fillMaxSize())

      // Exact video thumbnail stays cleanly on top until first real video frame renders
      if (!playbackState.hasRenderedFirstFrame) {
        Box(modifier = Modifier.fillMaxSize()) {
          VideoThumbnailImage(
            video = video,
            contentDescription = video.title,
            contentScale = if (isFillViewport) ContentScale.Crop else ContentScale.Fit,
            modifier = Modifier.fillMaxSize().background(Color.Black),
          )
          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(
                  Color.Black.copy(
                    alpha = if (playbackState.errorMessage != null) 0.68f else 0.22f
                  )
                ),
            contentAlignment = Alignment.Center,
          ) {
            if (playbackState.errorMessage != null) {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 20.dp),
              ) {
                Text(
                  text = playbackState.errorMessage,
                  color = Color.White,
                  style = MaterialTheme.typography.bodyMedium,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Row(
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Surface(
                    onClick = onRetryPlayback,
                    color = StreamRed,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("player_retry_button"),
                  ) {
                    Text(
                      text = "Retry",
                      color = Color.White,
                      style = MaterialTheme.typography.labelLarge,
                      modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                  }
                  if (video.youtubeVideoId != null) {
                    Surface(
                      onClick = onSignInToPlay,
                      color = Color.White.copy(alpha = 0.22f),
                      shape = RoundedCornerShape(20.dp),
                      modifier = Modifier.testTag("player_signin_button"),
                    ) {
                      Text(
                        text = "Sign in",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                      )
                    }
                  }
                  Surface(
                    onClick = onNextVideo,
                    color = Color.White.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.testTag("player_error_next_button"),
                  ) {
                    Text(
                      text = "Next",
                      color = Color.White,
                      style = MaterialTheme.typography.labelLarge,
                      modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                  }
                }
              }
            } else if (playbackState.isBuffering) {
              CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(34.dp),
              )
            }
          }
        }
      }

      // Closed Captions overlay
      if (captionsEnabled) {
        val activeCaption =
          video.captions.firstOrNull {
            playbackState.currentPositionMs in it.startMs..it.endMs
          }?.text ?: "♪ [Streaming audio in HD] ♪"
        Surface(
          color = Color.Black.copy(alpha = 0.78f),
          shape = RoundedCornerShape(6.dp),
          modifier =
            Modifier
              .align(Alignment.BottomCenter)
              .padding(bottom = if (showControls) 58.dp else 16.dp, start = 16.dp, end = 16.dp),
        ) {
          Text(
            text = activeCaption,
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      // Double-tap seek indicator
      androidx.compose.animation.AnimatedVisibility(
        visible = seekFeedbackText != null,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.align(Alignment.Center),
      ) {
        Surface(
          color = Color.Black.copy(alpha = 0.65f),
          shape = RoundedCornerShape(24.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector =
                if (seekFeedbackText?.startsWith("-") == true) Icons.Default.FastRewind
                else Icons.Default.FastForward,
              contentDescription = null,
              tint = Color.White,
            )
            Text(
              text = seekFeedbackText.orEmpty(),
              color = Color.White,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }

      if (isMobileWebMode) {
        // Minimal floating top bar so touch passes directly to m.youtube.com player
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .align(Alignment.TopCenter)
              .padding(horizontal = 6.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = { if (isFullscreen) onToggleFullscreen() else onMinimize() },
            modifier =
              Modifier
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f))
                .minimumInteractiveComponentSize()
                .testTag("player_minimize_button"),
          ) {
            Icon(
              imageVector = Icons.Default.KeyboardArrowDown,
              contentDescription = stringResource(R.string.cd_minimize_player),
              tint = Color.White,
            )
          }
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (isFullscreen) {
              IconButton(
                onClick = { onSetFillViewport(!isFillViewport) },
                modifier =
                  Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .size(36.dp)
                    .testTag("player_zoom_toggle"),
              ) {
                Icon(
                  imageVector =
                    if (isFillViewport) Icons.Default.FitScreen else Icons.Default.ZoomOutMap,
                  contentDescription = if (isFillViewport) "Fit video" else "Zoom to fill",
                  tint = Color.White,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            IconButton(
              onClick = onToggleFullscreen,
              modifier =
                Modifier
                  .clip(CircleShape)
                  .background(Color.Black.copy(alpha = 0.55f))
                  .size(36.dp)
                  .testTag("player_fullscreen_button"),
            ) {
              Icon(
                imageVector =
                  if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                contentDescription = stringResource(R.string.cd_fullscreen),
                tint = Color.White,
                modifier = Modifier.size(20.dp),
              )
            }
          }
        }
      }

      // Custom YouTube Controls Overlay (for ExoPlayer & IFrame Embed modes)
      androidx.compose.animation.AnimatedVisibility(
        visible =
          !isMobileWebMode &&
            playbackState.errorMessage == null &&
            (showControls || playbackState.isBuffering || !playbackState.isPlaying),
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = Modifier.fillMaxSize(),
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxSize()
              .background(Color.Black.copy(alpha = 0.45f)),
        ) {
          // Top bar inside player
          Row(
            modifier =
              Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(
              onClick = { if (isFullscreen) onToggleFullscreen() else onMinimize() },
              modifier = Modifier.minimumInteractiveComponentSize().testTag("player_minimize_button"),
            ) {
              Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(R.string.cd_minimize_player),
                tint = Color.White,
              )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Switch(
                checked = autoplayEnabled,
                onCheckedChange = onToggleAutoplay,
                modifier = Modifier.scale(0.75f),
              )
              IconButton(onClick = onOpenCast) {
                Icon(
                  imageVector = Icons.Default.Cast,
                  contentDescription = stringResource(R.string.cd_cast),
                  tint = Color.White,
                  modifier = Modifier.size(20.dp),
                )
              }
              IconButton(onClick = onToggleCaptions) {
                Icon(
                  imageVector =
                    if (captionsEnabled) Icons.Filled.ClosedCaption
                    else Icons.Outlined.ClosedCaption,
                  contentDescription = stringResource(R.string.cd_captions),
                  tint = if (captionsEnabled) StreamRed else Color.White,
                  modifier = Modifier.size(22.dp),
                )
              }
              IconButton(onClick = onOpenSettings) {
                Icon(
                  imageVector = Icons.Default.Settings,
                  contentDescription = stringResource(R.string.cd_settings),
                  tint = Color.White,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
          }

          // Center transport buttons
          Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (isCompactWidth) 16.dp else 28.dp),
          ) {
            IconButton(
              onClick = {
                onSeekBy(-10_000L)
                seekFeedbackText = "-10s"
              },
              modifier = Modifier.size(48.dp),
            ) {
              Icon(
                imageVector = Icons.Default.FastRewind,
                contentDescription = "Rewind 10 seconds",
                tint = Color.White,
                modifier = Modifier.size(if (isCompactWidth) 26.dp else 30.dp),
              )
            }

            Box(
              modifier =
                Modifier
                  .size(if (isCompactWidth) 50.dp else 58.dp)
                  .clip(CircleShape)
                  .background(Color.Black.copy(alpha = 0.55f))
                  .clickable(onClick = onTogglePlayPause)
                  .testTag("player_play_pause"),
              contentAlignment = Alignment.Center,
            ) {
              if (playbackState.isBuffering) {
                CircularProgressIndicator(
                  color = Color.White,
                  strokeWidth = 2.5.dp,
                  modifier = Modifier.size(28.dp),
                )
              } else {
                Icon(
                  imageVector =
                    if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                  contentDescription = stringResource(R.string.cd_play_pause),
                  tint = Color.White,
                  modifier = Modifier.size(36.dp),
                )
              }
            }

            IconButton(
              onClick = onNextVideo,
              modifier = Modifier.size(48.dp),
            ) {
              Icon(
                imageVector = Icons.Default.SkipNext,
                contentDescription = "Next video",
                tint = Color.White,
                modifier = Modifier.size(30.dp),
              )
            }
          }

          // Bottom Scrubber & Fullscreen row
          Column(
            modifier =
              Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              val dur =
                playbackState.durationMs.takeIf { it > 0L } ?: (video.durationSec * 1000L)
              Text(
                text =
                  if (video.isLive) "● LIVE"
                  else "${formatMillis(playbackState.currentPositionMs)} / ${formatMillis(dur)}",
                color = if (video.isLive) StreamRed else Color.White,
                style = MaterialTheme.typography.labelMedium,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (isFullscreen) {
                  IconButton(
                    onClick = { onSetFillViewport(!isFillViewport) },
                    modifier = Modifier.size(36.dp).testTag("player_zoom_toggle"),
                  ) {
                    Icon(
                      imageVector =
                        if (isFillViewport) Icons.Default.FitScreen else Icons.Default.ZoomOutMap,
                      contentDescription = if (isFillViewport) "Fit video" else "Zoom to fill",
                      tint = Color.White,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                }
                IconButton(
                  onClick = onToggleFullscreen,
                  modifier = Modifier.size(36.dp).testTag("player_fullscreen_button"),
                ) {
                  Icon(
                    imageVector =
                      if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                    contentDescription = stringResource(R.string.cd_fullscreen),
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                  )
                }
              }
            }

            val maxDuration =
              playbackState.durationMs.takeIf { it > 0L } ?: (video.durationSec * 1000L).coerceAtLeast(1000L)
            val sliderProgress =
              (playbackState.currentPositionMs.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)
            Slider(
              value = sliderProgress,
              onValueChange = { frac -> onSeekTo((frac * maxDuration).toLong()) },
              colors =
                SliderDefaults.colors(
                  thumbColor = StreamRed,
                  activeTrackColor = StreamRed,
                  inactiveTrackColor = Color.White.copy(alpha = 0.35f),
                ),
              modifier = Modifier.fillMaxWidth().height(24.dp),
            )
          }
        }
      }
      }
    }

    val watchDetailsBackground =
      Brush.verticalGradient(
        colors =
          listOf(
            Color(video.accentColorHex).copy(alpha = 0.14f),
            MaterialTheme.colorScheme.background,
            MaterialTheme.colorScheme.background,
          )
      )

    val addWatchDetailsItems: LazyListScope.() -> Unit = {
        // Title & Metadata (tappable to open description sheet)
        item(key = "watch_header") {
          Column(
            modifier =
              Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenDescription)
                .padding(horizontal = 14.dp, vertical = 12.dp),
          ) {
            Text(
              text = video.title,
              style = MaterialTheme.typography.titleLarge,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = "${video.viewsText} • ${video.publishedAgo} • #${video.category}  ...more",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        // Channel Strip + Subscribe Pill
        item(key = "watch_channel") {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              modifier = Modifier.weight(1f).clickable { onChannelClick(channel.id) },
              verticalAlignment = Alignment.CenterVertically,
            ) {
              ChannelAvatar(channel = channel, size = 38.dp)
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Text(
                    text = channel.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  if (channel.isVerified) VerifiedBadge()
                }
                Text(
                  text = channel.subscriberCountText,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            Surface(
              onClick = onToggleSubscribe,
              color =
                if (videoState.isSubscribed) MaterialTheme.colorScheme.surfaceContainerHigh
                else MaterialTheme.colorScheme.secondary,
              shape = RoundedCornerShape(20.dp),
              modifier = Modifier.testTag("watch_subscribe_button"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                if (videoState.isSubscribed) {
                  Icon(
                    imageVector =
                      if (videoState.isBellEnabled) Icons.Filled.NotificationsActive
                      else Icons.Outlined.Notifications,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp).clickable(onClick = onToggleBell),
                  )
                }
                Text(
                  text =
                    if (videoState.isSubscribed) stringResource(R.string.subscribed)
                    else stringResource(R.string.subscribe),
                  color =
                    if (videoState.isSubscribed) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSecondary,
                  style = MaterialTheme.typography.labelLarge,
                )
              }
            }
          }
        }

        // Action Pills Row (Like/Dislike, Share, Download, Save)
        item(key = "watch_actions") {
          val likeScale by
            animateFloatAsState(
              targetValue = if (videoState.isLiked) 1.15f else 1f,
              animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
              label = "watchLikeScale",
            )
          LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            item {
              Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(20.dp),
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  Row(
                    modifier =
                      Modifier
                        .clip(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp))
                        .clickable(onClick = onToggleLike)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("watch_like_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Icon(
                      imageVector =
                        if (videoState.isLiked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                      contentDescription = "Like",
                      tint =
                        if (videoState.isLiked) StreamRed else MaterialTheme.colorScheme.onSurface,
                      modifier = Modifier.size(18.dp).scale(likeScale),
                    )
                    Text(
                      text = formatCompactCount(videoState.displayLikesCount),
                      style = MaterialTheme.typography.labelLarge,
                    )
                  }
                  Box(
                    modifier =
                      Modifier
                        .width(1.dp)
                        .height(20.dp)
                        .background(MaterialTheme.colorScheme.outline)
                  )
                  Box(
                    modifier =
                      Modifier
                        .clip(RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp))
                        .clickable(onClick = onToggleDislike)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                  ) {
                    Icon(
                      imageVector =
                        if (videoState.isDisliked) Icons.Filled.ThumbDown
                        else Icons.Outlined.ThumbDown,
                      contentDescription = "Dislike",
                      tint =
                        if (videoState.isDisliked) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.onSurface,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
            item {
              WatchActionPill(
                icon = Icons.AutoMirrored.Filled.Reply,
                label = "Share",
                onClick = onShare,
              )
            }
            item {
              WatchActionPill(
                icon =
                  if (videoState.isDownloaded) Icons.Default.DownloadDone
                  else Icons.Default.Download,
                label = if (videoState.isDownloaded) "Downloaded" else "Download",
                active = videoState.isDownloaded,
                onClick = onToggleDownload,
              )
            }
            item {
              WatchActionPill(
                icon = Icons.Default.WatchLater,
                label = if (videoState.isWatchLater) "Saved" else "Save",
                active = videoState.isWatchLater,
                onClick = onToggleWatchLater,
              )
            }
          }
        }

        // Comments Teaser Card (Latest YouTube rounded card)
        item(key = "watch_comments_card") {
          Surface(
            onClick = onOpenComments,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(14.dp),
            modifier =
              Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .testTag("watch_comments_card"),
          ) {
            Column(
              modifier = Modifier.padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = stringResource(R.string.comments),
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                  text = comments.size.toString(),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              val topComment = comments.firstOrNull()
              if (topComment != null) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Box(
                    modifier =
                      Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(topComment.authorColorHex)),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      text = topComment.authorInitials,
                      color = Color.White,
                      fontSize = 10.sp,
                      fontWeight = FontWeight.Bold,
                    )
                  }
                  Text(
                    text = topComment.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              } else {
                Text(
                  text = "Tap to add the first comment...",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
    }

    val addUpNextItems: LazyListScope.() -> Unit = {
        item(key = "up_next_header") {
          Text(
            text = stringResource(R.string.up_next),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp),
          )
        }

        items(upNextVideos, key = { "upnext_${it.video.id}" }) { related ->
          VideoFeedCard(
            videoState = related,
            onVideoClick = { onUpNextClick(related) },
            onChannelClick = { onChannelClick(related.channel.id) },
            onMoreClick = { onMoreClick(related) },
          )
        }
    }

    when {
      isFullscreen -> {
        renderPlayerBox(Modifier.fillMaxSize())
      }
      useTwoPaneWatch -> {
        Row(
          modifier =
            Modifier
              .fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .statusBarsPadding()
              .navigationBarsPadding(),
        ) {
          Column(modifier = Modifier.weight(1.35f).fillMaxHeight()) {
            if (isTallPane) {
              renderPlayerBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
              LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().background(watchDetailsBackground),
                contentPadding = PaddingValues(bottom = 24.dp),
              ) {
                addWatchDetailsItems()
              }
            } else {
              LazyColumn(
                modifier = Modifier.fillMaxSize().background(watchDetailsBackground),
                contentPadding = PaddingValues(bottom = 24.dp),
              ) {
                item(key = "watch_player_inline") {
                  renderPlayerBox(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                }
                addWatchDetailsItems()
              }
            }
          }
          VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(bottom = 24.dp),
          ) {
            addUpNextItems()
          }
        }
      }
      else -> {
        Column(modifier = Modifier.fillMaxSize()) {
          renderPlayerBox(Modifier.fillMaxWidth().statusBarsPadding().aspectRatio(16f / 9f))
          LazyColumn(
            modifier =
              Modifier
                .fillMaxSize()
                .background(watchDetailsBackground)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 24.dp),
          ) {
            addWatchDetailsItems()
            addUpNextItems()
          }
        }
      }
    }
  }
}

@Composable
private fun WatchActionPill(
  icon: ImageVector,
  label: String,
  active: Boolean = false,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    color =
      if (active) MaterialTheme.colorScheme.onSurface
      else MaterialTheme.colorScheme.surfaceContainerHigh,
    shape = RoundedCornerShape(20.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(18.dp),
      )
      Text(
        text = label,
        color =
          if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.labelLarge,
      )
    }
  }
}

@Composable
fun MiniPlayerBar(
  videoState: VideoUiState,
  playbackState: PlaybackState,
  playerSurface: (@Composable (Modifier) -> Unit)? = null,
  onExpand: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onClose: () -> Unit,
) {
  val video = videoState.video
  val progress =
    if (playbackState.durationMs > 0L) {
      (playbackState.currentPositionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
    } else 0f

  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerLow,
    tonalElevation = 4.dp,
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onExpand)
        .testTag("mini_player_bar"),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.8.dp)
      Row(
        modifier = Modifier.fillMaxWidth().height(60.dp).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(modifier = Modifier.width(106.dp).fillMaxHeight()) {
          // Keep persistent WebView/PlayerView mounted inside miniplayer box so audio never stops
          playerSurface?.invoke(Modifier.fillMaxSize())
          if (!playbackState.hasRenderedFirstFrame) {
            VideoThumbnailImage(
              video = video,
              contentDescription = video.title,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = video.title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = videoState.channel.name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        IconButton(
          onClick = onTogglePlayPause,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("mini_player_play_pause"),
        ) {
          Icon(
            imageVector =
              if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = stringResource(R.string.cd_play_pause),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
        IconButton(
          onClick = onClose,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("mini_player_close"),
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = stringResource(R.string.cd_close),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
      Box(
        modifier =
          Modifier
            .fillMaxWidth()
            .height(2.5.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth(progress)
              .height(2.5.dp)
              .background(StreamRed)
        )
      }
    }
  }
}
