package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.SampleCatalog
import com.example.data.local.CachedChannelEntity
import com.example.data.local.CachedVideoEntity
import com.example.data.local.SearchHistoryEntity
import com.example.data.local.StreamTubeDatabase
import com.example.data.local.SubscriptionEntity
import com.example.data.local.ThemePreferencesRepository
import com.example.data.local.UserCommentEntity
import com.example.data.local.UserVideoEntity
import com.example.data.local.VideoInteractionEntity
import com.example.data.remote.YouTubeInnerTubeClient
import com.example.model.Channel
import com.example.model.CommentItem
import com.example.model.MainTab
import com.example.model.NotificationItem
import com.example.model.PlayerDisplayMode
import com.example.model.PlaylistCategory
import com.example.model.VideoItem
import com.example.model.VideoUiState
import com.example.player.PlaybackState
import com.example.player.VideoPlayerManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StreamTubeUiState(
  val currentTab: MainTab = MainTab.HOME,
  val selectedCategory: String = "All",
  val selectedSubFilter: String = "All",
  val activeChannelId: String? = null,
  val activePlaylist: PlaylistCategory? = null,
  val isSearchOpen: Boolean = false,
  val searchQuery: String = "",
  val searchHistory: List<String> = emptyList(),
  val searchSuggestions: List<String> = emptyList(),
  val isSearching: Boolean = false,
  val isLoadingMoreSearch: Boolean = false,
  val hasSubmittedSearch: Boolean = false,
  val searchError: String? = null,
  val searchResults: List<VideoUiState> = emptyList(),
  val isHomeLoading: Boolean = true,
  val isLoadingMoreHome: Boolean = false,
  val homeError: String? = null,
  val isChannelLoading: Boolean = false,
  val isLoadingMoreShorts: Boolean = false,
  val allVideos: List<VideoUiState> = emptyList(),
  val homeFeedVideos: List<VideoUiState> = emptyList(),
  val shortsFeed: List<VideoUiState> = emptyList(),
  val subscribedChannels: List<Channel> = emptyList(),
  val subscriptionFeedVideos: List<VideoUiState> = emptyList(),
  val channelFeedVideos: List<VideoUiState> = emptyList(),
  val channelsMap: Map<String, Channel> = emptyMap(),
  val relatedVideos: List<VideoUiState> = emptyList(),
  val activeVideoId: String? = null,
  val playerDisplayMode: PlayerDisplayMode = PlayerDisplayMode.HIDDEN,
  val isFullscreen: Boolean = false,
  val captionsEnabled: Boolean = false,
  val videoQuality: String = "1080p",
  val activeShortIndex: Int = 0,
  val commentsForActiveVideo: List<CommentItem> = emptyList(),
  val likedCommentIds: Set<String> = emptySet(),
  val notifications: List<NotificationItem> = SampleCatalog.notifications,
  val themeOverride: Boolean? = null,
  val autoplayEnabled: Boolean = true,
  val incognitoEnabled: Boolean = false,
  val backgroundPlayEnabled: Boolean = true,
  val snackbarMessage: String? = null,
) {
  val activeVideo: VideoUiState?
    get() = allVideos.firstOrNull { it.video.id == activeVideoId }

  val upNextVideos: List<VideoUiState>
    get() {
      val rel = relatedVideos.filter { !it.video.isShort && it.video.id != activeVideoId }
      if (rel.isNotEmpty()) return rel
      val nonShorts = allVideos.filter { !it.video.isShort }
      val idx = nonShorts.indexOfFirst { it.video.id == activeVideoId }
      return if (idx in 0 until nonShorts.lastIndex) {
        nonShorts.subList(idx + 1, nonShorts.size) + nonShorts.subList(0, idx)
      } else {
        nonShorts.filter { it.video.id != activeVideoId }
      }
    }

  val unreadNotificationCount: Int
    get() = notifications.count { it.isUnread }

  val historyVideos: List<VideoUiState>
    get() =
      allVideos
        .filter { it.lastWatchedAt > 0L }
        .sortedByDescending { it.lastWatchedAt }

  val watchLaterVideos: List<VideoUiState>
    get() = allVideos.filter { it.isWatchLater }

  val likedVideos: List<VideoUiState>
    get() = allVideos.filter { it.isLiked }

  val downloadedVideos: List<VideoUiState>
    get() = allVideos.filter { it.isDownloaded }

  val userCreatedVideos: List<VideoUiState>
    get() = allVideos.filter { it.video.isUserCreated }
}

private data class NavState(
  val tab: MainTab = MainTab.HOME,
  val category: String = "All",
  val subFilter: String = "All",
  val channelId: String? = null,
  val playlist: PlaylistCategory? = null,
  val isSearchOpen: Boolean = false,
  val searchQuery: String = "",
)

private data class PlayerUiOverlayState(
  val activeVideoId: String? = null,
  val displayMode: PlayerDisplayMode = PlayerDisplayMode.HIDDEN,
  val isFullscreen: Boolean = false,
  val captionsEnabled: Boolean = false,
  val videoQuality: String = "1080p",
  val activeShortIndex: Int = 0,
)

private data class RemoteDataSnapshot(
  val homeVideos: List<VideoItem> = emptyList(),
  val isHomeLoading: Boolean = true,
  val isLoadingMoreHome: Boolean = false,
  val homeContinuation: String? = null,
  val homePageIndex: Int = 0,
  val homeError: String? = null,
  val shortsVideos: List<VideoItem> = emptyList(),
  val isLoadingMoreShorts: Boolean = false,
  val shortsContinuation: String? = null,
  val shortsPageIndex: Int = 0,
  val searchResults: List<VideoItem> = emptyList(),
  val searchSuggestions: List<String> = emptyList(),
  val isSearching: Boolean = false,
  val isLoadingMoreSearch: Boolean = false,
  val searchContinuation: String? = null,
  val searchPageIndex: Int = 0,
  val hasSubmittedSearch: Boolean = false,
  val searchError: String? = null,
  val relatedVideos: List<VideoItem> = emptyList(),
  val channelVideos: List<VideoItem> = emptyList(),
  val isChannelLoading: Boolean = false,
  val channels: Map<String, Channel> = emptyMap(),
  val patchedVideos: Map<String, VideoItem> = emptyMap(),
)

private data class DbSnapshot(
  val interactions: List<VideoInteractionEntity>,
  val subs: List<SubscriptionEntity>,
  val comments: List<UserCommentEntity>,
  val searches: List<SearchHistoryEntity>,
  val userVideos: List<UserVideoEntity>,
  val cachedVideos: List<CachedVideoEntity>,
  val cachedChannels: List<CachedChannelEntity>,
)

private data class PrefsSnapshot(
  val themeOverride: Boolean?,
  val autoplayEnabled: Boolean,
  val incognitoEnabled: Boolean,
  val backgroundPlayEnabled: Boolean,
)

class StreamTubeViewModel(application: Application) : AndroidViewModel(application) {
  private val db = StreamTubeDatabase.getInstance(application)
  private val dao = db.streamTubeDao()
  private val prefs = ThemePreferencesRepository(application)
  private val ytClient = YouTubeInnerTubeClient()
  val playerManager = VideoPlayerManager(application)

  val playbackState: StateFlow<PlaybackState> = playerManager.playbackState

  private val navState = MutableStateFlow(NavState())
  private val playerUiState = MutableStateFlow(PlayerUiOverlayState())
  private val remoteState = MutableStateFlow(RemoteDataSnapshot())
  private val likedCommentIds = MutableStateFlow<Set<String>>(emptySet())
  private val notificationsState = MutableStateFlow(SampleCatalog.notifications)
  private val snackbarFlow = MutableStateFlow<String?>(null)

  private var homeLoadJob: Job? = null
  private var homeMoreJob: Job? = null
  private var shortsMoreJob: Job? = null
  private var searchJob: Job? = null
  private var searchMoreJob: Job? = null
  private var suggestionsJob: Job? = null
  private var watchDetailsJob: Job? = null
  private var channelLoadJob: Job? = null
  private val recentlyPlayedIds = mutableListOf<String>()
  private val playBackStack = mutableListOf<String>()

  init {
    seedDefaultSubscriptionsIfNeeded()
    loadHomeFeed("All")
    loadShortsFeed()
    playerManager.onVideoEndedCallback = {
      val state = uiState.value
      if (state.autoplayEnabled && state.playerDisplayMode != PlayerDisplayMode.HIDDEN) {
        playNextVideo()
      }
    }
    playerManager.onNextCallback = {
      playNextVideo()
    }
    playerManager.onPreviousCallback = {
      playPreviousVideo()
    }
  }

  private fun seedDefaultSubscriptionsIfNeeded() {
    viewModelScope.launch {
      SampleCatalog.initialSubscribedIds.forEach { channelId ->
        if (dao.getSubscription(channelId) == null) {
          dao.insertSubscription(SubscriptionEntity(channelId = channelId, bellEnabled = true))
        }
      }
    }
  }

  private val dbBaseFlow =
    combine(
      dao.observeInteractions(),
      dao.observeSubscriptions(),
      dao.observeUserComments(),
      dao.observeSearchHistory(),
      dao.observeUserVideos(),
    ) { interactions, subs, comments, searches, userVideos ->
      listOf(interactions, subs, comments, searches, userVideos)
    }

  private val dbFlow =
    combine(
      dbBaseFlow,
      dao.observeCachedVideos(),
      dao.observeCachedChannels(),
    ) { base, cachedVideos, cachedChannels ->
      @Suppress("UNCHECKED_CAST")
      DbSnapshot(
        interactions = base[0] as List<VideoInteractionEntity>,
        subs = base[1] as List<SubscriptionEntity>,
        comments = base[2] as List<UserCommentEntity>,
        searches = base[3] as List<SearchHistoryEntity>,
        userVideos = base[4] as List<UserVideoEntity>,
        cachedVideos = cachedVideos,
        cachedChannels = cachedChannels,
      )
    }

  private val prefsFlow =
    combine(
      prefs.themeOverride,
      prefs.autoplayEnabled,
      prefs.incognitoEnabled,
      prefs.backgroundPlayEnabled,
    ) { theme, auto, incog, bgPlay ->
      PrefsSnapshot(theme, auto, incog, bgPlay)
    }

  private val miscFlow =
    combine(likedCommentIds, notificationsState, snackbarFlow) { likedC, notifs, snack ->
      Triple(likedC, notifs, snack)
    }

  val uiState: StateFlow<StreamTubeUiState> =
    combine(
      combine(navState, playerUiState) { nav, pUi -> nav to pUi },
      remoteState,
      dbFlow,
      prefsFlow,
      miscFlow,
    ) { navPair, remote, dbSnap, prefTriple, miscTriple ->
      val nav = navPair.first
      val pUi = navPair.second
      val interactionMap = dbSnap.interactions.associateBy { it.videoId }
      val subMap = dbSnap.subs.associateBy { it.channelId }

      val cachedChannelModels =
        dbSnap.cachedChannels.associate { cc ->
          cc.id to
            Channel(
              id = cc.id,
              name = cc.name,
              handle = cc.handle,
              subscriberCountText = cc.subscriberCountText,
              avatarColorHex = cc.avatarColorHex,
              avatarInitials = cc.avatarInitials,
              avatarUrl = cc.avatarUrl,
              isVerified = cc.isVerified,
              description = cc.description,
            )
        }
      val sampleChannelModels = SampleCatalog.channels.associateBy { it.id }
      val channelMap = sampleChannelModels + cachedChannelModels + remote.channels

      val mappedUserVideos =
        dbSnap.userVideos.map { uv ->
          VideoItem(
            id = uv.id,
            title = uv.title,
            channelId = SampleCatalog.userChannel.id,
            category = uv.category,
            viewsText = "Just now • 0 views",
            publishedAgo = "Just now",
            durationText = if (uv.isShort) "0:15" else "0:30",
            durationSec = if (uv.isShort) 15 else 30,
            isShort = uv.isShort,
            fallbackThumbRes = R.drawable.img_thumb_tech_1796290841528,
            fallbackRawRes = R.raw.sample_tech,
            accentColorHex = 0xFFFF0033,
            videoUrl = uv.mediaUri,
            description = uv.description.ifBlank { "Uploaded from device on StreamTube." },
            baseLikes = 1,
            isUserCreated = true,
            userMediaUri = uv.mediaUri,
          )
        }

      val mappedCachedVideos =
        dbSnap.cachedVideos.map { cv ->
          VideoItem(
            id = cv.id,
            title = cv.title,
            channelId = cv.channelId,
            category = cv.category,
            viewsText = cv.viewsText,
            publishedAgo = cv.publishedAgo,
            durationText = cv.durationText,
            durationSec = cv.durationSec,
            isLive = cv.isLive,
            isShort = cv.isShort,
            fallbackThumbRes = R.drawable.img_thumb_tech_1796290841528,
            fallbackRawRes = R.raw.sample_tech,
            accentColorHex = 0xFFFF0033,
            videoUrl =
              cv.youtubeVideoId?.let { "https://www.youtube.com/watch?v=$it" } ?: "",
            youtubeVideoId = cv.youtubeVideoId,
            thumbnailUrl = cv.thumbnailUrl,
            description = cv.description,
            baseLikes = 1200,
          )
        }

      fun toUiState(rawVideo: VideoItem): VideoUiState {
        val video = remote.patchedVideos[rawVideo.id] ?: rawVideo
        val ch =
          channelMap[video.channelId]
            ?: Channel(
              id = video.channelId,
              name = "YouTube Creator",
              handle = "@creator",
              subscriberCountText = "YouTube Channel",
              avatarColorHex = 0xFFE53935L,
              avatarInitials = "YT",
            )
        val inter = interactionMap[video.id]
        val sub = subMap[ch.id]
        val duration = video.durationSec.coerceAtLeast(1)
        val progress =
          if (inter != null && inter.watchProgressSec > 0) {
            (inter.watchProgressSec.toFloat() / duration.toFloat()).coerceIn(0.05f, 1f)
          } else {
            0f
          }
        return VideoUiState(
          video = video,
          channel = ch,
          isLiked = inter?.isLiked ?: false,
          isDisliked = inter?.isDisliked ?: false,
          isWatchLater = inter?.isWatchLater ?: false,
          isDownloaded = inter?.isDownloaded ?: false,
          isSubscribed = sub != null,
          isBellEnabled = sub?.bellEnabled ?: false,
          watchProgressFraction = progress,
          lastWatchedAt = inter?.lastWatchedAt ?: 0L,
        )
      }

      val activeHomeRaw =
        if (remote.homeVideos.isNotEmpty()) {
          mappedUserVideos.filter { !it.isShort } + remote.homeVideos
        } else if (!remote.isHomeLoading) {
          mappedUserVideos.filter { !it.isShort } +
            SampleCatalog.videos.filter { v ->
              !v.isShort &&
                (nav.category == "All" ||
                  (nav.category == "Live" && v.isLive) ||
                  v.category.equals(nav.category, ignoreCase = true))
            }
        } else {
          mappedUserVideos.filter { !it.isShort }
        }

      val homeVideoUi = activeHomeRaw.distinctBy { it.id }.map(::toUiState)

      val activeShortsRaw =
        if (remote.shortsVideos.isNotEmpty()) {
          mappedUserVideos.filter { it.isShort } + remote.shortsVideos
        } else {
          mappedUserVideos.filter { it.isShort } + SampleCatalog.videos.filter { it.isShort }
        }
      val shortsUi = activeShortsRaw.distinctBy { it.id }.map(::toUiState)

      val searchUi = remote.searchResults.distinctBy { it.id }.map(::toUiState)
      val relatedUi = remote.relatedVideos.distinctBy { it.id }.map(::toUiState)
      val channelFeedUi = remote.channelVideos.distinctBy { it.id }.map(::toUiState)

      val combinedAllMap = linkedMapOf<String, VideoUiState>()
      (homeVideoUi + shortsUi + searchUi + relatedUi + channelFeedUi +
          remote.patchedVideos.values.map(::toUiState) +
          mappedCachedVideos.map(::toUiState) + SampleCatalog.videos.map(::toUiState))
        .forEach { item -> combinedAllMap.putIfAbsent(item.video.id, item) }
      val allVideoUi = combinedAllMap.values.toList()

      val subscribedChans =
        dbSnap.subs.mapNotNull { sub -> channelMap[sub.channelId] }.distinctBy { it.id }

      val subFeed =
        allVideoUi.filter { v ->
          subMap.containsKey(v.channel.id) &&
            when (nav.subFilter) {
              "Shorts" -> v.video.isShort
              "Videos" -> !v.video.isShort && !v.video.isLive
              "Live" -> v.video.isLive
              "Today" ->
                v.video.publishedAgo.contains("hour", true) ||
                  v.video.publishedAgo.contains("minute", true) ||
                  v.video.isLive ||
                  v.video.isUserCreated
              "Unwatched" -> v.lastWatchedAt == 0L
              else -> true
            }
        }

      val activeId = pUi.activeVideoId
      val userCommentsForVideo =
        dbSnap.comments
          .filter { it.videoId == activeId }
          .map { uc ->
            CommentItem(
              id = "uc_${uc.id}",
              videoId = uc.videoId,
              authorName = SampleCatalog.userChannel.handle,
              authorInitials = SampleCatalog.userChannel.avatarInitials,
              authorColorHex = SampleCatalog.userChannel.avatarColorHex,
              text = uc.text,
              timeAgo = "Just now",
              likesCount = 0,
              isUserComment = true,
            )
          }
      val sampleCommentsForVideo = SampleCatalog.initialComments.filter { it.videoId == activeId }

      StreamTubeUiState(
        currentTab = nav.tab,
        selectedCategory = nav.category,
        selectedSubFilter = nav.subFilter,
        activeChannelId = nav.channelId,
        activePlaylist = nav.playlist,
        isSearchOpen = nav.isSearchOpen,
        searchQuery = nav.searchQuery,
        searchHistory = dbSnap.searches.map { it.query },
        searchSuggestions = remote.searchSuggestions,
        isSearching = remote.isSearching,
        isLoadingMoreSearch = remote.isLoadingMoreSearch,
        hasSubmittedSearch = remote.hasSubmittedSearch,
        searchError = remote.searchError,
        searchResults = searchUi,
        isHomeLoading = remote.isHomeLoading,
        isLoadingMoreHome = remote.isLoadingMoreHome,
        homeError = remote.homeError,
        isChannelLoading = remote.isChannelLoading,
        isLoadingMoreShorts = remote.isLoadingMoreShorts,
        allVideos = allVideoUi,
        homeFeedVideos = homeVideoUi,
        shortsFeed = shortsUi,
        subscribedChannels = subscribedChans,
        subscriptionFeedVideos = subFeed,
        channelFeedVideos = channelFeedUi,
        channelsMap = channelMap,
        relatedVideos = relatedUi,
        activeVideoId = pUi.activeVideoId,
        playerDisplayMode = pUi.displayMode,
        isFullscreen = pUi.isFullscreen,
        captionsEnabled = pUi.captionsEnabled,
        videoQuality = pUi.videoQuality,
        activeShortIndex = pUi.activeShortIndex,
        commentsForActiveVideo = userCommentsForVideo + sampleCommentsForVideo,
        likedCommentIds = miscTriple.first,
        notifications = miscTriple.second,
        themeOverride = prefTriple.themeOverride,
        autoplayEnabled = prefTriple.autoplayEnabled,
        incognitoEnabled = prefTriple.incognitoEnabled,
        backgroundPlayEnabled = prefTriple.backgroundPlayEnabled,
        snackbarMessage = miscTriple.third,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.Eagerly,
      initialValue = StreamTubeUiState(),
    )

  fun loadHomeFeed(category: String) {
    homeLoadJob?.cancel()
    homeMoreJob?.cancel()
    homeLoadJob =
      viewModelScope.launch {
        remoteState.update {
          it.copy(
            isHomeLoading = true,
            isLoadingMoreHome = false,
            homeContinuation = null,
            homePageIndex = 0,
            homeError = null,
          )
        }
        val result = ytClient.fetchHomeFeed(category)
        if (result.videos.isNotEmpty()) {
          val newChannelMap = result.channels.associateBy { it.id }
          remoteState.update {
            it.copy(
              homeVideos = result.videos,
              isHomeLoading = false,
              homeContinuation = result.continuationToken,
              homePageIndex = 0,
              homeError = null,
              channels = it.channels + newChannelMap,
            )
          }
        } else {
          remoteState.update {
            it.copy(
              isHomeLoading = false,
              homeError = "Could not load YouTube feed. Check your internet connection.",
            )
          }
        }
      }
  }

  fun loadMoreHomeFeed() {
    val snap = remoteState.value
    if (snap.isHomeLoading || snap.isLoadingMoreHome || homeMoreJob?.isActive == true) return
    val category = navState.value.category
    val page = snap.homePageIndex
    val discoveryQueries =
      if (category.equals("All", true) || category.equals("New to you", true)) {
        listOf(
          "viral videos 2026",
          "popular music videos",
          "comedy sketches",
          "science documentary 4k",
          "sports highlights",
          "official movie trailers 2026",
          "tech gadgets unboxing",
          "trending podcasts",
          "gaming walkthrough",
        )
      } else {
        listOf(
          "$category popular 2026",
          "$category latest uploads",
          "$category highlights",
          "best $category videos",
        )
      }
    val fallbackQuery = discoveryQueries[page % discoveryQueries.size]
    homeMoreJob =
      viewModelScope.launch {
        remoteState.update { it.copy(isLoadingMoreHome = true) }
        var result =
          ytClient.fetchMoreSearchOrFeed(
            continuationToken = snap.homeContinuation,
            fallbackQuery = fallbackQuery,
            category = category,
            forceShorts = false,
          )
        val existingIds = remoteState.value.homeVideos.map { it.id }.toSet()
        var fresh = result.videos.filter { !it.isShort && !existingIds.contains(it.id) }
        if (fresh.isEmpty()) {
          val altQuery = discoveryQueries[(page + 1) % discoveryQueries.size]
          result =
            ytClient.fetchMoreSearchOrFeed(
              continuationToken = null,
              fallbackQuery = altQuery,
              category = category,
              forceShorts = false,
            )
          fresh = result.videos.filter { !it.isShort && !existingIds.contains(it.id) }
        }
        remoteState.update { cur ->
          cur.copy(
            homeVideos = (cur.homeVideos + fresh).distinctBy { it.id },
            homeContinuation = result.continuationToken,
            homePageIndex = cur.homePageIndex + 1,
            isLoadingMoreHome = false,
            channels = cur.channels + result.channels.associateBy { it.id },
          )
        }
      }
  }

  private fun loadShortsFeed() {
    viewModelScope.launch {
      val result = ytClient.fetchShortsFeed()
      if (result.videos.isNotEmpty()) {
        val newChannelMap = result.channels.associateBy { it.id }
        remoteState.update {
          it.copy(
            shortsVideos = result.videos,
            shortsContinuation = result.continuationToken,
            shortsPageIndex = 0,
            channels = it.channels + newChannelMap,
          )
        }
      }
    }
  }

  fun loadMoreShorts() {
    val snap = remoteState.value
    if (snap.isLoadingMoreShorts || shortsMoreJob?.isActive == true) return
    val page = snap.shortsPageIndex
    val queries =
      listOf(
        "#shorts viral 2026",
        "#shorts music dance",
        "#shorts funny comedy",
        "#shorts gaming moments",
        "#shorts cricket sports",
        "#shorts tech facts",
        "#shorts cooking food",
        "#shorts motivation",
      )
    val fallbackQuery = queries[page % queries.size]
    shortsMoreJob =
      viewModelScope.launch {
        remoteState.update { it.copy(isLoadingMoreShorts = true) }
        var result =
          ytClient.fetchMoreSearchOrFeed(
            continuationToken = snap.shortsContinuation,
            fallbackQuery = fallbackQuery,
            category = "Shorts",
            forceShorts = true,
          )
        val existingIds = remoteState.value.shortsVideos.map { it.id }.toSet()
        var fresh = result.videos.map { it.copy(isShort = true) }.filter { !existingIds.contains(it.id) }
        if (fresh.isEmpty()) {
          val altQuery = queries[(page + 1) % queries.size]
          result =
            ytClient.fetchMoreSearchOrFeed(
              continuationToken = null,
              fallbackQuery = altQuery,
              category = "Shorts",
              forceShorts = true,
            )
          fresh = result.videos.map { it.copy(isShort = true) }.filter { !existingIds.contains(it.id) }
        }
        remoteState.update { cur ->
          cur.copy(
            shortsVideos = (cur.shortsVideos + fresh).distinctBy { it.id },
            shortsContinuation = result.continuationToken,
            shortsPageIndex = cur.shortsPageIndex + 1,
            isLoadingMoreShorts = false,
            channels = cur.channels + result.channels.associateBy { it.id },
          )
        }
      }
  }

  fun selectTab(tab: MainTab) {
    if (tab == MainTab.SHORTS && playerUiState.value.displayMode == PlayerDisplayMode.EXPANDED) {
      playerUiState.update { it.copy(displayMode = PlayerDisplayMode.MINI, isFullscreen = false) }
    }
    if (tab == MainTab.SHORTS) {
      val shorts = uiState.value.shortsFeed
      val idx = playerUiState.value.activeShortIndex.coerceIn(0, (shorts.size - 1).coerceAtLeast(0))
      shorts.getOrNull(idx)?.let { playShort(it.video.id, idx) }
    } else if (navState.value.tab == MainTab.SHORTS && playerUiState.value.displayMode == PlayerDisplayMode.HIDDEN) {
      playerManager.pause()
    }
    navState.update {
      it.copy(tab = tab, channelId = null, playlist = null, isSearchOpen = false)
    }
  }

  fun selectCategory(category: String) {
    navState.update { it.copy(category = category) }
    loadHomeFeed(category)
  }

  fun selectSubFilter(filter: String) {
    navState.update { it.copy(subFilter = filter) }
  }

  fun openSearch() {
    navState.update { it.copy(isSearchOpen = true) }
  }

  fun closeSearch() {
    navState.update { it.copy(isSearchOpen = false) }
  }

  fun updateSearchQuery(query: String) {
    val changed = query != navState.value.searchQuery
    navState.update { it.copy(searchQuery = query) }
    if (query.isBlank()) {
      suggestionsJob?.cancel()
      remoteState.update {
        it.copy(
          searchSuggestions = emptyList(),
          searchResults = emptyList(),
          hasSubmittedSearch = false,
          isSearching = false,
          searchError = null,
        )
      }
      return
    }
    if (changed) {
      remoteState.update {
        it.copy(
          hasSubmittedSearch = false,
          isSearching = false,
          searchError = null,
        )
      }
    }
    suggestionsJob?.cancel()
    suggestionsJob =
      viewModelScope.launch {
        delay(120L)
        val suggestions = ytClient.fetchSearchSuggestions(query)
        remoteState.update { it.copy(searchSuggestions = suggestions) }
      }
  }

  fun enterSearchEditMode() {
    val q = navState.value.searchQuery.trim()
    remoteState.update {
      it.copy(
        hasSubmittedSearch = false,
        isSearching = false,
        searchError = null,
      )
    }
    if (q.isNotEmpty()) {
      suggestionsJob?.cancel()
      suggestionsJob =
        viewModelScope.launch {
          val suggestions = ytClient.fetchSearchSuggestions(q)
          remoteState.update { it.copy(searchSuggestions = suggestions) }
        }
    }
  }

  fun submitSearch(query: String) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return
    navState.update { it.copy(searchQuery = trimmed) }
    if (!uiState.value.incognitoEnabled) {
      viewModelScope.launch {
        dao.upsertSearchHistory(SearchHistoryEntity(query = trimmed))
      }
    }
    suggestionsJob?.cancel()
    searchJob?.cancel()
    searchMoreJob?.cancel()
    searchJob =
      viewModelScope.launch {
        remoteState.update {
          it.copy(
            isSearching = true,
            isLoadingMoreSearch = false,
            searchContinuation = null,
            searchPageIndex = 0,
            hasSubmittedSearch = true,
            searchError = null,
          )
        }
        val result = ytClient.searchVideos(trimmed)
        if (result.videos.isNotEmpty()) {
          val newChannelMap = result.channels.associateBy { it.id }
          remoteState.update {
            it.copy(
              searchResults = result.videos,
              searchContinuation = result.continuationToken,
              searchPageIndex = 0,
              isSearching = false,
              searchError = null,
              channels = it.channels + newChannelMap,
            )
          }
        } else {
          remoteState.update {
            it.copy(
              searchResults = emptyList(),
              searchContinuation = null,
              isSearching = false,
              searchError = "No YouTube results returned. Check connection and try again.",
            )
          }
        }
      }
  }

  fun loadMoreSearchResults() {
    val query = navState.value.searchQuery.trim()
    val snap = remoteState.value
    if (query.isEmpty() || snap.isSearching || snap.isLoadingMoreSearch || searchMoreJob?.isActive == true) {
      return
    }
    val nextPage = snap.searchPageIndex + 1
    searchMoreJob =
      viewModelScope.launch {
        remoteState.update { it.copy(isLoadingMoreSearch = true) }
        val result =
          ytClient.fetchMoreSearchOrFeed(
            continuationToken = snap.searchContinuation,
            fallbackQuery = "$query ${listOf("latest", "full video", "trending", "hd")[nextPage % 4]}",
            category = "Search",
            forceShorts = false,
          )
        remoteState.update { cur ->
          cur.copy(
            searchResults = (cur.searchResults + result.videos).distinctBy { it.id },
            searchContinuation = result.continuationToken,
            searchPageIndex = cur.searchPageIndex + 1,
            isLoadingMoreSearch = false,
            channels = cur.channels + result.channels.associateBy { it.id },
          )
        }
      }
  }

  fun removeSearchHistoryItem(query: String) {
    viewModelScope.launch { dao.deleteSearchHistory(query) }
  }

  fun openChannel(channelId: String) {
    if (playerUiState.value.displayMode == PlayerDisplayMode.EXPANDED) {
      playerUiState.update { it.copy(displayMode = PlayerDisplayMode.MINI, isFullscreen = false) }
    }
    navState.update { it.copy(channelId = channelId, playlist = null, isSearchOpen = false) }
    val channel = uiState.value.channelsMap[channelId] ?: return
    if (channelId == SampleCatalog.userChannel.id) {
      remoteState.update { it.copy(channelVideos = emptyList(), isChannelLoading = false) }
      return
    }
    channelLoadJob?.cancel()
    channelLoadJob =
      viewModelScope.launch {
        remoteState.update { it.copy(isChannelLoading = true, channelVideos = emptyList()) }
        val res = ytClient.fetchChannelVideos(channel)
        remoteState.update {
          it.copy(
            channelVideos = res.videos,
            isChannelLoading = false,
            channels = it.channels + res.channels.associateBy { c -> c.id },
          )
        }
      }
  }

  fun closeChannel() {
    navState.update { it.copy(channelId = null) }
  }

  fun openPlaylist(playlist: PlaylistCategory) {
    navState.update { it.copy(playlist = playlist, channelId = null) }
  }

  fun closePlaylist() {
    navState.update { it.copy(playlist = null) }
  }

  fun playNextVideo() {
    val state = uiState.value
    val next =
      state.upNextVideos.firstOrNull { !recentlyPlayedIds.contains(it.video.id) }
        ?: state.upNextVideos.firstOrNull()
    if (next != null) {
      openVideo(next.video.id, preserveDisplayMode = true)
    }
  }

  fun playPreviousVideo() {
    if (playBackStack.size >= 2) {
      playBackStack.removeAt(playBackStack.lastIndex)
      val prevId = playBackStack.last()
      if (uiState.value.allVideos.any { it.video.id == prevId }) {
        openVideo(prevId, preserveDisplayMode = true, pushHistory = false)
        return
      }
    }
    playerManager.seekTo(0L)
    if (!playbackState.value.isPlaying) {
      playerManager.togglePlayPause()
    }
  }

  fun openVideo(
    videoId: String,
    preserveDisplayMode: Boolean = false,
    pushHistory: Boolean = true,
  ) {
    val target = uiState.value.allVideos.firstOrNull { it.video.id == videoId } ?: return
    if (target.video.isShort) {
      val shortIndex = uiState.value.shortsFeed.indexOfFirst { it.video.id == videoId }.coerceAtLeast(0)
      navState.update {
        it.copy(tab = MainTab.SHORTS, isSearchOpen = false, channelId = null, playlist = null)
      }
      playShort(videoId, shortIndex)
      return
    }

    recentlyPlayedIds.remove(videoId)
    recentlyPlayedIds.add(videoId)
    if (recentlyPlayedIds.size > 25) {
      recentlyPlayedIds.removeAt(0)
    }
    if (pushHistory && playBackStack.lastOrNull() != videoId) {
      playBackStack.add(videoId)
      if (playBackStack.size > 30) {
        playBackStack.removeAt(0)
      }
    }
    remoteState.update {
      it.copy(
        relatedVideos = emptyList(),
        channels = it.channels + (target.channel.id to target.channel),
        patchedVideos = it.patchedVideos + (target.video.id to target.video),
      )
    }

    playerUiState.update { cur ->
      val nextDisplayMode =
        if (preserveDisplayMode && cur.displayMode != PlayerDisplayMode.HIDDEN) {
          cur.displayMode
        } else {
          PlayerDisplayMode.EXPANDED
        }
      cur.copy(
        activeVideoId = videoId,
        displayMode = nextDisplayMode,
        isFullscreen = if (nextDisplayMode == PlayerDisplayMode.MINI) false else cur.isFullscreen,
      )
    }
    if (!preserveDisplayMode) {
      navState.update { it.copy(isSearchOpen = false) }
    }

    playerManager.playMedia(
      urlOrUri = target.video.videoUrl,
      youtubeVideoId = target.video.youtubeVideoId,
      title = target.video.title,
      artist = target.channel.name,
      artworkThumbRes = if (target.video.youtubeVideoId != null) null else target.video.fallbackThumbRes,
      artworkUrl = target.video.thumbnailUrl,
      loop = false,
    )
    cacheVideoAndChannel(target)
    recordWatchHistory(videoId)

    val ytId = target.video.youtubeVideoId
    if (ytId != null) {
      loadWatchDetailsForVideo(target, ytId)
    }
  }

  fun playShort(videoId: String, index: Int) {
    val target = uiState.value.allVideos.firstOrNull { it.video.id == videoId } ?: return
    playerUiState.update {
      it.copy(
        activeShortIndex = index,
        activeVideoId = videoId,
        displayMode = PlayerDisplayMode.HIDDEN,
      )
    }
    playerManager.playMedia(
      urlOrUri = target.video.videoUrl,
      youtubeVideoId = target.video.youtubeVideoId,
      title = target.video.title,
      artist = target.channel.name,
      artworkThumbRes = if (target.video.youtubeVideoId != null) null else target.video.fallbackThumbRes,
      artworkUrl = target.video.thumbnailUrl,
      loop = true,
    )
    cacheVideoAndChannel(target)
    recordWatchHistory(videoId)

    val ytId = target.video.youtubeVideoId
    if (ytId != null) {
      loadWatchDetailsForVideo(target, ytId)
    }
  }

  private fun loadWatchDetailsForVideo(target: VideoUiState, ytId: String) {
    watchDetailsJob?.cancel()
    watchDetailsJob =
      viewModelScope.launch {
        val streamDeferred = async { ytClient.resolvePlayableStream(ytId) }
        val metaDeferred = async { ytClient.fetchWatchDetailsMetadata(ytId) }

        val resolvedStream = streamDeferred.await()
        playerManager.onYouTubeStreamResolved(ytId, resolvedStream)

        val details = metaDeferred.await()
        remoteState.update { cur ->
          val updatedVideo =
            target.video.copy(
              description = details.fullDescription?.takeIf { it.isNotBlank() } ?: target.video.description,
              chapters = if (details.chapters.isNotEmpty()) details.chapters else target.video.chapters,
              baseLikes = details.likesEstimate ?: target.video.baseLikes,
            )
          val updatedChannel =
            details.subscriberCountText?.let { subTxt ->
              target.channel.copy(subscriberCountText = subTxt)
            } ?: target.channel

          cur.copy(
            relatedVideos = details.relatedVideos,
            channels = cur.channels +
              details.relatedChannels.associateBy { it.id } +
              (updatedChannel.id to updatedChannel),
            patchedVideos = cur.patchedVideos + (updatedVideo.id to updatedVideo),
          )
        }
      }
  }

  private fun cacheVideoAndChannel(videoUi: VideoUiState) {
    if (videoUi.video.isUserCreated) return
    viewModelScope.launch {
      val v = videoUi.video
      val c = videoUi.channel
      dao.upsertCachedChannels(
        listOf(
          CachedChannelEntity(
            id = c.id,
            name = c.name,
            handle = c.handle,
            subscriberCountText = c.subscriberCountText,
            avatarColorHex = c.avatarColorHex,
            avatarInitials = c.avatarInitials,
            avatarUrl = c.avatarUrl,
            isVerified = c.isVerified,
            description = c.description,
          )
        )
      )
      dao.upsertCachedVideos(
        listOf(
          CachedVideoEntity(
            id = v.id,
            title = v.title,
            channelId = c.id,
            channelName = c.name,
            channelAvatarUrl = c.avatarUrl,
            category = v.category,
            viewsText = v.viewsText,
            publishedAgo = v.publishedAgo,
            durationText = v.durationText,
            durationSec = v.durationSec,
            isLive = v.isLive,
            isShort = v.isShort,
            thumbnailUrl = v.thumbnailUrl,
            youtubeVideoId = v.youtubeVideoId,
            description = v.description,
          )
        )
      )
    }
  }

  private fun recordWatchHistory(videoId: String) {
    if (uiState.value.incognitoEnabled) return
    viewModelScope.launch {
      val existing = dao.getInteraction(videoId) ?: VideoInteractionEntity(videoId = videoId)
      dao.upsertInteraction(
        existing.copy(
          watchProgressSec = existing.watchProgressSec.coerceAtLeast(15),
          lastWatchedAt = System.currentTimeMillis(),
        )
      )
    }
  }

  fun minimizePlayer() {
    playerUiState.update {
      it.copy(displayMode = PlayerDisplayMode.MINI, isFullscreen = false)
    }
  }

  fun expandPlayer() {
    if (playerUiState.value.activeVideoId != null) {
      playerUiState.update { it.copy(displayMode = PlayerDisplayMode.EXPANDED) }
    }
  }

  fun closePlayer() {
    playerManager.stopAndReset()
    playerUiState.update {
      it.copy(
        activeVideoId = null,
        displayMode = PlayerDisplayMode.HIDDEN,
        isFullscreen = false,
      )
    }
  }

  fun toggleFullscreen() {
    playerUiState.update { it.copy(isFullscreen = !it.isFullscreen) }
  }

  fun toggleCaptions() {
    val next = !playerUiState.value.captionsEnabled
    playerUiState.update { it.copy(captionsEnabled = next) }
    showMessage(if (next) "Captions turned on (English)" else "Captions turned off")
  }

  fun setVideoQuality(quality: String) {
    playerUiState.update { it.copy(videoQuality = quality) }
    showMessage("Video quality set to $quality")
  }

  fun toggleLike(videoId: String) {
    uiState.value.allVideos.firstOrNull { it.video.id == videoId }?.let(::cacheVideoAndChannel)
    viewModelScope.launch {
      val existing = dao.getInteraction(videoId) ?: VideoInteractionEntity(videoId = videoId)
      val nextLiked = !existing.isLiked
      dao.upsertInteraction(
        existing.copy(
          isLiked = nextLiked,
          isDisliked = if (nextLiked) false else existing.isDisliked,
        )
      )
      if (nextLiked) showMessage("Added to Liked videos")
    }
  }

  fun toggleDislike(videoId: String) {
    viewModelScope.launch {
      val existing = dao.getInteraction(videoId) ?: VideoInteractionEntity(videoId = videoId)
      val nextDisliked = !existing.isDisliked
      dao.upsertInteraction(
        existing.copy(
          isDisliked = nextDisliked,
          isLiked = if (nextDisliked) false else existing.isLiked,
        )
      )
    }
  }

  fun toggleWatchLater(videoId: String) {
    uiState.value.allVideos.firstOrNull { it.video.id == videoId }?.let(::cacheVideoAndChannel)
    viewModelScope.launch {
      val existing = dao.getInteraction(videoId) ?: VideoInteractionEntity(videoId = videoId)
      val next = !existing.isWatchLater
      dao.upsertInteraction(existing.copy(isWatchLater = next))
      showMessage(if (next) "Saved to Watch later" else "Removed from Watch later")
    }
  }

  fun toggleDownload(videoId: String) {
    uiState.value.allVideos.firstOrNull { it.video.id == videoId }?.let(::cacheVideoAndChannel)
    viewModelScope.launch {
      val existing = dao.getInteraction(videoId) ?: VideoInteractionEntity(videoId = videoId)
      val next = !existing.isDownloaded
      dao.upsertInteraction(existing.copy(isDownloaded = next))
      showMessage(if (next) "Saved to Downloads" else "Removed from Downloads")
    }
  }

  fun toggleSubscribe(channelId: String) {
    uiState.value.channelsMap[channelId]?.let { ch ->
      viewModelScope.launch {
        dao.upsertCachedChannels(
          listOf(
            CachedChannelEntity(
              id = ch.id,
              name = ch.name,
              handle = ch.handle,
              subscriberCountText = ch.subscriberCountText,
              avatarColorHex = ch.avatarColorHex,
              avatarInitials = ch.avatarInitials,
              avatarUrl = ch.avatarUrl,
              isVerified = ch.isVerified,
              description = ch.description,
            )
          )
        )
      }
    }
    viewModelScope.launch {
      val existing = dao.getSubscription(channelId)
      if (existing != null) {
        dao.deleteSubscription(channelId)
        showMessage("Unsubscribed")
      } else {
        dao.insertSubscription(SubscriptionEntity(channelId = channelId, bellEnabled = true))
        showMessage("Subscription added")
      }
    }
  }

  fun toggleBell(channelId: String) {
    viewModelScope.launch {
      val existing = dao.getSubscription(channelId) ?: return@launch
      val nextBell = !existing.bellEnabled
      dao.insertSubscription(existing.copy(bellEnabled = nextBell))
      showMessage(if (nextBell) "All notifications enabled" else "Notifications muted")
    }
  }

  fun addComment(videoId: String, text: String) {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return
    viewModelScope.launch {
      dao.insertComment(
        UserCommentEntity(
          videoId = videoId,
          authorName = SampleCatalog.userChannel.handle,
          text = trimmed,
        )
      )
      showMessage("Comment posted")
    }
  }

  fun toggleCommentLike(commentId: String) {
    likedCommentIds.update { current ->
      if (current.contains(commentId)) current - commentId else current + commentId
    }
  }

  fun createUserVideo(
    title: String,
    category: String,
    description: String,
    mediaUri: String,
    isShort: Boolean,
  ) {
    val cleanTitle = title.trim().ifEmpty { if (isShort) "My New Short" else "My Uploaded Video" }
    val newId = "uv_${System.currentTimeMillis()}"
    viewModelScope.launch {
      dao.insertUserVideo(
        UserVideoEntity(
          id = newId,
          title = cleanTitle,
          category = category,
          description = description.trim(),
          mediaUri = mediaUri,
          isShort = isShort,
        )
      )
      showMessage(if (isShort) "Short published to your channel" else "Video uploaded to your channel")
    }
  }

  fun setThemeOverride(darkOverride: Boolean?) {
    viewModelScope.launch { prefs.setThemeMode(darkOverride) }
  }

  fun setAutoplay(enabled: Boolean) {
    viewModelScope.launch { prefs.setAutoplay(enabled) }
  }

  fun setBackgroundPlay(enabled: Boolean) {
    viewModelScope.launch {
      prefs.setBackgroundPlay(enabled)
      showMessage(
        if (enabled) "Background audio playback enabled"
        else "Background audio playback disabled"
      )
    }
  }

  fun toggleIncognito() {
    val next = !uiState.value.incognitoEnabled
    viewModelScope.launch {
      prefs.setIncognito(next)
      showMessage(if (next) "Incognito mode on — history paused" else "Incognito mode turned off")
    }
  }

  fun markNotificationsRead() {
    notificationsState.update { list -> list.map { it.copy(isUnread = false) } }
  }

  fun showMessage(message: String) {
    snackbarFlow.value = message
  }

  fun clearMessage() {
    snackbarFlow.value = null
  }

  override fun onCleared() {
    super.onCleared()
    playerManager.release()
  }
}
