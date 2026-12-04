package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.data.SampleCatalog
import com.example.model.VideoUiState
import com.example.ui.components.CategoryChipsRow
import com.example.ui.components.ShortsShelfSection
import com.example.ui.components.VideoFeedCard
import com.example.ui.theme.StreamRed

@Composable
fun HomeScreen(
  videos: List<VideoUiState>,
  shorts: List<VideoUiState>,
  selectedCategory: String,
  isLoading: Boolean,
  isLoadingMore: Boolean,
  errorMessage: String?,
  bottomContentPadding: androidx.compose.ui.unit.Dp,
  onSelectCategory: (String) -> Unit,
  onRetry: () -> Unit,
  onLoadMore: () -> Unit,
  onVideoClick: (VideoUiState) -> Unit,
  onShortClick: (VideoUiState) -> Unit,
  onChannelClick: (String) -> Unit,
  onMoreClick: (VideoUiState) -> Unit,
  onExploreClick: () -> Unit,
) {
  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isTabletOrWide = maxWidth >= 600.dp

    if (isLoading && videos.isEmpty()) {
      Column(modifier = Modifier.fillMaxSize()) {
        CategoryChipsRow(
          categories = SampleCatalog.categories,
          selectedCategory = selectedCategory,
          onSelectCategory = onSelectCategory,
          onExploreClick = onExploreClick,
        )
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = StreamRed)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "Loading YouTube videos...",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    } else if (videos.isEmpty()) {
      Column(modifier = Modifier.fillMaxSize()) {
        CategoryChipsRow(
          categories = SampleCatalog.categories,
          selectedCategory = selectedCategory,
          onSelectCategory = onSelectCategory,
          onExploreClick = onExploreClick,
        )
        Box(
          modifier = Modifier.fillMaxSize().padding(32.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Outlined.VideoLibrary,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(56.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = errorMessage ?: "No videos in \"$selectedCategory\" yet",
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
              onClick = onRetry,
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.onSurface,
                  contentColor = MaterialTheme.colorScheme.surface,
                ),
            ) {
              Text("Retry")
            }
          }
        }
      }
    } else if (isTabletOrWide) {
      val columns =
        when {
          maxWidth >= 1240.dp -> 4
          maxWidth >= 900.dp -> 3
          else -> 2
        }
      val gridState = rememberLazyGridState()
      LaunchedEffect(gridState, videos.size) {
        snapshotFlow {
          val info = gridState.layoutInfo
          val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
          lastVisible to info.totalItemsCount
        }.collect { (lastVisible, total) ->
          if (total > 0 && lastVisible >= total - 4) {
            onLoadMore()
          }
        }
      }
      LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = bottomContentPadding),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
      ) {
        item(key = "grid_chips_row", span = { GridItemSpan(columns) }) {
          CategoryChipsRow(
            categories = SampleCatalog.categories,
            selectedCategory = selectedCategory,
            onSelectCategory = onSelectCategory,
            onExploreClick = onExploreClick,
          )
        }
        items(videos.take(columns), key = { "grid_top_${it.video.id}" }) { video ->
          VideoFeedCard(
            videoState = video,
            onVideoClick = { onVideoClick(video) },
            onChannelClick = { onChannelClick(video.channel.id) },
            onMoreClick = { onMoreClick(video) },
            roundedCorners = true,
          )
        }
        if (shorts.isNotEmpty() && selectedCategory == "All") {
          item(key = "grid_shorts_shelf", span = { GridItemSpan(columns) }) {
            ShortsShelfSection(
              shorts = shorts,
              onShortClick = onShortClick,
              onMoreClick = onMoreClick,
            )
          }
        }
        items(videos.drop(columns), key = { "grid_${it.video.id}" }) { video ->
          VideoFeedCard(
            videoState = video,
            onVideoClick = { onVideoClick(video) },
            onChannelClick = { onChannelClick(video.channel.id) },
            onMoreClick = { onMoreClick(video) },
            roundedCorners = true,
          )
        }
        if (isLoadingMore) {
          item(key = "grid_loading_more", span = { GridItemSpan(columns) }) {
            Box(
              modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = StreamRed, modifier = Modifier.size(28.dp))
            }
          }
        }
      }
    } else {
      val listState = rememberLazyListState()
      LaunchedEffect(listState, videos.size) {
        snapshotFlow {
          val info = listState.layoutInfo
          val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
          lastVisible to info.totalItemsCount
        }.collect { (lastVisible, total) ->
          if (total > 0 && lastVisible >= total - 4) {
            onLoadMore()
          }
        }
      }
      LazyColumn(
        state = listState,
        contentPadding = PaddingValues(bottom = bottomContentPadding),
        modifier = Modifier.fillMaxSize(),
      ) {
        item(key = "chips_row") {
          CategoryChipsRow(
            categories = SampleCatalog.categories,
            selectedCategory = selectedCategory,
            onSelectCategory = onSelectCategory,
            onExploreClick = onExploreClick,
          )
        }
        itemsIndexed(videos, key = { _, item -> "home_${item.video.id}" }) { index, video ->
          VideoFeedCard(
            videoState = video,
            onVideoClick = { onVideoClick(video) },
            onChannelClick = { onChannelClick(video.channel.id) },
            onMoreClick = { onMoreClick(video) },
          )
          if (index == 1 && shorts.isNotEmpty() && selectedCategory == "All") {
            ShortsShelfSection(
              shorts = shorts,
              onShortClick = onShortClick,
              onMoreClick = onMoreClick,
            )
          }
        }
        if (isLoadingMore) {
          item(key = "home_loading_more") {
            Box(
              modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = StreamRed, modifier = Modifier.size(28.dp))
            }
          }
        }
      }
    }
  }
}
