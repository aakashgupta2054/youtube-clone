package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.SampleCatalog
import com.example.model.Channel
import com.example.model.CommentItem
import com.example.model.NotificationItem
import com.example.model.VideoUiState
import com.example.ui.theme.StreamRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsBottomSheet(
  comments: List<CommentItem>,
  likedCommentIds: Set<String>,
  onDismiss: () -> Unit,
  onLikeComment: (String) -> Unit,
  onPostComment: (String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var draftText by remember { mutableStateOf("") }
  var sortNewest by remember { mutableStateOf(false) }

  val displayed =
    remember(comments, sortNewest) {
      if (sortNewest) comments else comments.sortedByDescending { it.isPinned || it.isUserComment }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().imePadding()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Comments (${displayed.size})",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        IconButton(onClick = onDismiss) {
          Icon(imageVector = Icons.Default.Close, contentDescription = "Close comments")
        }
      }

      Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilterChip(
          selected = !sortNewest,
          onClick = { sortNewest = false },
          label = { Text("Top") },
        )
        FilterChip(
          selected = sortNewest,
          onClick = { sortNewest = true },
          label = { Text("Newest") },
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      LazyColumn(
        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp, max = 380.dp),
        contentPadding = PaddingValues(vertical = 8.dp),
      ) {
        if (displayed.isEmpty()) {
          item {
            Box(
              modifier = Modifier.fillMaxWidth().padding(32.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = "Be the first to comment on this video.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        } else {
          items(displayed, key = { it.id }) { comment ->
            val liked = likedCommentIds.contains(comment.id)
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Box(
                modifier =
                  Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color(comment.authorColorHex)),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                  text = comment.authorInitials,
                  color = Color.White,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold,
                )
              }
              Spacer(modifier = Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  if (comment.isPinned) {
                    Icon(
                      imageVector = Icons.Default.PushPin,
                      contentDescription = "Pinned",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(12.dp),
                    )
                  }
                  Text(
                    text = "${comment.authorName} • ${comment.timeAgo}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                  text = comment.text,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                      Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onLikeComment(comment.id) }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                  ) {
                    Icon(
                      imageVector = if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp,
                      contentDescription = "Like comment",
                      tint =
                        if (liked) StreamRed else MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                      text = formatCompactCount(comment.likesCount + if (liked) 1 else 0),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  if (comment.repliesCount > 0) {
                    Text(
                      text = "${comment.repliesCount} replies",
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.tertiary,
                    )
                  }
                }
              }
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Comment Input Composer
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        ChannelAvatar(channel = SampleCatalog.userChannel, size = 32.dp)
        Spacer(modifier = Modifier.width(10.dp))
        OutlinedTextField(
          value = draftText,
          onValueChange = { draftText = it },
          placeholder = { Text("Add a comment...") },
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          modifier = Modifier.weight(1f).testTag("comment_input"),
        )
        Spacer(modifier = Modifier.width(6.dp))
        IconButton(
          onClick = {
            if (draftText.isNotBlank()) {
              onPostComment(draftText)
              draftText = ""
            }
          },
          enabled = draftText.isNotBlank(),
          modifier = Modifier.testTag("comment_send_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = "Post comment",
            tint =
              if (draftText.isNotBlank()) MaterialTheme.colorScheme.tertiary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DescriptionBottomSheet(
  videoState: VideoUiState,
  onDismiss: () -> Unit,
  onSeekToChapter: (Long) -> Unit,
) {
  val video = videoState.video
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(text = "Description", style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = onDismiss) {
          Icon(imageVector = Icons.Default.Close, contentDescription = "Close description")
        }
      }
      Text(text = video.title, style = MaterialTheme.typography.titleMedium)

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        StatBox(
          value = formatCompactCount(videoState.displayLikesCount),
          label = "Likes",
          modifier = Modifier.weight(1f),
        )
        StatBox(
          value = video.viewsText.replace(" views", ""),
          label = "Views",
          modifier = Modifier.weight(1f),
        )
        StatBox(
          value = video.publishedAgo,
          label = "Published",
          modifier = Modifier.weight(1f),
        )
      }

      Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = video.description,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.padding(14.dp),
        )
      }

      if (video.chapters.isNotEmpty()) {
        Text(text = "Chapters", style = MaterialTheme.typography.titleMedium)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          video.chapters.forEach { chapter ->
            Surface(
              onClick = {
                onSeekToChapter(chapter.positionMs)
                onDismiss()
              },
              color = MaterialTheme.colorScheme.surfaceContainer,
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = chapter.title,
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                )
                Surface(
                  color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                  shape = RoundedCornerShape(6.dp),
                ) {
                  Text(
                    text = chapter.timestampLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StatBox(value: String, label: String, modifier: Modifier = Modifier) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape = RoundedCornerShape(10.dp),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoOptionsBottomSheet(
  videoState: VideoUiState,
  onDismiss: () -> Unit,
  onToggleWatchLater: () -> Unit,
  onToggleDownload: () -> Unit,
  onShare: () -> Unit,
  onGoToChannel: () -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
      SheetMenuItem(
        icon = Icons.Default.WatchLater,
        title = if (videoState.isWatchLater) "Remove from Watch later" else "Save to Watch later",
        onClick = {
          onToggleWatchLater()
          onDismiss()
        },
      )
      SheetMenuItem(
        icon = if (videoState.isDownloaded) Icons.Default.DownloadDone else Icons.Default.Download,
        title = if (videoState.isDownloaded) "Remove download" else "Download video",
        onClick = {
          onToggleDownload()
          onDismiss()
        },
      )
      SheetMenuItem(
        icon = Icons.Default.Share,
        title = "Share",
        onClick = {
          onShare()
          onDismiss()
        },
      )
      SheetMenuItem(
        icon = Icons.Default.Person,
        title = "Go to ${videoState.channel.name}",
        onClick = {
          onGoToChannel()
          onDismiss()
        },
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PlaybackSettingsSheet(
  currentSpeed: Float,
  currentQuality: String,
  backgroundPlayEnabled: Boolean,
  onDismiss: () -> Unit,
  onSelectSpeed: (Float) -> Unit,
  onSelectQuality: (String) -> Unit,
  onToggleBackgroundPlay: (Boolean) -> Unit,
) {
  val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
  val qualities = listOf("1080p", "720p", "480p", "360p")

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 16.dp)
          .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(imageVector = Icons.Default.Headphones, contentDescription = null)
          Column {
            Text(text = "Background play", style = MaterialTheme.typography.titleMedium)
            Text(
              text = "Keep playing audio when app is minimized or screen is off",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Switch(
          checked = backgroundPlayEnabled,
          onCheckedChange = onToggleBackgroundPlay,
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(imageVector = Icons.Default.Speed, contentDescription = null)
        Text(text = "Playback speed", style = MaterialTheme.typography.titleMedium)
      }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        speeds.forEach { spd ->
          FilterChip(
            selected = currentSpeed == spd,
            onClick = { onSelectSpeed(spd) },
            label = { Text("${spd}x") },
          )
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(imageVector = Icons.Default.HighQuality, contentDescription = null)
        Text(text = "Quality", style = MaterialTheme.typography.titleMedium)
      }
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        qualities.forEach { q ->
          FilterChip(
            selected = currentQuality == q,
            onClick = { onSelectQuality(q) },
            label = { Text(q) },
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CreateContentBottomSheet(
  onDismiss: () -> Unit,
  onPublishMedia: (title: String, category: String, description: String, uri: String, isShort: Boolean) -> Unit,
) {
  var selectedIsShort by remember { mutableStateOf<Boolean?>(null) }
  var pickedUri by remember { mutableStateOf<Uri?>(null) }
  var title by remember { mutableStateOf("") }
  var description by remember { mutableStateOf("") }
  var category by remember { mutableStateOf("Tech") }

  val mediaPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      if (uri != null) {
        pickedUri = uri
      }
    }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    if (selectedIsShort == null) {
      Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        Text(
          text = "Create",
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        SheetMenuItem(
          icon = Icons.Default.Bolt,
          title = "Create a Short",
          subtitle = "Pick a vertical video from your device",
          onClick = {
            selectedIsShort = true
            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
          },
        )
        SheetMenuItem(
          icon = Icons.Default.Upload,
          title = "Upload a video",
          subtitle = "Select a video file to publish to your channel",
          onClick = {
            selectedIsShort = false
            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
          },
        )
      }
    } else {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = if (selectedIsShort == true) "Publish Short" else "Upload Video",
          style = MaterialTheme.typography.titleLarge,
        )
        OutlinedButton(
          onClick = {
            mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly))
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text =
              if (pickedUri != null) "Video selected • Tap to change"
              else "Select video from device gallery",
          )
        }
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Title") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = description,
          onValueChange = { description = it },
          label = { Text("Description") },
          maxLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          listOf("Tech", "Gaming", "Music", "Travel").forEach { cat ->
            FilterChip(
              selected = category == cat,
              onClick = { category = cat },
              label = { Text(cat) },
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
            Text("Cancel")
          }
          Button(
            onClick = {
              val mediaString =
                pickedUri?.toString()
                  ?: "https://storage.googleapis.com/gtv-videos-bucket/sample/ForBiggerJoy.mp4"
              onPublishMedia(title, category, description, mediaString, selectedIsShort == true)
              onDismiss()
            },
            colors = ButtonDefaults.buttonColors(containerColor = StreamRed),
            modifier = Modifier.weight(1f),
          ) {
            Text("Publish")
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsSheet(
  notifications: List<NotificationItem>,
  onDismiss: () -> Unit,
  onNotificationClick: (String) -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
      Text(
        text = "Notifications",
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      )
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
      notifications.forEach { item ->
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clickable {
                onNotificationClick(item.videoId)
                onDismiss()
              }
              .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier =
              Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color(item.avatarColorHex)),
            contentAlignment = Alignment.Center,
          ) {
            Text(text = item.avatarInitials, color = Color.White, fontWeight = FontWeight.Bold)
          }
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "${item.channelName} ${item.title}",
              style = MaterialTheme.typography.bodyMedium,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = item.timeAgo,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastDeviceSheet(
  onDismiss: () -> Unit,
  onSelectDevice: (String) -> Unit,
) {
  val devices = listOf("Living Room TV", "Bedroom Display", "Studio Speaker")
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
      Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(imageVector = Icons.Default.Cast, contentDescription = null)
        Text(text = "Connect to a device", style = MaterialTheme.typography.titleLarge)
      }
      devices.forEach { dev ->
        SheetMenuItem(
          icon = Icons.Default.Tv,
          title = dev,
          onClick = {
            onSelectDevice(dev)
            onDismiss()
          },
        )
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AllChannelsBottomSheet(
  channels: List<Channel>,
  subscribedIds: Set<String>,
  onDismiss: () -> Unit,
  onChannelClick: (String) -> Unit,
  onToggleSubscribe: (String) -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
      Text(
        text = "All subscriptions",
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      )
      channels.forEach { channel ->
        val isSub = subscribedIds.contains(channel.id)
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clickable {
                onChannelClick(channel.id)
                onDismiss()
              }
              .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          ChannelAvatar(channel = channel, size = 40.dp)
          Spacer(modifier = Modifier.width(12.dp))
          Column(modifier = Modifier.weight(1f)) {
            Text(text = channel.name, style = MaterialTheme.typography.titleSmall)
            Text(
              text = channel.subscriberCountText,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Surface(
            onClick = { onToggleSubscribe(channel.id) },
            color =
              if (isSub) MaterialTheme.colorScheme.surfaceContainerHigh
              else MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(18.dp),
          ) {
            Text(
              text = if (isSub) "Subscribed" else "Subscribe",
              color =
                if (isSub) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.surface,
              style = MaterialTheme.typography.labelMedium,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemePickerSheet(
  currentOverride: Boolean?,
  onDismiss: () -> Unit,
  onSelectTheme: (Boolean?) -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = onDismiss,
    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
      Text(
        text = "Appearance",
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      )
      listOf(
        Triple(null, "Use device theme", Icons.Default.Check),
        Triple(true, "Dark theme", Icons.Default.DarkMode),
        Triple(false, "Light theme", Icons.Default.LightMode),
      ).forEach { (value, label, _) ->
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .clickable {
                onSelectTheme(value)
                onDismiss()
              }
              .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          RadioButton(selected = currentOverride == value, onClick = {
            onSelectTheme(value)
            onDismiss()
          })
          Spacer(modifier = Modifier.width(8.dp))
          Text(text = label, style = MaterialTheme.typography.bodyLarge)
        }
      }
    }
  }
}

@Composable
fun SheetMenuItem(
  icon: ImageVector,
  title: String,
  subtitle: String? = null,
  onClick: () -> Unit,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.size(24.dp),
    )
    Spacer(modifier = Modifier.width(16.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(text = title, style = MaterialTheme.typography.bodyLarge)
      if (subtitle != null) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
