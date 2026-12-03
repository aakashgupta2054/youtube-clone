package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.SampleCatalog
import com.example.data.local.SearchHistoryEntity
import com.example.data.local.StreamTubeDatabase
import com.example.data.local.SubscriptionEntity
import com.example.data.local.ThemePreferencesRepository
import com.example.data.local.UserCommentEntity
import com.example.data.local.UserVideoEntity
import com.example.data.local.VideoInteractionEntity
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
  val allVideos: List<VideoUiState> = emptyList(),
  val homeFeedVideos: List<VideoUiState> = emptyList(),
  val shortsFeed: List<VideoUiState> = emptyList(),
  val subscribedChannels: List<Channel> = emptyList(),
  val subscriptionFeedVideos: List<VideoUiState> = emptyList(),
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
    get() =
      allVideos
        .filter { !it.video.isShort && it.video.id != activeVideoId }
        .sortedByDescending { it.video.category == activeVideo?.video?.category }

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

class StreamTubeViewModel(application: Application) : AndroidViewModel(application) {
  private val db = StreamTubeDatabase.getInstance(application)
  private val dao = db.streamTubeDao()
  private val prefs = ThemePreferencesRepository(application)
  val playerManager = VideoPlayerManager(application)

  val playbackState: StateFlow<PlaybackState> = playerManager.playbackState

  private val navState = MutableStateFlow(NavState())
  private val playerUiState = MutableStateFlow(PlayerUiOverlayState())
  private val likedCommentIds = MutableStateFlow<Set<String>>(emptySet())
  private val notificationsState = MutableStateFlow(SampleCatalog.notifications)
  private val snackbarFlow = MutableStateFlow<String?>(null)

  init {
    seedDefaultSubscriptionsIfNeeded()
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

  private val dbFlow =
    combine(
      dao.observeInteractions(),
      dao.observeSubscriptions(),
      dao.observeUserComments(),
      dao.observeSearchHistory(),
      dao.observeUserVideos(),
    ) { interactions, subs, comments, searches, userVideos ->
      DbSnapshot(interactions, subs, comments, searches, userVideos)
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

  val uiState: StateFlow<StreamTubeUiState> =
    combine(
      navState,
      playerUiState,
      dbFlow,
      prefsFlow,
      combine(likedCommentIds, notificationsState, snackbarFlow) { likedC, notifs, snack ->
        Triple(likedC, notifs, snack)
      },
    ) { nav, pUi, dbSnap, prefTriple, miscTriple ->
      val interactionMap = dbSnap.interactions.associateBy { it.videoId }
      val subMap = dbSnap.subs.associateBy { it.channelId }
      val channelMap = SampleCatalog.channels.associateBy { it.id }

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

      val combinedCatalog = mappedUserVideos + SampleCatalog.videos

      val allVideoUi =
        combinedCatalog.map { video ->
          val ch = channelMap[video.channelId] ?: SampleCatalog.channels.first()
          val inter = interactionMap[video.id]
          val sub = subMap[ch.id]
          val duration = video.durationSec.coerceAtLeast(1)
          val progress =
            if (inter != null && inter.watchProgressSec > 0) {
              (inter.watchProgressSec.toFloat() / duration.toFloat()).coerceIn(0.05f, 1f)
            } else {
              0f
            }
          VideoUiState(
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

      val homeVideos =
        allVideoUi.filter { v ->
          !v.video.isShort &&
            (nav.category == "All" ||
              (nav.category == "Live" && v.video.isLive) ||
              v.video.category.equals(nav.category, ignoreCase = true))
        }

      val shorts = allVideoUi.filter { it.video.isShort }

      val subscribedChans = SampleCatalog.channels.filter { subMap.containsKey(it.id) }
      val subFeed =
        allVideoUi.filter { v ->
          subMap.containsKey(v.channel.id) &&
            when (nav.subFilter) {
              "Shorts" -> v.video.isShort
              "Videos" -> !v.video.isShort && !v.video.isLive
              "Live" -> v.video.isLive
              "Today" -> v.video.publishedAgo.contains("hour", true) || v.video.isLive || v.video.isUserCreated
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
        allVideos = allVideoUi,
        homeFeedVideos = homeVideos,
        shortsFeed = shorts,
        subscribedChannels = subscribedChans,
        subscriptionFeedVideos = subFeed,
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
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = StreamTubeUiState(),
    )

  fun selectTab(tab: MainTab) {
    // Pause main player if entering Shorts; resume Shorts playback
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
    navState.update { it.copy(searchQuery = query) }
  }

  fun submitSearch(query: String) {
    val trimmed = query.trim()
    navState.update { it.copy(searchQuery = trimmed) }
    if (trimmed.isNotEmpty() && !uiState.value.incognitoEnabled) {
      viewModelScope.launch {
        dao.upsertSearchHistory(SearchHistoryEntity(query = trimmed))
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

  fun openVideo(videoId: String) {
    val target = uiState.value.allVideos.firstOrNull { it.video.id == videoId } ?: return
    if (target.video.isShort) {
      val shortIndex = uiState.value.shortsFeed.indexOfFirst { it.video.id == videoId }.coerceAtLeast(0)
      navState.update { it.copy(tab = MainTab.SHORTS, isSearchOpen = false, channelId = null, playlist = null) }
      playShort(videoId, shortIndex)
      return
    }
    playerUiState.update {
      it.copy(
        activeVideoId = videoId,
        displayMode = PlayerDisplayMode.EXPANDED,
        isFullscreen = false,
      )
    }
    navState.update { it.copy(isSearchOpen = false) }
    playerManager.playMedia(
      urlOrUri = target.video.videoUrl,
      title = target.video.title,
      artist = target.channel.name,
      artworkThumbRes = target.video.fallbackThumbRes,
      fallbackRawRes = target.video.fallbackRawRes,
      loop = false,
    )
    recordWatchHistory(videoId)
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
      title = target.video.title,
      artist = target.channel.name,
      artworkThumbRes = target.video.fallbackThumbRes,
      fallbackRawRes = target.video.fallbackRawRes,
      loop = true,
    )
    recordWatchHistory(videoId)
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
    viewModelScope.launch {
      val existing = dao.getInteraction(videoId) ?: VideoInteractionEntity(videoId = videoId)
      val next = !existing.isWatchLater
      dao.upsertInteraction(existing.copy(isWatchLater = next))
      showMessage(if (next) "Saved to Watch later" else "Removed from Watch later")
    }
  }

  fun toggleDownload(videoId: String) {
    viewModelScope.launch {
      val existing = dao.getInteraction(videoId) ?: VideoInteractionEntity(videoId = videoId)
      val next = !existing.isDownloaded
      dao.upsertInteraction(existing.copy(isDownloaded = next))
      showMessage(if (next) "Saved to Downloads" else "Removed from Downloads")
    }
  }

  fun toggleSubscribe(channelId: String) {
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

private data class DbSnapshot(
  val interactions: List<VideoInteractionEntity>,
  val subs: List<SubscriptionEntity>,
  val comments: List<UserCommentEntity>,
  val searches: List<SearchHistoryEntity>,
  val userVideos: List<UserVideoEntity>,
)

private data class PrefsSnapshot(
  val themeOverride: Boolean?,
  val autoplayEnabled: Boolean,
  val incognitoEnabled: Boolean,
  val backgroundPlayEnabled: Boolean,
)
