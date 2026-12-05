package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.data.SampleCatalog
import com.example.model.MainTab
import com.example.model.PlaybackEngineMode
import com.example.model.PlayerDisplayMode
import com.example.model.PlaylistCategory
import com.example.model.VideoUiState
import com.example.ui.components.AllChannelsBottomSheet
import com.example.ui.components.CastDeviceSheet
import com.example.ui.components.CommentsBottomSheet
import com.example.ui.components.CreateContentBottomSheet
import com.example.ui.components.DescriptionBottomSheet
import com.example.ui.components.NotificationsSheet
import com.example.ui.components.PlaybackSettingsSheet
import com.example.ui.components.StreamTubeBottomNav
import com.example.ui.components.StreamTubeNavigationRail
import com.example.ui.components.StreamTubeTopBar
import com.example.ui.components.ThemePickerSheet
import com.example.ui.components.VideoOptionsBottomSheet
import com.example.ui.components.YouTubeSignInDialog
import com.example.ui.components.YouTubeWebPlayer
import com.example.ui.screens.ChannelDetailScreen
import com.example.ui.screens.ExpandedWatchPlayerScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.MiniPlayerBar
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.ShortsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.screens.YouScreen
import com.example.ui.theme.StreamTubeTheme
import com.example.viewmodel.StreamTubeViewModel

class MainActivity : ComponentActivity() {
  private var activeViewModel: StreamTubeViewModel? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val viewModel: StreamTubeViewModel = viewModel()
      activeViewModel = viewModel
      val uiState by viewModel.uiState.collectAsStateWithLifecycle()
      val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()

      val useDark = uiState.themeOverride ?: isSystemInDarkTheme()
      val forceDarkStatusIcons =
        useDark ||
          uiState.currentTab == MainTab.SHORTS ||
          uiState.playerDisplayMode == PlayerDisplayMode.EXPANDED

      SideEffect {
        enableEdgeToEdge(
          statusBarStyle =
            if (forceDarkStatusIcons) {
              SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
              SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
              )
            },
          navigationBarStyle =
            if (forceDarkStatusIcons) {
              SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
            } else {
              SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
              )
            },
        )
      }

      StreamTubeTheme(darkTheme = useDark) {
        StreamTubeApp(
          viewModel = viewModel,
          uiState = uiState,
          playbackState = playbackState,
        )
      }
    }
  }

  override fun onStop() {
    super.onStop()
    if (!isChangingConfigurations) {
      val vm = activeViewModel
      if (vm != null && !vm.uiState.value.backgroundPlayEnabled) {
        vm.playerManager.pause()
      }
    }
  }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun StreamTubeApp(
  viewModel: StreamTubeViewModel,
  uiState: com.example.viewmodel.StreamTubeUiState,
  playbackState: com.example.player.PlaybackState,
) {
  val context = LocalContext.current
  val view = LocalView.current
  val configuration = LocalConfiguration.current
  val snackbarHostState = remember { SnackbarHostState() }
  val player by viewModel.playerManager.playerFlow.collectAsStateWithLifecycle()
  var askedNotificationPermission by remember { mutableStateOf(false) }
  var fillVideoToScreen by remember(uiState.activeVideoId) { mutableStateOf(false) }

  val isExpandedPlayerNow =
    uiState.playerDisplayMode == PlayerDisplayMode.EXPANDED && uiState.activeVideo != null
  val isImmersiveFullscreen = isExpandedPlayerNow && uiState.isFullscreen
  val effectiveFillViewport = isExpandedPlayerNow && fillVideoToScreen

  DisposableEffect(isImmersiveFullscreen) {
    val activity = context as? Activity
    val window = activity?.window
    if (isImmersiveFullscreen && window != null) {
      val controller = WindowCompat.getInsetsController(window, view)
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
      if (configuration.smallestScreenWidthDp < 600) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
      }
    }
    onDispose {
      if (isImmersiveFullscreen && window != null) {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.show(WindowInsetsCompat.Type.systemBars())
        if (configuration.smallestScreenWidthDp < 600) {
          activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
      }
    }
  }

  val currentPlaybackState by rememberUpdatedState(playbackState)
  val currentPlayer by rememberUpdatedState(player)
  val currentBgPlay by rememberUpdatedState(uiState.backgroundPlayEnabled)
  val currentFillViewport by rememberUpdatedState(effectiveFillViewport)

  // Single persistent player surface (ExoPlayer OR YouTube WebView) shared across Expanded & Miniplayer
  val sharedVideoSurface =
    remember(viewModel.playerManager) {
      movableContentOf<Modifier> { surfaceModifier ->
        val pState = currentPlaybackState
        val ytId = pState.activeYoutubeVideoId
        val fillMode = currentFillViewport
        if (pState.engineMode != PlaybackEngineMode.EXOPLAYER && ytId != null) {
          YouTubeWebPlayer(
            videoId = ytId,
            engineMode = pState.engineMode,
            backgroundPlayEnabled = currentBgPlay,
            fillViewport = fillMode,
            playerManager = viewModel.playerManager,
            modifier = surfaceModifier,
          )
        } else {
          val exo = currentPlayer
          val targetResizeMode =
            if (fillMode) AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else AspectRatioFrameLayout.RESIZE_MODE_FIT
          AndroidView(
            factory = { ctx ->
              val playerView =
                LayoutInflater.from(ctx).inflate(R.layout.player_texture_view, null, false)
                  as PlayerView
              playerView.apply {
                useController = false
                resizeMode = targetResizeMode
                this.player = exo
              }
            },
            update = { playerView ->
              if (playerView.player !== exo) {
                playerView.player = exo
              }
              if (playerView.resizeMode != targetResizeMode) {
                playerView.resizeMode = targetResizeMode
              }
            },
            modifier = surfaceModifier,
          )
        }
      }
    }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

  LaunchedEffect(
    playbackState.isPlaying,
    playbackState.isBuffering,
    uiState.backgroundPlayEnabled,
  ) {
    if (
      (playbackState.isPlaying || playbackState.isBuffering) &&
        uiState.backgroundPlayEnabled &&
        !askedNotificationPermission &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    ) {
      askedNotificationPermission = true
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  var showCommentsSheet by remember { mutableStateOf(false) }
  var showDescriptionSheet by remember { mutableStateOf(false) }
  var showCreateSheet by remember { mutableStateOf(false) }
  var showNotificationsSheet by remember { mutableStateOf(false) }
  var showCastSheet by remember { mutableStateOf(false) }
  var showPlaybackSettingsSheet by remember { mutableStateOf(false) }
  var showAllChannelsSheet by remember { mutableStateOf(false) }
  var showThemeSheet by remember { mutableStateOf(false) }
  var showYouTubeSignInDialog by remember { mutableStateOf(false) }
  var moreOptionsVideo by remember { mutableStateOf<VideoUiState?>(null) }

  LaunchedEffect(uiState.snackbarMessage) {
    val msg = uiState.snackbarMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearMessage()
  }

  val hasMiniPlayer = uiState.playerDisplayMode == PlayerDisplayMode.MINI && uiState.activeVideo != null
  val isExpandedPlayer =
    uiState.playerDisplayMode == PlayerDisplayMode.EXPANDED && uiState.activeVideo != null

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
  ) {
    val isWideShell = maxWidth >= 600.dp
    val bottomContentPadding =
      when {
        hasMiniPlayer && isWideShell -> 84.dp
        hasMiniPlayer -> 144.dp
        isWideShell -> 24.dp
        else -> 82.dp
      }
    val isShortsDarkChrome =
      uiState.currentTab == MainTab.SHORTS &&
        !uiState.isSearchOpen &&
        uiState.activeChannelId == null &&
        uiState.activePlaylist == null

    val shellContent: @Composable (Modifier) -> Unit = { shellModifier ->
      Column(modifier = shellModifier) {
        val showMainTopBar =
          !uiState.isSearchOpen &&
            uiState.activeChannelId == null &&
            uiState.activePlaylist == null &&
            uiState.currentTab != MainTab.SHORTS

        if (showMainTopBar) {
          StreamTubeTopBar(
            unreadNotifications = uiState.unreadNotificationCount,
            isIncognito = uiState.incognitoEnabled,
            onCastClick = { showCastSheet = true },
            onNotificationsClick = {
              viewModel.markNotificationsRead()
              showNotificationsSheet = true
            },
            onSearchClick = { viewModel.openSearch() },
            onLogoClick = {
              viewModel.selectTab(MainTab.HOME)
              viewModel.selectCategory("All")
            },
          )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        when {
          uiState.isSearchOpen -> {
            SearchScreen(
              query = uiState.searchQuery,
              searchHistory = uiState.searchHistory,
              searchSuggestions = uiState.searchSuggestions,
              searchResults = uiState.searchResults,
              isSearching = uiState.isSearching,
              isLoadingMore = uiState.isLoadingMoreSearch,
              hasSubmittedSearch = uiState.hasSubmittedSearch,
              searchError = uiState.searchError,
              bottomContentPadding = bottomContentPadding,
              onQueryChange = viewModel::updateSearchQuery,
              onSubmitSearch = viewModel::submitSearch,
              onEditSearch = viewModel::enterSearchEditMode,
              onLoadMore = viewModel::loadMoreSearchResults,
              onRemoveHistory = viewModel::removeSearchHistoryItem,
              onBack = viewModel::closeSearch,
              onVideoClick = { viewModel.openVideo(it.video.id) },
              onChannelClick = viewModel::openChannel,
              onMoreClick = { moreOptionsVideo = it },
            )
          }
          uiState.activeChannelId != null -> {
            val channel =
              uiState.channelsMap[uiState.activeChannelId]
                ?: SampleCatalog.channels.first()
            val channelVideos =
              if (channel.id == SampleCatalog.userChannel.id) {
                uiState.userCreatedVideos
              } else {
                uiState.channelFeedVideos.ifEmpty {
                  uiState.allVideos.filter { it.channel.id == channel.id }
                }
              }
            val isSub = uiState.subscribedChannels.any { it.id == channel.id }
            ChannelDetailScreen(
              channel = channel,
              channelVideos = channelVideos,
              isLoading = uiState.isChannelLoading,
              isSubscribed = isSub,
              bottomContentPadding = bottomContentPadding,
              onBack = viewModel::closeChannel,
              onToggleSubscribe = { viewModel.toggleSubscribe(channel.id) },
              onVideoClick = { viewModel.openVideo(it.video.id) },
              onMoreClick = { moreOptionsVideo = it },
            )
          }
          uiState.activePlaylist != null -> {
            val playlist = uiState.activePlaylist
            val listVideos =
              when (playlist) {
                PlaylistCategory.HISTORY -> uiState.historyVideos
                PlaylistCategory.WATCH_LATER -> uiState.watchLaterVideos
                PlaylistCategory.LIKED_VIDEOS -> uiState.likedVideos
                PlaylistCategory.DOWNLOADS -> uiState.downloadedVideos
                PlaylistCategory.YOUR_VIDEOS -> uiState.userCreatedVideos
              }
            PlaylistDetailScreen(
              playlist = playlist,
              videos = listVideos,
              bottomContentPadding = bottomContentPadding,
              onBack = viewModel::closePlaylist,
              onVideoClick = { viewModel.openVideo(it.video.id) },
              onChannelClick = viewModel::openChannel,
              onMoreClick = { moreOptionsVideo = it },
            )
          }
          else -> {
            when (uiState.currentTab) {
              MainTab.HOME -> {
                HomeScreen(
                  videos = uiState.homeFeedVideos,
                  shorts = uiState.shortsFeed,
                  selectedCategory = uiState.selectedCategory,
                  isLoading = uiState.isHomeLoading,
                  isLoadingMore = uiState.isLoadingMoreHome,
                  errorMessage = uiState.homeError,
                  bottomContentPadding = bottomContentPadding,
                  onSelectCategory = viewModel::selectCategory,
                  onRetry = { viewModel.loadHomeFeed(uiState.selectedCategory) },
                  onLoadMore = viewModel::loadMoreHomeFeed,
                  onVideoClick = { viewModel.openVideo(it.video.id) },
                  onShortClick = { viewModel.openVideo(it.video.id) },
                  onChannelClick = viewModel::openChannel,
                  onMoreClick = { moreOptionsVideo = it },
                  onExploreClick = { viewModel.selectCategory("All") },
                )
              }
              MainTab.SHORTS -> {
                ShortsScreen(
                  shorts = uiState.shortsFeed,
                  activeShortIndex = uiState.activeShortIndex,
                  player = player,
                  playerManager = viewModel.playerManager,
                  playbackState = playbackState,
                  backgroundPlayEnabled = uiState.backgroundPlayEnabled,
                  onPageSelected = { item, index -> viewModel.playShort(item.video.id, index) },
                  onLoadMoreShorts = viewModel::loadMoreShorts,
                  onTogglePlayPause = viewModel.playerManager::togglePlayPause,
                  onToggleMute = viewModel.playerManager::toggleMute,
                  onLikeClick = viewModel::toggleLike,
                  onDislikeClick = viewModel::toggleDislike,
                  onCommentClick = { showCommentsSheet = true },
                  onShareClick = { shareVideo(context, it) },
                  onSubscribeClick = viewModel::toggleSubscribe,
                  onChannelClick = viewModel::openChannel,
                )
              }
              MainTab.SUBSCRIPTIONS -> {
                SubscriptionsScreen(
                  subscribedChannels = uiState.subscribedChannels,
                  videos = uiState.subscriptionFeedVideos,
                  selectedFilter = uiState.selectedSubFilter,
                  bottomContentPadding = bottomContentPadding,
                  onSelectFilter = viewModel::selectSubFilter,
                  onChannelClick = viewModel::openChannel,
                  onVideoClick = { viewModel.openVideo(it.video.id) },
                  onMoreClick = { moreOptionsVideo = it },
                  onShowAllChannelsClick = { showAllChannelsSheet = true },
                )
              }
              MainTab.YOU -> {
                YouScreen(
                  historyVideos = uiState.historyVideos,
                  watchLaterVideos = uiState.watchLaterVideos,
                  likedVideos = uiState.likedVideos,
                  downloadedVideos = uiState.downloadedVideos,
                  userCreatedVideos = uiState.userCreatedVideos,
                  isIncognito = uiState.incognitoEnabled,
                  bottomContentPadding = bottomContentPadding,
                  onOpenChannel = viewModel::openChannel,
                  onOpenPlaylist = viewModel::openPlaylist,
                  onVideoClick = { viewModel.openVideo(it.video.id) },
                  onOpenThemeSheet = { showThemeSheet = true },
                  onToggleIncognito = viewModel::toggleIncognito,
                )
              }
            }
          }
        }
        }

        // Docked Miniplayer + Bottom Navigation Bar (compact)
        if (hasMiniPlayer) {
          uiState.activeVideo?.let { active ->
            MiniPlayerBar(
              videoState = active,
              playbackState = playbackState,
              playerSurface = sharedVideoSurface,
              onExpand = viewModel::expandPlayer,
              onTogglePlayPause = viewModel.playerManager::togglePlayPause,
              onClose = viewModel::closePlayer,
            )
          }
        }

        if (!isWideShell) {
          StreamTubeBottomNav(
            currentTab = uiState.currentTab,
            isDarkOverlay = isShortsDarkChrome,
            onSelectTab = viewModel::selectTab,
            onCreateClick = { showCreateSheet = true },
          )
        }
      }
    }

    if (isWideShell) {
      Row(modifier = Modifier.fillMaxSize()) {
        StreamTubeNavigationRail(
          currentTab = uiState.currentTab,
          isDarkOverlay = isShortsDarkChrome,
          onSelectTab = viewModel::selectTab,
          onCreateClick = { showCreateSheet = true },
        )
        shellContent(Modifier.weight(1f).fillMaxHeight())
      }
    } else {
      shellContent(Modifier.fillMaxSize())
    }

    // Expanded Full Watch Player Overlay
    if (isExpandedPlayer) {
      uiState.activeVideo?.let { active ->
        ExpandedWatchPlayerScreen(
          videoState = active,
          upNextVideos = uiState.upNextVideos,
          comments = uiState.commentsForActiveVideo,
          playbackState = playbackState,
          playerSurface = sharedVideoSurface,
          isFullscreen = uiState.isFullscreen,
          isFillViewport = fillVideoToScreen,
          captionsEnabled = uiState.captionsEnabled,
          autoplayEnabled = uiState.autoplayEnabled,
          onMinimize = viewModel::minimizePlayer,
          onToggleFullscreen = viewModel::toggleFullscreen,
          onSetFillViewport = { fillVideoToScreen = it },
          onTogglePlayPause = viewModel.playerManager::togglePlayPause,
          onSeekTo = viewModel.playerManager::seekTo,
          onSeekBy = viewModel.playerManager::seekBy,
          onNextVideo = { viewModel.playNextVideo() },
          onToggleCaptions = viewModel::toggleCaptions,
          onToggleAutoplay = viewModel::setAutoplay,
          onOpenSettings = { showPlaybackSettingsSheet = true },
          onOpenCast = { showCastSheet = true },
          onOpenDescription = { showDescriptionSheet = true },
          onOpenComments = { showCommentsSheet = true },
          onToggleLike = { viewModel.toggleLike(active.video.id) },
          onToggleDislike = { viewModel.toggleDislike(active.video.id) },
          onShare = { shareVideo(context, active) },
          onToggleDownload = { viewModel.toggleDownload(active.video.id) },
          onToggleWatchLater = { viewModel.toggleWatchLater(active.video.id) },
          onToggleSubscribe = { viewModel.toggleSubscribe(active.channel.id) },
          onToggleBell = { viewModel.toggleBell(active.channel.id) },
          onChannelClick = viewModel::openChannel,
          onUpNextClick = { viewModel.openVideo(it.video.id) },
          onMoreClick = { moreOptionsVideo = it },
          onRetryPlayback = { viewModel.openVideo(active.video.id, preserveDisplayMode = true, pushHistory = false) },
          onSignInToPlay = { showYouTubeSignInDialog = true },
        )
      }
    }

    // Snackbar Host
    SnackbarHost(
      hostState = snackbarHostState,
      modifier =
        Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(
            bottom =
              when {
                hasMiniPlayer && isWideShell -> 76.dp
                hasMiniPlayer -> 132.dp
                isWideShell -> 20.dp
                else -> 70.dp
              }
          ),
    )

    // Bottom Sheets
    if (showCommentsSheet) {
      val targetId = uiState.activeVideoId
      if (targetId != null) {
        CommentsBottomSheet(
          comments = uiState.commentsForActiveVideo,
          likedCommentIds = uiState.likedCommentIds,
          onDismiss = { showCommentsSheet = false },
          onLikeComment = viewModel::toggleCommentLike,
          onPostComment = { text -> viewModel.addComment(targetId, text) },
        )
      }
    }

    if (showDescriptionSheet) {
      uiState.activeVideo?.let { active ->
        DescriptionBottomSheet(
          videoState = active,
          onDismiss = { showDescriptionSheet = false },
          onSeekToChapter = viewModel.playerManager::seekTo,
        )
      }
    }

    moreOptionsVideo?.let { selected ->
      VideoOptionsBottomSheet(
        videoState = selected,
        onDismiss = { moreOptionsVideo = null },
        onToggleWatchLater = { viewModel.toggleWatchLater(selected.video.id) },
        onToggleDownload = { viewModel.toggleDownload(selected.video.id) },
        onShare = { shareVideo(context, selected) },
        onGoToChannel = { viewModel.openChannel(selected.channel.id) },
      )
    }

    if (showPlaybackSettingsSheet) {
      PlaybackSettingsSheet(
        currentSpeed = playbackState.playbackSpeed,
        currentQuality = uiState.videoQuality,
        backgroundPlayEnabled = uiState.backgroundPlayEnabled,
        onDismiss = { showPlaybackSettingsSheet = false },
        onSelectSpeed = { spd ->
          viewModel.playerManager.setSpeed(spd)
          viewModel.showMessage("Playback speed set to ${spd}x")
        },
        onSelectQuality = viewModel::setVideoQuality,
        onToggleBackgroundPlay = viewModel::setBackgroundPlay,
      )
    }

    if (showCreateSheet) {
      CreateContentBottomSheet(
        onDismiss = { showCreateSheet = false },
        onPublishMedia = viewModel::createUserVideo,
      )
    }

    if (showNotificationsSheet) {
      NotificationsSheet(
        notifications = uiState.notifications,
        onDismiss = { showNotificationsSheet = false },
        onNotificationClick = viewModel::openVideo,
      )
    }

    if (showCastSheet) {
      CastDeviceSheet(
        onDismiss = { showCastSheet = false },
        onSelectDevice = { dev -> viewModel.showMessage("Casting to $dev") },
      )
    }

    if (showAllChannelsSheet) {
      AllChannelsBottomSheet(
        channels = SampleCatalog.channels.filter { it.id != SampleCatalog.userChannel.id },
        subscribedIds = uiState.subscribedChannels.map { it.id }.toSet(),
        onDismiss = { showAllChannelsSheet = false },
        onChannelClick = viewModel::openChannel,
        onToggleSubscribe = viewModel::toggleSubscribe,
      )
    }

    if (showThemeSheet) {
      ThemePickerSheet(
        currentOverride = uiState.themeOverride,
        onDismiss = { showThemeSheet = false },
        onSelectTheme = viewModel::setThemeOverride,
      )
    }

    if (showYouTubeSignInDialog) {
      YouTubeSignInDialog(
        videoId = uiState.activeVideo?.video?.youtubeVideoId,
        onDismiss = { showYouTubeSignInDialog = false },
        onSignedIn = {
          showYouTubeSignInDialog = false
          uiState.activeVideoId?.let { activeId ->
            viewModel.openVideo(activeId, preserveDisplayMode = true, pushHistory = false)
          }
        },
      )
    }
  }
}

private fun shareVideo(context: Context, videoState: VideoUiState) {
  val url =
    videoState.video.youtubeVideoId?.let { "https://youtu.be/$it" }
      ?: videoState.video.videoUrl
  val sendIntent =
    Intent().apply {
      action = Intent.ACTION_SEND
      putExtra(
        Intent.EXTRA_TEXT,
        "Watch \"${videoState.video.title}\" by ${videoState.channel.name}: $url",
      )
      type = "text/plain"
    }
  val shareIntent = Intent.createChooser(sendIntent, "Share video")
  context.startActivity(shareIntent)
}
