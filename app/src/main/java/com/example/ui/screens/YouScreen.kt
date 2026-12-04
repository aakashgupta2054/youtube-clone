package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.SampleCatalog
import com.example.model.Channel
import com.example.model.PlaylistCategory
import com.example.model.VideoUiState
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.VerifiedBadge
import com.example.ui.components.VideoFeedCard
import com.example.ui.theme.StreamRed

@Composable
fun YouScreen(
  historyVideos: List<VideoUiState>,
  watchLaterVideos: List<VideoUiState>,
  likedVideos: List<VideoUiState>,
  downloadedVideos: List<VideoUiState>,
  userCreatedVideos: List<VideoUiState>,
  isIncognito: Boolean,
  bottomContentPadding: Dp,
  onOpenChannel: (String) -> Unit,
  onOpenPlaylist: (PlaylistCategory) -> Unit,
  onVideoClick: (VideoUiState) -> Unit,
  onOpenThemeSheet: () -> Unit,
  onToggleIncognito: () -> Unit,
) {
  var showWatchStatsDialog by remember { mutableStateOf(false) }

  if (showWatchStatsDialog) {
    AlertDialog(
      onDismissRequest = { showWatchStatsDialog = false },
      title = { Text("Time watched") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Videos watched: ${historyVideos.size}")
          Text("Liked videos: ${likedVideos.size}")
          Text("Saved to Watch later: ${watchLaterVideos.size}")
          Text("Downloaded offline: ${downloadedVideos.size}")
        }
      },
      confirmButton = {
        TextButton(onClick = { showWatchStatsDialog = false }) { Text("Done") }
      },
    )
  }

  Box(
    modifier = Modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      contentPadding = PaddingValues(bottom = bottomContentPadding),
      modifier = Modifier.widthIn(max = 920.dp).fillMaxWidth().fillMaxHeight(),
    ) {
    // Profile Header
    item(key = "you_profile_header") {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clickable { onOpenChannel(SampleCatalog.userChannel.id) }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ChannelAvatar(channel = SampleCatalog.userChannel, size = 66.dp)
        Spacer(modifier = Modifier.width(14.dp))
        Column {
          Text(
            text = SampleCatalog.userChannel.name,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Spacer(modifier = Modifier.height(2.dp))
          Text(
            text = "${SampleCatalog.userChannel.handle}  •  View channel >",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        item {
          QuickActionPill(
            icon = Icons.Default.DarkMode,
            label = "Appearance",
            onClick = onOpenThemeSheet,
          )
        }
        item {
          QuickActionPill(
            icon = Icons.Default.PrivacyTip,
            label = if (isIncognito) "Turn off Incognito" else "Turn on Incognito",
            onClick = onToggleIncognito,
          )
        }
        item {
          QuickActionPill(
            icon = Icons.Default.BarChart,
            label = "Time watched",
            onClick = { showWatchStatsDialog = true },
          )
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
    }

    // History Carousel
    item(key = "you_history") {
      SectionHeaderRow(
        title = stringResource(R.string.watch_history),
        onViewAll = { onOpenPlaylist(PlaylistCategory.HISTORY) },
      )
      if (historyVideos.isEmpty()) {
        Text(
          text = "Videos you watch will appear here.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        )
      } else {
        LazyRow(
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(historyVideos, key = { it.video.id }) { item ->
            CompactHistoryCard(videoState = item, onClick = { onVideoClick(item) })
          }
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
    }

    // Playlists Carousel
    item(key = "you_playlists") {
      SectionHeaderRow(
        title = stringResource(R.string.playlists),
        onViewAll = { onOpenPlaylist(PlaylistCategory.WATCH_LATER) },
      )
      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          PlaylistSummaryCard(
            title = stringResource(R.string.watch_later),
            count = watchLaterVideos.size,
            icon = Icons.Default.WatchLater,
            thumbUrl = watchLaterVideos.firstOrNull()?.video?.let { it.thumbnailUrl ?: it.userMediaUri },
            thumbRes = watchLaterVideos.firstOrNull()?.video?.fallbackThumbRes,
            onClick = { onOpenPlaylist(PlaylistCategory.WATCH_LATER) },
          )
        }
        item {
          PlaylistSummaryCard(
            title = stringResource(R.string.liked_videos),
            count = likedVideos.size,
            icon = Icons.Default.ThumbUp,
            thumbUrl = likedVideos.firstOrNull()?.video?.let { it.thumbnailUrl ?: it.userMediaUri },
            thumbRes = likedVideos.firstOrNull()?.video?.fallbackThumbRes,
            onClick = { onOpenPlaylist(PlaylistCategory.LIKED_VIDEOS) },
          )
        }
        item {
          PlaylistSummaryCard(
            title = "Downloads",
            count = downloadedVideos.size,
            icon = Icons.Default.Download,
            thumbUrl = downloadedVideos.firstOrNull()?.video?.let { it.thumbnailUrl ?: it.userMediaUri },
            thumbRes = downloadedVideos.firstOrNull()?.video?.fallbackThumbRes,
            onClick = { onOpenPlaylist(PlaylistCategory.DOWNLOADS) },
          )
        }
      }
      Spacer(modifier = Modifier.height(10.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }

    // Action Rows
    item(key = "you_rows") {
      YouMenuRow(
        icon = Icons.Default.VideoLibrary,
        title = "Your videos",
        subtitle = "${userCreatedVideos.size} uploaded",
        onClick = { onOpenPlaylist(PlaylistCategory.YOUR_VIDEOS) },
      )
      YouMenuRow(
        icon = Icons.Default.Download,
        title = "Downloads",
        subtitle = "${downloadedVideos.size} videos saved",
        onClick = { onOpenPlaylist(PlaylistCategory.DOWNLOADS) },
      )
      YouMenuRow(
        icon = Icons.Default.History,
        title = "Watch history",
        subtitle = "${historyVideos.size} videos watched",
        onClick = { onOpenPlaylist(PlaylistCategory.HISTORY) },
      )
      YouMenuRow(
        icon = Icons.Default.BarChart,
        title = "Time watched",
        subtitle = "View playback summary",
        onClick = { showWatchStatsDialog = true },
      )
    }
    }
  }
}

@Composable
private fun QuickActionPill(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape = RoundedCornerShape(18.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(16.dp),
      )
      Text(text = label, style = MaterialTheme.typography.labelLarge)
    }
  }
}

@Composable
private fun SectionHeaderRow(title: String, onViewAll: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text = title, style = MaterialTheme.typography.titleLarge)
    OutlinedButton(
      onClick = onViewAll,
      shape = RoundedCornerShape(18.dp),
      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
      modifier = Modifier.height(32.dp),
    ) {
      Text(text = "View all", style = MaterialTheme.typography.labelMedium)
    }
  }
}

@Composable
private fun CompactHistoryCard(videoState: VideoUiState, onClick: () -> Unit) {
  val video = videoState.video
  Column(
    modifier =
      Modifier
        .width(156.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 9f)
          .clip(RoundedCornerShape(10.dp)),
    ) {
      val historyThumb = video.thumbnailUrl ?: video.userMediaUri
      if (historyThumb != null) {
        AsyncImage(
          model = historyThumb,
          contentDescription = video.title,
          placeholder = painterResource(id = video.fallbackThumbRes),
          error = painterResource(id = video.fallbackThumbRes),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Image(
          painter = painterResource(id = video.fallbackThumbRes),
          contentDescription = video.title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
      }
      Box(
        modifier =
          Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth(videoState.watchProgressFraction.coerceAtLeast(0.15f))
            .height(3.dp)
            .background(StreamRed)
      )
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = video.title,
      style = MaterialTheme.typography.titleSmall,
      maxLines = 2,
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
}

@Composable
private fun PlaylistSummaryCard(
  title: String,
  count: Int,
  icon: ImageVector,
  thumbUrl: String?,
  thumbRes: Int?,
  onClick: () -> Unit,
) {
  Column(
    modifier =
      Modifier
        .width(152.dp)
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick),
  ) {
    Box(
      modifier =
        Modifier
          .fillMaxWidth()
          .aspectRatio(16f / 9f)
          .clip(RoundedCornerShape(10.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerHigh),
      contentAlignment = Alignment.Center,
    ) {
      if (thumbUrl != null) {
        AsyncImage(
          model = thumbUrl,
          contentDescription = title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
      } else if (thumbRes != null) {
        Image(
          painter = painterResource(id = thumbRes),
          contentDescription = title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
        )
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
      }
      Icon(
        imageVector = icon,
        contentDescription = title,
        tint = Color.White,
        modifier = Modifier.size(30.dp),
      )
      Surface(
        color = Color.Black.copy(alpha = 0.75f),
        shape = RoundedCornerShape(4.dp),
        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
      ) {
        Text(
          text = "$count",
          color = Color.White,
          style = MaterialTheme.typography.labelSmall,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(6.dp))
    Text(text = title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    Text(
      text = "Private • $count videos",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun YouMenuRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(24.dp),
    )
    Spacer(modifier = Modifier.width(16.dp))
    Column {
      Text(text = title, style = MaterialTheme.typography.bodyLarge)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
fun ChannelDetailScreen(
  channel: Channel,
  channelVideos: List<VideoUiState>,
  isLoading: Boolean = false,
  isSubscribed: Boolean,
  bottomContentPadding: Dp,
  onBack: () -> Unit,
  onToggleSubscribe: () -> Unit,
  onVideoClick: (VideoUiState) -> Unit,
  onMoreClick: (VideoUiState) -> Unit,
) {
  BackHandler(onBack = onBack)

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
  ) {
    val gridColumns =
      when {
        maxWidth >= 960.dp -> 3
        maxWidth >= 600.dp -> 2
        else -> 1
      }

    LazyVerticalGrid(
      columns = GridCells.Fixed(gridColumns),
      contentPadding =
        PaddingValues(
          start = if (gridColumns > 1) 12.dp else 0.dp,
          end = if (gridColumns > 1) 12.dp else 0.dp,
          bottom = bottomContentPadding,
        ),
      horizontalArrangement = Arrangement.spacedBy(if (gridColumns > 1) 12.dp else 0.dp),
      verticalArrangement = Arrangement.spacedBy(if (gridColumns > 1) 12.dp else 0.dp),
      modifier = Modifier.fillMaxSize(),
    ) {
      item(key = "channel_top", span = { GridItemSpan(maxLineSpan) }) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(120.dp)
                .background(
                  Brush.linearGradient(
                    colors =
                      listOf(
                        Color(channel.avatarColorHex),
                        Color(channel.avatarColorHex).copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.surfaceContainer,
                      )
                  )
                ),
          ) {
            IconButton(
              onClick = onBack,
              modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = Color.White,
              )
            }
          }
          Column(
            modifier =
              Modifier
                .widthIn(max = 880.dp)
                .fillMaxWidth()
                .align(Alignment.CenterHorizontally)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              ChannelAvatar(channel = channel, size = 64.dp)
              Spacer(modifier = Modifier.width(14.dp))
              Column {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Text(text = channel.name, style = MaterialTheme.typography.headlineMedium)
                  if (channel.isVerified) VerifiedBadge()
                }
                Text(
                  text = "${channel.handle} • ${channel.subscriberCountText}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            Text(
              text = channel.description,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (channel.id != SampleCatalog.userChannel.id) {
              Surface(
                onClick = onToggleSubscribe,
                color =
                  if (isSubscribed) MaterialTheme.colorScheme.surfaceContainerHigh
                  else MaterialTheme.colorScheme.secondary,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
              ) {
                Box(
                  modifier = Modifier.padding(vertical = 10.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = if (isSubscribed) "Subscribed" else "Subscribe",
                    color =
                      if (isSubscribed) MaterialTheme.colorScheme.onSurface
                      else MaterialTheme.colorScheme.onSecondary,
                    style = MaterialTheme.typography.labelLarge,
                  )
                }
              }
            }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
      }

      if (isLoading && channelVideos.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
          Box(
            modifier = Modifier.fillMaxWidth().padding(40.dp),
            contentAlignment = Alignment.Center,
          ) {
            androidx.compose.material3.CircularProgressIndicator(color = StreamRed)
          }
        }
      } else if (channelVideos.isEmpty()) {
        item(span = { GridItemSpan(maxLineSpan) }) {
          Box(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "No videos uploaded yet.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        items(channelVideos, key = { it.video.id }) { video ->
          VideoFeedCard(
            videoState = video,
            onVideoClick = { onVideoClick(video) },
            onChannelClick = {},
            onMoreClick = { onMoreClick(video) },
          )
        }
      }
    }
  }
}

@Composable
fun PlaylistDetailScreen(
  playlist: PlaylistCategory,
  videos: List<VideoUiState>,
  bottomContentPadding: Dp,
  onBack: () -> Unit,
  onVideoClick: (VideoUiState) -> Unit,
  onChannelClick: (String) -> Unit,
  onMoreClick: (VideoUiState) -> Unit,
) {
  BackHandler(onBack = onBack)

  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .statusBarsPadding(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = stringResource(R.string.cd_back),
        )
      }
      Spacer(modifier = Modifier.width(6.dp))
      Text(text = playlist.title, style = MaterialTheme.typography.titleLarge)
      Spacer(modifier = Modifier.weight(1f))
      if (videos.isNotEmpty()) {
        Surface(
          onClick = { onVideoClick(videos.first()) },
          color = MaterialTheme.colorScheme.onSurface,
          shape = RoundedCornerShape(18.dp),
          modifier = Modifier.padding(end = 10.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Default.PlayArrow,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.surface,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "Play all",
              color = MaterialTheme.colorScheme.surface,
              style = MaterialTheme.typography.labelMedium,
            )
          }
        }
      }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    if (videos.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
          text = "No videos in ${playlist.title} yet.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
        val gridColumns =
          when {
            maxWidth >= 960.dp -> 3
            maxWidth >= 600.dp -> 2
            else -> 1
          }
        LazyVerticalGrid(
          columns = GridCells.Fixed(gridColumns),
          contentPadding =
            PaddingValues(
              start = if (gridColumns > 1) 12.dp else 0.dp,
              end = if (gridColumns > 1) 12.dp else 0.dp,
              top = 8.dp,
              bottom = bottomContentPadding,
            ),
          horizontalArrangement = Arrangement.spacedBy(if (gridColumns > 1) 12.dp else 0.dp),
          verticalArrangement = Arrangement.spacedBy(if (gridColumns > 1) 12.dp else 0.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          items(videos, key = { it.video.id }) { video ->
            VideoFeedCard(
              videoState = video,
              onVideoClick = { onVideoClick(video) },
              onChannelClick = { onChannelClick(video.channel.id) },
              onMoreClick = { onMoreClick(video) },
            )
          }
        }
      }
    }
  }
}
