package com.example.ui.screens

import android.view.LayoutInflater
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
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
import com.example.model.PlaybackEngineMode
import com.example.model.VideoUiState
import com.example.player.PlaybackState
import com.example.player.VideoPlayerManager
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.VideoThumbnailImage
import com.example.ui.components.YouTubeWebPlayer
import com.example.ui.components.formatCompactCount
import com.example.ui.theme.StreamRed
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ShortsScreen(
  shorts: List<VideoUiState>,
  activeShortIndex: Int,
  player: Player?,
  playerManager: VideoPlayerManager,
  playbackState: PlaybackState,
  backgroundPlayEnabled: Boolean,
  onPageSelected: (VideoUiState, Int) -> Unit,
  onLoadMoreShorts: () -> Unit,
  onTogglePlayPause: () -> Unit,
  onToggleMute: () -> Unit,
  onLikeClick: (String) -> Unit,
  onDislikeClick: (String) -> Unit,
  onCommentClick: (String) -> Unit,
  onShareClick: (VideoUiState) -> Unit,
  onSubscribeClick: (String) -> Unit,
  onChannelClick: (String) -> Unit,
) {
  if (shorts.isEmpty()) return

  val pagerState =
    rememberPagerState(
      initialPage = activeShortIndex.coerceIn(0, shorts.lastIndex),
      pageCount = { shorts.size },
    )

  LaunchedEffect(pagerState.settledPage, shorts.size) {
    val item = shorts.getOrNull(pagerState.settledPage) ?: return@LaunchedEffect
    onPageSelected(item, pagerState.settledPage)
    if (pagerState.settledPage >= shorts.size - 3) {
      onLoadMoreShorts()
    }
  }

  val infiniteTransition = rememberInfiniteTransition(label = "discSpin")
  val discAngle by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 360f,
      animationSpec = infiniteRepeatable(tween(4500, easing = LinearEasing), RepeatMode.Restart),
      label = "angle",
    )

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize().background(Color.Black),
    contentAlignment = Alignment.Center,
  ) {
    val isWideOrLandscape = maxWidth >= 600.dp
    val isShortViewport = maxHeight < 520.dp

    VerticalPager(
      state = pagerState,
      key = { page -> "short_${shorts[page].video.id}" },
      modifier = Modifier.fillMaxSize(),
    ) { page ->
      val item = shorts[page]
      val isCurrentPage = page == pagerState.currentPage
      val isSettledActivePage = isCurrentPage && page == pagerState.settledPage
      var showPlayFeedback by remember { mutableStateOf(false) }

      LaunchedEffect(showPlayFeedback) {
        if (showPlayFeedback) {
          delay(650)
          showPlayFeedback = false
        }
      }

      val renderActionColumn: @Composable (Modifier, Boolean) -> Unit = { colModifier, compact ->
        Column(
          modifier = colModifier,
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp),
        ) {
          val likeScale by
            animateFloatAsState(
              targetValue = if (item.isLiked) 1.18f else 1f,
              animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
              label = "likeScale",
            )
          ShortActionButton(
            icon = Icons.Default.ThumbUp,
            label = formatCompactCount(item.displayLikesCount),
            tint = if (item.isLiked) StreamRed else Color.White,
            iconModifier = Modifier.scale(likeScale),
            compact = compact,
            onClick = { onLikeClick(item.video.id) },
          )
          ShortActionButton(
            icon = Icons.Default.ThumbDown,
            label = "Dislike",
            tint = if (item.isDisliked) Color(0xFF3EA6FF) else Color.White,
            compact = compact,
            onClick = { onDislikeClick(item.video.id) },
          )
          ShortActionButton(
            icon = Icons.AutoMirrored.Filled.Comment,
            label = "Comments",
            tint = Color.White,
            compact = compact,
            onClick = { onCommentClick(item.video.id) },
          )
          ShortActionButton(
            icon = Icons.AutoMirrored.Filled.Reply,
            label = "Share",
            tint = Color.White,
            compact = compact,
            onClick = { onShareClick(item) },
          )
          ShortActionButton(
            icon = Icons.Default.Autorenew,
            label = "Remix",
            tint = Color.White,
            compact = compact,
            onClick = { onShareClick(item) },
          )

          // Rotating sound disc
          Box(
            modifier =
              Modifier
                .size(if (compact) 32.dp else 38.dp)
                .rotate(if (playbackState.isPlaying) discAngle else 0f)
                .clip(RoundedCornerShape(8.dp))
                .border(1.5.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(8.dp)),
          ) {
            VideoThumbnailImage(
              video = item.video,
              contentDescription = "Original sound",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          }
        }
      }

      Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
      ) {
        Row(
          modifier =
            if (isWideOrLandscape) Modifier.fillMaxHeight().padding(vertical = 10.dp)
            else Modifier.fillMaxSize(),
          verticalAlignment = Alignment.Bottom,
          horizontalArrangement = Arrangement.Center,
        ) {
          Box(
            modifier =
              Modifier
                .then(
                  if (isWideOrLandscape) {
                    Modifier
                      .fillMaxHeight()
                      .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                      .widthIn(min = 240.dp, max = 460.dp)
                      .clip(RoundedCornerShape(18.dp))
                  } else {
                    Modifier.fillMaxSize()
                  }
                )
                .pointerInput(item.video.id) {
                  detectTapGestures(
                    onTap = {
                      onTogglePlayPause()
                      showPlayFeedback = true
                    },
                    onDoubleTap = {
                      if (!item.isLiked) onLikeClick(item.video.id)
                    },
                  )
                }
                .testTag("short_page_${item.video.id}"),
          ) {
            // Real video playback surface on active settled page (ExoPlayer or YouTube WebView)
            if (isSettledActivePage) {
              val ytId = item.video.youtubeVideoId
              if (
                playbackState.engineMode != PlaybackEngineMode.EXOPLAYER &&
                  ytId != null &&
                  playbackState.activeYoutubeVideoId == ytId
              ) {
                YouTubeWebPlayer(
                  videoId = ytId,
                  engineMode = playbackState.engineMode,
                  backgroundPlayEnabled = backgroundPlayEnabled,
                  fillViewport = true,
                  playerManager = playerManager,
                  modifier = Modifier.fillMaxSize(),
                )
              } else {
                AndroidView(
                  factory = { ctx ->
                    val view =
                      LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false)
                        as PlayerView
                    view.apply {
                      useController = false
                      resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                      this.player = player
                    }
                  },
                  update = { view ->
                    if (view.player !== player) {
                      view.player = player
                    }
                  },
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }

            // Correct Short thumbnail stays smoothly on top until first frame renders
            if (!isSettledActivePage || !playbackState.hasRenderedFirstFrame) {
              VideoThumbnailImage(
                video = item.video,
                contentDescription = item.video.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
              )
            }

            // Top & Bottom Scrims
            Box(
              modifier =
                Modifier
                  .fillMaxSize()
                  .background(
                    Brush.verticalGradient(
                      colors =
                        listOf(
                          Color.Black.copy(alpha = 0.45f),
                          Color.Transparent,
                          Color.Transparent,
                          Color.Black.copy(alpha = 0.82f),
                        )
                    )
                  )
            )

            // Top Shorts Header + Mute button
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .then(if (isWideOrLandscape) Modifier else Modifier.statusBarsPadding())
                  .padding(horizontal = 14.dp, vertical = 12.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Shorts",
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
              )
              IconButton(
                onClick = onToggleMute,
                modifier =
                  Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .size(40.dp),
              ) {
                Icon(
                  imageVector =
                    if (playbackState.isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                  contentDescription = "Toggle mute",
                  tint = Color.White,
                  modifier = Modifier.size(20.dp),
                )
              }
            }

            // Center Buffering or Play/Pause tap feedback
            if (isSettledActivePage && playbackState.isBuffering && !playbackState.hasRenderedFirstFrame) {
              Box(
                modifier =
                  Modifier
                    .align(Alignment.Center)
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
              ) {
                androidx.compose.material3.CircularProgressIndicator(
                  color = Color.White,
                  strokeWidth = 2.5.dp,
                  modifier = Modifier.size(30.dp),
                )
              }
            } else {
              androidx.compose.animation.AnimatedVisibility(
                visible = showPlayFeedback || !playbackState.isPlaying,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.Center),
              ) {
                Box(
                  modifier =
                    Modifier
                      .size(68.dp)
                      .clip(CircleShape)
                      .background(Color.Black.copy(alpha = 0.55f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector =
                      if (playbackState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(38.dp),
                  )
                }
              }
            }

            if (!isWideOrLandscape) {
              renderActionColumn(
                Modifier
                  .align(Alignment.BottomEnd)
                  .padding(end = 10.dp, bottom = 22.dp),
                isShortViewport,
              )
            }

            // Bottom-left channel + title + sound tag
            Column(
              modifier =
                Modifier
                  .align(Alignment.BottomStart)
                  .padding(
                    start = 14.dp,
                    end = if (isWideOrLandscape) 14.dp else 80.dp,
                    bottom = 20.dp,
                  ),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                ChannelAvatar(
                  channel = item.channel,
                  size = 34.dp,
                  onClick = { onChannelClick(item.channel.id) },
                )
                Text(
                  text = item.channel.handle,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = Color.White,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier =
                    Modifier
                      .weight(1f, fill = false)
                      .clickable { onChannelClick(item.channel.id) },
                )
                Surface(
                  onClick = { onSubscribeClick(item.channel.id) },
                  color =
                    if (item.isSubscribed) Color.White.copy(alpha = 0.22f)
                    else Color.White,
                  shape = RoundedCornerShape(18.dp),
                ) {
                  Text(
                    text = if (item.isSubscribed) "Subscribed" else "Subscribe",
                    color = if (item.isSubscribed) Color.White else Color.Black,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  )
                }
              }

              Text(
                text = item.video.title,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.5.sp),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )

              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.MusicNote,
                  contentDescription = null,
                  tint = Color.White,
                  modifier = Modifier.size(15.dp),
                )
                Text(
                  text = "Original sound • ${item.channel.name}",
                  style = MaterialTheme.typography.labelMedium,
                  color = Color.White.copy(alpha = 0.9f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }

            // Thin red progress bar along bottom edge
            val progress =
              if (playbackState.durationMs > 0L) {
                (playbackState.currentPositionMs.toFloat() / playbackState.durationMs.toFloat())
                  .coerceIn(0f, 1f)
              } else {
                0f
              }
            Box(
              modifier =
                Modifier
                  .align(Alignment.BottomStart)
                  .fillMaxWidth()
                  .height(2.5.dp)
                  .background(Color.White.copy(alpha = 0.2f)),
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

          if (isWideOrLandscape) {
            renderActionColumn(
              Modifier.padding(start = 14.dp, bottom = 8.dp),
              isShortViewport,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ShortActionButton(
  icon: ImageVector,
  label: String,
  tint: Color,
  iconModifier: Modifier = Modifier,
  compact: Boolean = false,
  onClick: () -> Unit,
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier =
      Modifier
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .padding(if (compact) 2.dp else 4.dp),
  ) {
    Box(
      modifier =
        Modifier
          .size(if (compact) 36.dp else 44.dp)
          .clip(CircleShape)
          .background(Color.Black.copy(alpha = 0.35f)),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = tint,
        modifier = iconModifier.size(if (compact) 21.dp else 26.dp),
      )
    }
    Spacer(modifier = Modifier.height(if (compact) 2.dp else 3.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = Color.White,
    )
  }
}
