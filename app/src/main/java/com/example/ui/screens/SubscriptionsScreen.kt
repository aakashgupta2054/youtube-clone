package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.SampleCatalog
import com.example.model.Channel
import com.example.model.VideoUiState
import com.example.ui.components.CategoryChipsRow
import com.example.ui.components.ChannelAvatar
import com.example.ui.components.VideoFeedCard

@Composable
fun SubscriptionsScreen(
  subscribedChannels: List<Channel>,
  videos: List<VideoUiState>,
  selectedFilter: String,
  bottomContentPadding: Dp,
  onSelectFilter: (String) -> Unit,
  onChannelClick: (String) -> Unit,
  onVideoClick: (VideoUiState) -> Unit,
  onMoreClick: (VideoUiState) -> Unit,
  onShowAllChannelsClick: () -> Unit,
) {
  if (subscribedChannels.isEmpty()) {
    Box(
      modifier = Modifier.fillMaxSize().padding(32.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
          imageVector = Icons.Outlined.Subscriptions,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(64.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
          text = "No subscriptions yet",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
          text = "Subscribe to creators while watching videos to see their latest uploads here.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    return
  }

  @Composable
  fun ChannelsStripHeader() {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        LazyRow(
          modifier = Modifier.weight(1f),
          contentPadding = PaddingValues(horizontal = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          items(subscribedChannels, key = { "sub_ch_${it.id}" }) { channel ->
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              modifier =
                Modifier
                  .width(64.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .clickable { onChannelClick(channel.id) }
                  .padding(vertical = 4.dp),
            ) {
              ChannelAvatar(
                channel = channel,
                size = 52.dp,
                showUnreadDot = true,
              )
              Spacer(modifier = Modifier.height(5.dp))
              Text(
                text = channel.name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        Surface(
          onClick = onShowAllChannelsClick,
          color = MaterialTheme.colorScheme.surface,
          modifier = Modifier.padding(end = 10.dp),
        ) {
          Text(
            text = "All",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp),
          )
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.8.dp)
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isWide = maxWidth >= 600.dp
    if (isWide) {
      val columns = if (maxWidth >= 960.dp) 3 else 2
      LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomContentPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
      ) {
        item(key = "sub_channels_strip", span = { GridItemSpan(columns) }) {
          ChannelsStripHeader()
        }
        item(key = "sub_filters", span = { GridItemSpan(columns) }) {
          CategoryChipsRow(
            categories = SampleCatalog.subscriptionFilters,
            selectedCategory = selectedFilter,
            showExploreIcon = false,
            onSelectCategory = onSelectFilter,
          )
        }
        if (videos.isEmpty()) {
          item(key = "sub_empty", span = { GridItemSpan(columns) }) {
            Box(
              modifier = Modifier.fillMaxWidth().padding(32.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "No videos match \"$selectedFilter\" from your subscriptions.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else {
          items(videos, key = { "sub_grid_${it.video.id}" }) { video ->
            VideoFeedCard(
              videoState = video,
              onVideoClick = { onVideoClick(video) },
              onChannelClick = { onChannelClick(video.channel.id) },
              onMoreClick = { onMoreClick(video) },
              roundedCorners = true,
            )
          }
        }
      }
    } else {
      LazyColumn(
        contentPadding = PaddingValues(bottom = bottomContentPadding),
        modifier = Modifier.fillMaxSize(),
      ) {
        item(key = "sub_channels_strip") { ChannelsStripHeader() }
        item(key = "sub_filters") {
          CategoryChipsRow(
            categories = SampleCatalog.subscriptionFilters,
            selectedCategory = selectedFilter,
            showExploreIcon = false,
            onSelectCategory = onSelectFilter,
          )
        }
        if (videos.isEmpty()) {
          item(key = "sub_empty") {
            Box(
              modifier = Modifier.fillMaxWidth().padding(32.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "No videos match \"$selectedFilter\" from your subscriptions.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else {
          items(videos, key = { "sub_${it.video.id}" }) { video ->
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
