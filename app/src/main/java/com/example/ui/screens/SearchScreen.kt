package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.VideoUiState
import com.example.ui.components.VideoFeedCard
import com.example.ui.theme.StreamRed

@Composable
fun SearchScreen(
  query: String,
  searchHistory: List<String>,
  searchSuggestions: List<String>,
  searchResults: List<VideoUiState>,
  isSearching: Boolean,
  isLoadingMore: Boolean,
  hasSubmittedSearch: Boolean,
  searchError: String?,
  bottomContentPadding: Dp,
  onQueryChange: (String) -> Unit,
  onSubmitSearch: (String) -> Unit,
  onEditSearch: () -> Unit,
  onLoadMore: () -> Unit,
  onRemoveHistory: (String) -> Unit,
  onBack: () -> Unit,
  onVideoClick: (VideoUiState) -> Unit,
  onChannelClick: (String) -> Unit,
  onMoreClick: (VideoUiState) -> Unit,
) {
  BackHandler(onBack = onBack)
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  val focusRequester = remember { FocusRequester() }

  LaunchedEffect(Unit) {
    if (!hasSubmittedSearch) {
      focusRequester.requestFocus()
    }
  }

  val trendingTags =
    listOf(
      "Trending songs 2026",
      "Tech reviews",
      "Gaming highlights",
      "Lo-Fi beats",
      "Kotlin Jetpack Compose",
      "Podcasts",
      "Shorts",
    )

  BoxWithConstraints(
    modifier =
      Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .statusBarsPadding(),
  ) {
    val gridColumns =
      when {
        maxWidth >= 1080.dp -> 3
        maxWidth >= 640.dp -> 2
        else -> 1
      }

    Column(modifier = Modifier.fillMaxSize()) {
      // Search Bar Row (centered and bounded on wide screens)
      Row(
        modifier =
          Modifier
            .widthIn(max = 880.dp)
            .fillMaxWidth()
            .align(Alignment.CenterHorizontally)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("search_back_button")) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = stringResource(R.string.cd_back),
        )
      }
      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.weight(1f).height(42.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle =
              MaterialTheme.typography.bodyLarge.copy(
                color = MaterialTheme.colorScheme.onSurface
              ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions =
              KeyboardActions(
                onSearch = {
                  focusManager.clearFocus()
                  keyboardController?.hide()
                  onSubmitSearch(query)
                }
              ),
            decorationBox = { innerTextField ->
              if (query.isEmpty()) {
                Text(
                  text = stringResource(R.string.search_placeholder),
                  style = MaterialTheme.typography.bodyLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              innerTextField()
            },
            modifier =
              Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .onFocusChanged { state ->
                  if (state.isFocused && hasSubmittedSearch) {
                    onEditSearch()
                  }
                }
                .testTag("search_input"),
          )
          if (query.isNotEmpty()) {
            IconButton(
              onClick = {
                onQueryChange("")
                focusRequester.requestFocus()
              },
              modifier = Modifier.size(32.dp),
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
      IconButton(
        onClick = {
          if (query.isNotBlank()) {
            focusManager.clearFocus()
            keyboardController?.hide()
            onSubmitSearch(query)
          }
        },
        modifier = Modifier.testTag("search_submit_button"),
      ) {
        Icon(
          imageVector = Icons.Default.Search,
          contentDescription = "Search",
        )
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    when {
      isSearching -> {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = StreamRed)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
              text = "Searching YouTube for \"$query\"...",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      hasSubmittedSearch && searchResults.isNotEmpty() -> {
        val gridState = rememberLazyGridState()
        LaunchedEffect(gridState, searchResults.size) {
          snapshotFlow {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to info.totalItemsCount
          }.collect { (lastVisible, total) ->
            if (total > 0 && lastVisible >= total - (gridColumns * 3)) {
              onLoadMore()
            }
          }
        }
        LazyVerticalGrid(
          columns = GridCells.Fixed(gridColumns),
          state = gridState,
          contentPadding =
            PaddingValues(
              start = if (gridColumns > 1) 12.dp else 0.dp,
              end = if (gridColumns > 1) 12.dp else 0.dp,
              top = 8.dp,
              bottom = bottomContentPadding,
            ),
          horizontalArrangement = Arrangement.spacedBy(if (gridColumns > 1) 12.dp else 0.dp),
          verticalArrangement = Arrangement.spacedBy(if (gridColumns > 1) 12.dp else 2.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          items(searchResults.distinctBy { it.video.id }, key = { "result_${it.video.id}" }) { video ->
            VideoFeedCard(
              videoState = video,
              onVideoClick = { onVideoClick(video) },
              onChannelClick = { onChannelClick(video.channel.id) },
              onMoreClick = { onMoreClick(video) },
              roundedCorners = gridColumns > 1,
            )
          }
          if (isLoadingMore) {
            item(key = "search_loading_more", span = { GridItemSpan(maxLineSpan) }) {
              Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator(color = StreamRed, modifier = Modifier.size(28.dp))
              }
            }
          }
        }
      }

      hasSubmittedSearch && searchResults.isEmpty() -> {
        Box(
          modifier = Modifier.fillMaxSize().padding(32.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = searchError ?: stringResource(R.string.no_results_title),
              style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.no_results_subtitle),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(onClick = { onSubmitSearch(query) }) {
              Text("Search again")
            }
          }
        }
      }

      query.isNotBlank() -> {
        val matchingHistory =
          searchHistory
            .distinct()
            .filter { it.contains(query.trim(), ignoreCase = true) }
            .take(3)
        val filteredSuggestions =
          searchSuggestions
            .distinct()
            .filter { sug -> matchingHistory.none { it.equals(sug, ignoreCase = true) } }

        LazyColumn(
          contentPadding = PaddingValues(bottom = bottomContentPadding),
          modifier =
            Modifier
              .widthIn(max = 880.dp)
              .fillMaxWidth()
              .fillMaxHeight()
              .align(Alignment.CenterHorizontally),
        ) {
          items(matchingHistory, key = { "match_history_$it" }) { pastQuery ->
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    onSubmitSearch(pastQuery)
                  }
                  .padding(horizontal = 16.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Default.History,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(16.dp))
              Text(
                text = pastQuery,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = { onQueryChange(pastQuery) },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.NorthWest,
                  contentDescription = "Fill query",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }

          items(filteredSuggestions, key = { "suggestion_$it" }) { suggestion ->
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    onSubmitSearch(suggestion)
                  }
                  .padding(horizontal = 16.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(16.dp))
              Text(
                text = suggestion,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = { onQueryChange(suggestion) },
                modifier = Modifier.size(32.dp),
              ) {
                Icon(
                  imageVector = Icons.Default.NorthWest,
                  contentDescription = "Fill query",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }

          if (matchingHistory.isEmpty() && filteredSuggestions.isEmpty()) {
            item(key = "direct_search_row") {
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable {
                      focusManager.clearFocus()
                      keyboardController?.hide()
                      onSubmitSearch(query)
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Default.Search,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                  text = query.trim(),
                  style = MaterialTheme.typography.bodyLarge,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }
      }

      else -> {
        LazyColumn(
          contentPadding = PaddingValues(bottom = bottomContentPadding),
          modifier =
            Modifier
              .widthIn(max = 880.dp)
              .fillMaxWidth()
              .fillMaxHeight()
              .align(Alignment.CenterHorizontally),
        ) {
          if (searchHistory.isNotEmpty()) {
            items(searchHistory.distinct(), key = { "history_$it" }) { pastQuery ->
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable {
                      focusManager.clearFocus()
                      keyboardController?.hide()
                      onSubmitSearch(pastQuery)
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Default.History,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
                Text(
                  text = pastQuery,
                  style = MaterialTheme.typography.bodyLarge,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = { onRemoveHistory(pastQuery) },
                  modifier = Modifier.size(32.dp),
                ) {
                  Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove search item",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }

          item(key = "trending_header") {
            Text(
              text = "Trending searches",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
          }
          items(trendingTags, key = { "trending_$it" }) { tag ->
            Row(
              modifier =
                Modifier
                  .fillMaxWidth()
                  .clickable {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    onSubmitSearch(tag)
                  }
                  .padding(horizontal = 16.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(16.dp))
              Text(text = tag, style = MaterialTheme.typography.bodyLarge)
            }
          }
        }
      }
    }
    }
  }
}
