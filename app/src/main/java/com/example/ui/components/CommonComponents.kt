package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil.request.ImageRequest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.Channel
import com.example.model.MainTab
import com.example.model.VideoItem
import com.example.model.VideoUiState
import com.example.ui.theme.LiveRed
import com.example.ui.theme.StreamRed

fun formatCompactCount(count: Int): String {
  return when {
    count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000f)
    count >= 1_000 -> String.format("%.1fK", count / 1_000f)
    else -> count.toString()
  }
}

fun formatMillis(ms: Long): String {
  val totalSec = (ms / 1000L).coerceAtLeast(0L)
  val hours = totalSec / 3600L
  val minutes = (totalSec % 3600L) / 60L
  val seconds = totalSec % 60L
  return if (hours > 0) {
    String.format("%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format("%d:%02d", minutes, seconds)
  }
}

@Composable
fun StreamTubeBrandLogo(modifier: Modifier = Modifier) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(7.dp),
  ) {
    Box(
      modifier = Modifier.size(width = 32.dp, height = 22.dp),
      contentAlignment = Alignment.Center,
    ) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        drawRoundRect(
          color = StreamRed,
          cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
        )
        val cx = size.width * 0.52f
        val cy = size.height * 0.5f
        val r = size.height * 0.27f
        val path =
          Path().apply {
            moveTo(cx - r * 0.65f, cy - r)
            lineTo(cx + r * 1.05f, cy)
            lineTo(cx - r * 0.65f, cy + r)
            close()
          }
        drawPath(path = path, color = Color.White)
      }
    }
    Text(
      text = "StreamTube",
      style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, letterSpacing = (-0.6).sp),
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
    )
  }
}

@Composable
fun ChannelAvatar(
  channel: Channel,
  size: Dp = 36.dp,
  showUnreadDot: Boolean = false,
  onClick: (() -> Unit)? = null,
) {
  Box(
    modifier =
      Modifier
        .size(size)
        .then(if (onClick != null) Modifier.clip(CircleShape).clickable(onClick = onClick) else Modifier),
    contentAlignment = Alignment.Center,
  ) {
    if (channel.avatarUrl != null) {
      AsyncImage(
        model = channel.avatarUrl,
        contentDescription = channel.name,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().clip(CircleShape),
      )
    } else {
      Box(
        modifier =
          Modifier
            .fillMaxSize()
            .clip(CircleShape)
            .background(
              Brush.linearGradient(
                colors =
                  listOf(
                    Color(channel.avatarColorHex),
                    Color(channel.avatarColorHex).copy(alpha = 0.72f),
                  )
              )
            ),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          text = channel.avatarInitials,
          color = Color.White,
          fontWeight = FontWeight.Bold,
          fontSize = (size.value * 0.36f).sp,
        )
      }
    }
    if (showUnreadDot) {
      Box(
        modifier =
          Modifier
            .align(Alignment.BottomEnd)
            .size(11.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surface)
            .padding(2.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.tertiary)
      )
    }
  }
}

@Composable
fun StreamTubeTopBar(
  unreadNotifications: Int,
  isIncognito: Boolean,
  onCastClick: () -> Unit,
  onNotificationsClick: () -> Unit,
  onSearchClick: () -> Unit,
  onLogoClick: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .statusBarsPadding()
          .height(54.dp)
          .padding(start = 16.dp, end = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.weight(1f).clickable(onClick = onLogoClick),
      ) {
        StreamTubeBrandLogo()
        if (isIncognito) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(8.dp),
          ) {
            Text(
              text = "Incognito",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
          }
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = onCastClick,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("top_cast_button"),
        ) {
          Icon(
            imageVector = Icons.Default.Cast,
            contentDescription = stringResource(R.string.cd_cast),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
        Box {
          IconButton(
            onClick = onNotificationsClick,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("top_notifications_button"),
          ) {
            Icon(
              imageVector =
                if (unreadNotifications > 0) Icons.Default.Notifications
                else Icons.Outlined.Notifications,
              contentDescription = stringResource(R.string.cd_notifications),
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
          if (unreadNotifications > 0) {
            Box(
              modifier =
                Modifier
                  .align(Alignment.TopEnd)
                  .offset(x = (-8).dp, y = 8.dp)
                  .size(16.dp)
                  .clip(CircleShape)
                  .background(StreamRed),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = unreadNotifications.coerceAtMost(9).toString(),
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
              )
            }
          }
        }
        IconButton(
          onClick = onSearchClick,
          modifier = Modifier.minimumInteractiveComponentSize().testTag("top_search_button"),
        ) {
          Icon(
            imageVector = Icons.Default.Search,
            contentDescription = stringResource(R.string.cd_search),
            tint = MaterialTheme.colorScheme.onSurface,
          )
        }
      }
    }
  }
}

@Composable
fun CategoryChipsRow(
  categories: List<String>,
  selectedCategory: String,
  showExploreIcon: Boolean = true,
  onSelectCategory: (String) -> Unit,
  onExploreClick: () -> Unit = {},
) {
  LazyRow(
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    if (showExploreIcon) {
      item {
        Surface(
          onClick = onExploreClick,
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.height(34.dp).testTag("explore_chip"),
        ) {
          Box(
            modifier = Modifier.padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Default.Explore,
              contentDescription = "Explore",
              tint = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }
    items(categories, key = { it }) { category ->
      val selected = category == selectedCategory
      val containerColor by
        animateColorAsState(
          targetValue =
            if (selected) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.surfaceContainerHigh,
          label = "chipBg",
        )
      val textColor by
        animateColorAsState(
          targetValue =
            if (selected) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.onSurface,
          label = "chipFg",
        )
      Surface(
        onClick = { onSelectCategory(category) },
        color = containerColor,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.height(34.dp).testTag("category_chip_$category"),
      ) {
        Box(
          modifier = Modifier.padding(horizontal = 13.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = category,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
fun VideoThumbnailImage(
  video: VideoItem,
  contentDescription: String?,
  contentScale: ContentScale = ContentScale.Crop,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val primaryUrl =
    remember(video.id, video.thumbnailUrl, video.youtubeVideoId, video.userMediaUri) {
      video.thumbnailUrl?.takeIf { it.isNotBlank() }
        ?: video.youtubeVideoId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        ?: video.userMediaUri?.takeIf { it.isNotBlank() }
    }
  val secondaryUrl =
    remember(video.youtubeVideoId) {
      video.youtubeVideoId?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }
    }
  var activeUrl by remember(video.id, primaryUrl) { mutableStateOf(primaryUrl) }

  Box(
    modifier =
      modifier.background(
        Brush.linearGradient(
          colors = listOf(Color(0xFF18181B), Color(0xFF101012)),
        )
      ),
  ) {
    if (activeUrl != null) {
      AsyncImage(
        model =
          remember(activeUrl) {
            ImageRequest.Builder(context)
              .data(activeUrl)
              .crossfade(true)
              .build()
          },
        contentDescription = contentDescription,
        contentScale = contentScale,
        onError = {
          if (secondaryUrl != null && activeUrl != secondaryUrl) {
            activeUrl = secondaryUrl
          }
        },
        modifier = Modifier.fillMaxSize(),
      )
    } else if (video.youtubeVideoId == null && !video.isUserCreated) {
      Image(
        painter = painterResource(id = video.fallbackThumbRes),
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

@Composable
fun VideoThumbnailBox(
  videoState: VideoUiState,
  roundedCorners: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val video = videoState.video
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .aspectRatio(16f / 9f)
        .then(if (roundedCorners) Modifier.clip(RoundedCornerShape(12.dp)) else Modifier)
        .background(Color(0xFF141414)),
  ) {
    VideoThumbnailImage(
      video = video,
      contentDescription = video.title,
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize(),
    )

    // Subtle edge gradient for crisp badge legibility
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .background(
            Brush.verticalGradient(
              colors = listOf(Color.Transparent, Color.Transparent, Color.Black.copy(alpha = 0.38f))
            )
          )
    )

    // Bottom-right duration or LIVE badge
    Surface(
      color = if (video.isLive) LiveRed else Color.Black.copy(alpha = 0.82f),
      shape = RoundedCornerShape(5.dp),
      modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (video.isLive) {
          Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color.White))
        }
        Text(
          text = video.durationText,
          color = Color.White,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        )
      }
    }

    // Watch progress bar
    if (videoState.watchProgressFraction > 0f) {
      Box(
        modifier =
          Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .height(3.dp)
            .background(Color.White.copy(alpha = 0.25f)),
      ) {
        Box(
          modifier =
            Modifier
              .fillMaxWidth(videoState.watchProgressFraction)
              .height(3.dp)
              .background(StreamRed)
        )
      }
    }
  }
}

@Composable
fun VideoFeedCard(
  videoState: VideoUiState,
  onVideoClick: () -> Unit,
  onChannelClick: () -> Unit,
  onMoreClick: () -> Unit,
  roundedCorners: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val video = videoState.video
  val channel = videoState.channel
  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(if (roundedCorners) 12.dp else 0.dp))
        .clickable(onClick = onVideoClick)
        .padding(bottom = 18.dp)
        .testTag("video_card_${video.id}"),
  ) {
    VideoThumbnailBox(videoState = videoState, roundedCorners = roundedCorners)

    Row(
      modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 12.dp),
      verticalAlignment = Alignment.Top,
    ) {
      ChannelAvatar(
        channel = channel,
        size = 38.dp,
        onClick = onChannelClick,
      )
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = video.title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = "${channel.name} • ${video.viewsText} • ${video.publishedAgo}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      IconButton(
        onClick = onMoreClick,
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_more_${video.id}"),
      ) {
        Icon(
          imageVector = Icons.Default.MoreVert,
          contentDescription = stringResource(R.string.cd_more_options),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
fun ShortsShelfSection(
  shorts: List<VideoUiState>,
  onShortClick: (VideoUiState) -> Unit,
  onMoreClick: (VideoUiState) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 18.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier = Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(StreamRed),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Default.Bolt,
          contentDescription = null,
          tint = Color.White,
          modifier = Modifier.size(16.dp),
        )
      }
      Text(
        text = "Shorts",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }

    LazyRow(
      contentPadding = PaddingValues(horizontal = 12.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      items(shorts, key = { it.video.id }) { item ->
        Box(
          modifier =
            Modifier
              .width(156.dp)
              .aspectRatio(9f / 16f)
              .clip(RoundedCornerShape(12.dp))
              .clickable { onShortClick(item) }
              .testTag("short_shelf_card_${item.video.id}"),
        ) {
          VideoThumbnailImage(
            video = item.video,
            contentDescription = item.video.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )

          Box(
            modifier =
              Modifier
                .fillMaxSize()
                .background(
                  Brush.verticalGradient(
                    colors =
                      listOf(
                        Color.Black.copy(alpha = 0.15f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.85f),
                      )
                  )
                )
          )

          IconButton(
            onClick = { onMoreClick(item) },
            modifier = Modifier.align(Alignment.TopEnd).size(36.dp),
          ) {
            Icon(
              imageVector = Icons.Default.MoreVert,
              contentDescription = stringResource(R.string.cd_more_options),
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }

          Column(
            modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = item.video.title,
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = Color.White,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = item.video.viewsText,
              style = MaterialTheme.typography.labelSmall,
              color = Color.White.copy(alpha = 0.85f),
            )
          }
        }
      }
    }
  }
}

@Composable
fun StreamTubeBottomNav(
  currentTab: MainTab,
  isDarkOverlay: Boolean = false,
  onSelectTab: (MainTab) -> Unit,
  onCreateClick: () -> Unit,
) {
  val bgColor = if (isDarkOverlay) Color(0xFF0F0F0F) else MaterialTheme.colorScheme.surface
  val fgColor = if (isDarkOverlay) Color.White else MaterialTheme.colorScheme.onSurface
  val mutedColor =
    if (isDarkOverlay) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
  val dividerColor =
    if (isDarkOverlay) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant

  Column(
    modifier = Modifier.fillMaxWidth().background(bgColor).navigationBarsPadding(),
  ) {
    Box(modifier = Modifier.fillMaxWidth().height(0.8.dp).background(dividerColor))
    Row(
      modifier = Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceAround,
    ) {
      BottomNavItem(
        label = stringResource(R.string.nav_home),
        selected = currentTab == MainTab.HOME,
        icon = if (currentTab == MainTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
        activeColor = fgColor,
        inactiveColor = mutedColor,
        tag = "nav_home",
        onClick = { onSelectTab(MainTab.HOME) },
      )
      BottomNavItem(
        label = stringResource(R.string.nav_shorts),
        selected = currentTab == MainTab.SHORTS,
        icon = if (currentTab == MainTab.SHORTS) Icons.Filled.Bolt else Icons.Outlined.PlayCircle,
        activeColor = fgColor,
        inactiveColor = mutedColor,
        tag = "nav_shorts",
        onClick = { onSelectTab(MainTab.SHORTS) },
      )

      // Center "+" Create Pill Button (Latest YouTube style)
      Box(
        modifier =
          Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onCreateClick)
            .testTag("nav_create"),
        contentAlignment = Alignment.Center,
      ) {
        Box(
          modifier =
            Modifier
              .size(38.dp)
              .clip(CircleShape)
              .background(
                if (isDarkOverlay) Color.White.copy(alpha = 0.14f)
                else MaterialTheme.colorScheme.surfaceContainerHigh
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Default.Add,
            contentDescription = stringResource(R.string.nav_create),
            tint = fgColor,
            modifier = Modifier.size(24.dp),
          )
        }
      }

      BottomNavItem(
        label = stringResource(R.string.nav_subscriptions),
        selected = currentTab == MainTab.SUBSCRIPTIONS,
        icon =
          if (currentTab == MainTab.SUBSCRIPTIONS) Icons.Filled.Subscriptions
          else Icons.Outlined.Subscriptions,
        activeColor = fgColor,
        inactiveColor = mutedColor,
        tag = "nav_subscriptions",
        onClick = { onSelectTab(MainTab.SUBSCRIPTIONS) },
      )

      // "You" Tab with Avatar
      Column(
        modifier =
          Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onSelectTab(MainTab.YOU) }
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("nav_you"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Box(
          modifier =
            Modifier
              .size(24.dp)
              .then(
                if (currentTab == MainTab.YOU)
                  Modifier.border(1.5.dp, fgColor, CircleShape).padding(2.dp)
                else Modifier
              )
              .clip(CircleShape)
              .background(StreamRed),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = "A",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
          )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = stringResource(R.string.nav_you),
          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
          color = if (currentTab == MainTab.YOU) fgColor else mutedColor,
          fontWeight = if (currentTab == MainTab.YOU) FontWeight.SemiBold else FontWeight.Normal,
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
fun StreamTubeNavigationRail(
  currentTab: MainTab,
  isDarkOverlay: Boolean = false,
  onSelectTab: (MainTab) -> Unit,
  onCreateClick: () -> Unit,
) {
  val bgColor = if (isDarkOverlay) Color(0xFF0F0F0F) else MaterialTheme.colorScheme.surface
  val fgColor = if (isDarkOverlay) Color.White else MaterialTheme.colorScheme.onSurface
  val mutedColor =
    if (isDarkOverlay) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
  val dividerColor =
    if (isDarkOverlay) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outlineVariant

  Row(modifier = Modifier.fillMaxHeight().background(bgColor)) {
    NavigationRail(
      containerColor = bgColor,
      contentColor = fgColor,
      modifier =
        Modifier
          .fillMaxHeight()
          .statusBarsPadding()
          .navigationBarsPadding()
          .verticalScroll(rememberScrollState()),
      header = {
        Spacer(modifier = Modifier.height(8.dp))
        FloatingActionButton(
          onClick = onCreateClick,
          containerColor =
            if (isDarkOverlay) Color.White.copy(alpha = 0.16f)
            else MaterialTheme.colorScheme.surfaceContainerHigh,
          contentColor = fgColor,
          elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
          modifier = Modifier.size(48.dp).testTag("rail_create"),
        ) {
          Icon(
            imageVector = Icons.Default.Add,
            contentDescription = stringResource(R.string.nav_create),
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
      },
    ) {
      val itemColors =
        NavigationRailItemDefaults.colors(
          selectedIconColor = fgColor,
          selectedTextColor = fgColor,
          unselectedIconColor = mutedColor,
          unselectedTextColor = mutedColor,
          indicatorColor =
            if (isDarkOverlay) Color.White.copy(alpha = 0.14f)
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        )

      NavigationRailItem(
        selected = currentTab == MainTab.HOME,
        onClick = { onSelectTab(MainTab.HOME) },
        icon = {
          Icon(
            imageVector = if (currentTab == MainTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
            contentDescription = stringResource(R.string.nav_home),
          )
        },
        label = { Text(stringResource(R.string.nav_home), maxLines = 1) },
        colors = itemColors,
        modifier = Modifier.testTag("rail_home"),
      )

      NavigationRailItem(
        selected = currentTab == MainTab.SHORTS,
        onClick = { onSelectTab(MainTab.SHORTS) },
        icon = {
          Icon(
            imageVector =
              if (currentTab == MainTab.SHORTS) Icons.Filled.Bolt else Icons.Outlined.PlayCircle,
            contentDescription = stringResource(R.string.nav_shorts),
          )
        },
        label = { Text(stringResource(R.string.nav_shorts), maxLines = 1) },
        colors = itemColors,
        modifier = Modifier.testTag("rail_shorts"),
      )

      NavigationRailItem(
        selected = currentTab == MainTab.SUBSCRIPTIONS,
        onClick = { onSelectTab(MainTab.SUBSCRIPTIONS) },
        icon = {
          Icon(
            imageVector =
              if (currentTab == MainTab.SUBSCRIPTIONS) Icons.Filled.Subscriptions
              else Icons.Outlined.Subscriptions,
            contentDescription = stringResource(R.string.nav_subscriptions),
          )
        },
        label = { Text(stringResource(R.string.nav_subscriptions), maxLines = 1) },
        colors = itemColors,
        modifier = Modifier.testTag("rail_subscriptions"),
      )

      NavigationRailItem(
        selected = currentTab == MainTab.YOU,
        onClick = { onSelectTab(MainTab.YOU) },
        icon = {
          Box(
            modifier =
              Modifier
                .size(24.dp)
                .then(
                  if (currentTab == MainTab.YOU)
                    Modifier.border(1.5.dp, fgColor, CircleShape).padding(2.dp)
                  else Modifier
                )
                .clip(CircleShape)
                .background(StreamRed),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "A",
              color = Color.White,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
            )
          }
        },
        label = { Text(stringResource(R.string.nav_you), maxLines = 1) },
        colors = itemColors,
        modifier = Modifier.testTag("rail_you"),
      )
    }
    Box(modifier = Modifier.width(0.8.dp).fillMaxHeight().background(dividerColor))
  }
}

@Composable
private fun BottomNavItem(
  label: String,
  selected: Boolean,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  activeColor: Color,
  inactiveColor: Color,
  tag: String,
  onClick: () -> Unit,
) {
  Column(
    modifier =
      Modifier
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 4.dp)
        .testTag(tag),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = label,
      tint = if (selected) activeColor else inactiveColor,
      modifier = Modifier.size(23.dp),
    )
    Spacer(modifier = Modifier.height(2.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
      color = if (selected) activeColor else inactiveColor,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
      maxLines = 1,
    )
  }
}

@Composable
fun VerifiedBadge(modifier: Modifier = Modifier) {
  Icon(
    imageVector = Icons.Default.CheckCircle,
    contentDescription = "Verified channel",
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = modifier.size(14.dp),
  )
}
