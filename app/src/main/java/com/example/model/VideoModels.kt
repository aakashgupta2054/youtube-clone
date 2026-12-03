package com.example.model

import androidx.annotation.DrawableRes
import androidx.annotation.RawRes

enum class MainTab {
  HOME,
  SHORTS,
  SUBSCRIPTIONS,
  YOU,
}

enum class PlayerDisplayMode {
  HIDDEN,
  EXPANDED,
  MINI,
}

enum class PlaybackEngineMode {
  EXOPLAYER,
  YOUTUBE_EMBED,
  YOUTUBE_MOBILE_WEB,
}

enum class PlaylistCategory(val title: String) {
  HISTORY("History"),
  WATCH_LATER("Watch later"),
  LIKED_VIDEOS("Liked videos"),
  DOWNLOADS("Downloads"),
  YOUR_VIDEOS("Your videos"),
}

data class VideoChapter(
  val title: String,
  val timestampLabel: String,
  val positionMs: Long,
)

data class CaptionLine(
  val startMs: Long,
  val endMs: Long,
  val text: String,
)

data class Channel(
  val id: String,
  val name: String,
  val handle: String,
  val subscriberCountText: String,
  val avatarColorHex: Long,
  val avatarInitials: String,
  val avatarUrl: String? = null,
  val isVerified: Boolean = true,
  val description: String = "",
)

data class VideoItem(
  val id: String,
  val title: String,
  val channelId: String,
  val category: String,
  val viewsText: String,
  val publishedAgo: String,
  val durationText: String,
  val durationSec: Int,
  val isLive: Boolean = false,
  val isShort: Boolean = false,
  @DrawableRes val fallbackThumbRes: Int,
  @RawRes val fallbackRawRes: Int,
  val accentColorHex: Long,
  val videoUrl: String,
  val youtubeVideoId: String? = null,
  val thumbnailUrl: String? = null,
  val description: String,
  val baseLikes: Int,
  val chapters: List<VideoChapter> = emptyList(),
  val captions: List<CaptionLine> = emptyList(),
  val isUserCreated: Boolean = false,
  val userMediaUri: String? = null,
)

data class CommentItem(
  val id: String,
  val videoId: String,
  val authorName: String,
  val authorInitials: String,
  val authorColorHex: Long,
  val text: String,
  val timeAgo: String,
  val likesCount: Int,
  val repliesCount: Int = 0,
  val isPinned: Boolean = false,
  val isUserComment: Boolean = false,
)

data class NotificationItem(
  val id: String,
  val channelName: String,
  val avatarInitials: String,
  val avatarColorHex: Long,
  val title: String,
  val timeAgo: String,
  val videoId: String,
  val isUnread: Boolean = true,
)

data class VideoUiState(
  val video: VideoItem,
  val channel: Channel,
  val isLiked: Boolean = false,
  val isDisliked: Boolean = false,
  val isWatchLater: Boolean = false,
  val isDownloaded: Boolean = false,
  val isSubscribed: Boolean = false,
  val isBellEnabled: Boolean = false,
  val watchProgressFraction: Float = 0f,
  val lastWatchedAt: Long = 0L,
) {
  val displayLikesCount: Int
    get() = video.baseLikes + if (isLiked) 1 else 0
}
