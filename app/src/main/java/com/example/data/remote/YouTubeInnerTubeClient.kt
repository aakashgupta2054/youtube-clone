package com.example.data.remote

import com.example.R
import com.example.model.Channel
import com.example.model.CommentItem
import com.example.model.VideoChapter
import com.example.model.VideoItem
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class YouTubeFeedResult(
  val videos: List<VideoItem>,
  val channels: List<Channel>,
)

data class YouTubeWatchDetails(
  val videoId: String,
  val fullDescription: String?,
  val subscriberCountText: String?,
  val likesEstimate: Int?,
  val directStreamUrl: String?,
  val chapters: List<VideoChapter>,
  val relatedVideos: List<VideoItem>,
  val relatedChannels: List<Channel>,
  val comments: List<CommentItem>,
)

class YouTubeInnerTubeClient {
  private val httpClient =
    OkHttpClient.Builder()
      .connectTimeout(12, TimeUnit.SECONDS)
      .readTimeout(15, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()

  @Volatile private var cachedInnertubeKey: String? = null

  private val desktopUserAgent =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

  private val paletteColors =
    listOf(
      0xFFE53935L,
      0xFF1E88E5L,
      0xFF8E24AAL,
      0xFFFB8C00L,
      0xFF00897BL,
      0xFF3949ABL,
      0xFFD81B60L,
      0xFF43A047L,
    )

  suspend fun fetchHomeFeed(category: String): YouTubeFeedResult =
    withContext(Dispatchers.IO) {
      val gl = Locale.getDefault().country.ifBlank { "IN" }
      val videos = linkedMapOf<String, VideoItem>()
      val channels = linkedMapOf<String, Channel>()

      val urlsToTry =
        when (category.lowercase(Locale.US)) {
          "all", "new to you" ->
            listOf(
              "https://www.youtube.com/feed/trending?gl=$gl&hl=en",
              "https://www.youtube.com/?gl=$gl&hl=en",
              "https://www.youtube.com/results?search_query=trending+videos+2026&gl=$gl&hl=en",
            )
          "music" ->
            listOf("https://www.youtube.com/results?search_query=new+music+hits+official+video&gl=$gl&hl=en")
          "gaming" ->
            listOf("https://www.youtube.com/results?search_query=gaming+gameplay+2026&gl=$gl&hl=en")
          "tech" ->
            listOf("https://www.youtube.com/results?search_query=tech+review+smartphone+2026&gl=$gl&hl=en")
          "travel" ->
            listOf("https://www.youtube.com/results?search_query=4k+travel+vlog+cinematic&gl=$gl&hl=en")
          "live" ->
            listOf("https://www.youtube.com/results?search_query=live+news+music+stream&sp=EgJAAQ%253D%253D&gl=$gl&hl=en")
          "coding" ->
            listOf("https://www.youtube.com/results?search_query=android+kotlin+programming+tutorial&gl=$gl&hl=en")
          "cinema" ->
            listOf("https://www.youtube.com/results?search_query=movie+trailer+short+film+2026&gl=$gl&hl=en")
          "podcasts" ->
            listOf("https://www.youtube.com/results?search_query=podcast+full+episode+interview&gl=$gl&hl=en")
          else ->
            listOf(
              "https://www.youtube.com/results?search_query=${encode(category)}&gl=$gl&hl=en"
            )
        }

      for (url in urlsToTry) {
        val html = fetchText(url) ?: continue
        extractInnertubeKey(html)?.let { cachedInnertubeKey = it }
        val jsonStr = extractJsonObjectAfterMarker(html, "ytInitialData") ?: continue
        val root = runCatching { JSONObject(jsonStr) }.getOrNull() ?: continue
        val parsed =
          parseVideosFromJson(
            root = root,
            defaultCategory = if (category == "All") "Trending" else category,
            forceShorts = false,
          )
        parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
        parsed.videos.forEach { if (!it.isShort) videos.putIfAbsent(it.id, it) }
        if (videos.size >= 18) break
      }

      YouTubeFeedResult(
        videos = videos.values.toList(),
        channels = channels.values.toList(),
      )
    }

  suspend fun fetchShortsFeed(): YouTubeFeedResult =
    withContext(Dispatchers.IO) {
      val gl = Locale.getDefault().country.ifBlank { "IN" }
      val videos = linkedMapOf<String, VideoItem>()
      val channels = linkedMapOf<String, Channel>()

      val urls =
        listOf(
          "https://www.youtube.com/hashtag/shorts?gl=$gl&hl=en",
          "https://www.youtube.com/results?search_query=%23shorts+viral&gl=$gl&hl=en",
        )
      for (url in urls) {
        val html = fetchText(url) ?: continue
        extractInnertubeKey(html)?.let { cachedInnertubeKey = it }
        val jsonStr = extractJsonObjectAfterMarker(html, "ytInitialData") ?: continue
        val root = runCatching { JSONObject(jsonStr) }.getOrNull() ?: continue
        val parsed = parseVideosFromJson(root, defaultCategory = "Shorts", forceShorts = true)
        parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
        parsed.videos.forEach { videos.putIfAbsent(it.id, it.copy(isShort = true)) }
        if (videos.size >= 15) break
      }

      YouTubeFeedResult(
        videos = videos.values.toList(),
        channels = channels.values.toList(),
      )
    }

  suspend fun searchVideos(query: String): YouTubeFeedResult =
    withContext(Dispatchers.IO) {
      val cleanQuery = query.trim()
      if (cleanQuery.isEmpty()) return@withContext YouTubeFeedResult(emptyList(), emptyList())

      val gl = Locale.getDefault().country.ifBlank { "IN" }
      val videos = linkedMapOf<String, VideoItem>()
      val channels = linkedMapOf<String, Channel>()

      // 1. Primary: YouTube Search HTML ytInitialData (most reliable, zero API-key failure)
      val searchUrl =
        "https://www.youtube.com/results?search_query=${encode(cleanQuery)}&gl=$gl&hl=en"
      val html = fetchText(searchUrl)
      if (html != null) {
        extractInnertubeKey(html)?.let { cachedInnertubeKey = it }
        val jsonStr = extractJsonObjectAfterMarker(html, "ytInitialData")
        if (jsonStr != null) {
          val root = runCatching { JSONObject(jsonStr) }.getOrNull()
          if (root != null) {
            val parsed = parseVideosFromJson(root, defaultCategory = "Search", forceShorts = false)
            parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
            parsed.videos.forEach { videos.putIfAbsent(it.id, it) }
          }
        }
      }

      // 2. Secondary: InnerTube youtubei/v1/search if HTML gave few results
      if (videos.isEmpty()) {
        val key = cachedInnertubeKey ?: ensureInnertubeKey()
        if (key != null) {
          val payload =
            JSONObject()
              .put(
                "context",
                JSONObject()
                  .put(
                    "client",
                    JSONObject()
                      .put("clientName", "WEB")
                      .put("clientVersion", "2.20250115.01.00")
                      .put("hl", "en")
                      .put("gl", gl),
                  ),
              )
              .put("query", cleanQuery)
          val jsonResponse = postJson("https://www.youtube.com/youtubei/v1/search?key=$key", payload)
          if (jsonResponse != null) {
            val parsed =
              parseVideosFromJson(jsonResponse, defaultCategory = "Search", forceShorts = false)
            parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
            parsed.videos.forEach { videos.putIfAbsent(it.id, it) }
          }
        }
      }

      YouTubeFeedResult(
        videos = videos.values.toList(),
        channels = channels.values.toList(),
      )
    }

  suspend fun fetchSearchSuggestions(query: String): List<String> =
    withContext(Dispatchers.IO) {
      val q = query.trim()
      if (q.isEmpty()) return@withContext emptyList()
      val url =
        "https://suggestqueries-clients6.youtube.com/complete/search?client=youtube&ds=yt&q=${encode(q)}"
      val raw = fetchText(url) ?: return@withContext emptyList()
      runCatching {
        val start = raw.indexOf('[')
        val end = raw.lastIndexOf(']')
        if (start == -1 || end <= start) return@runCatching emptyList()
        val outer = JSONArray(raw.substring(start, end + 1))
        val inner = outer.optJSONArray(1) ?: return@runCatching emptyList()
        buildList {
          for (i in 0 until inner.length()) {
            val entry = inner.optJSONArray(i)
            val text = entry?.optString(0).orEmpty().trim()
            if (text.isNotEmpty()) add(text)
          }
        }.distinct().take(8)
      }.getOrDefault(emptyList())
    }

  suspend fun fetchChannelVideos(channel: Channel): YouTubeFeedResult =
    withContext(Dispatchers.IO) {
      val targetPath =
        when {
          channel.id.startsWith("UC") -> "https://www.youtube.com/channel/${channel.id}/videos?hl=en"
          channel.handle.startsWith("@") -> "https://www.youtube.com/${channel.handle}/videos?hl=en"
          else -> "https://www.youtube.com/results?search_query=${encode(channel.name)}&hl=en"
        }
      val html = fetchText(targetPath) ?: return@withContext YouTubeFeedResult(emptyList(), emptyList())
      val jsonStr =
        extractJsonObjectAfterMarker(html, "ytInitialData")
          ?: return@withContext YouTubeFeedResult(emptyList(), emptyList())
      val root =
        runCatching { JSONObject(jsonStr) }.getOrNull()
          ?: return@withContext YouTubeFeedResult(emptyList(), emptyList())

      val parsed = parseVideosFromJson(root, defaultCategory = "Channel", forceShorts = false)
      // Extract richer channel header metadata if available
      val updatedChannel = parseChannelHeader(root, channel)
      val patchedVideos =
        parsed.videos.map { video ->
          if (video.channelId.isBlank() || video.channelId == "yt_unknown") {
            video.copy(channelId = updatedChannel.id)
          } else {
            video
          }
        }
      YouTubeFeedResult(
        videos = patchedVideos,
        channels = (listOf(updatedChannel) + parsed.channels).distinctBy { it.id },
      )
    }

  suspend fun fetchWatchDetails(youtubeVideoId: String): YouTubeWatchDetails =
    withContext(Dispatchers.IO) {
      var fullDescription: String? = null
      var subscriberCountText: String? = null
      var likesEstimate: Int? = null
      val chapters = mutableListOf<VideoChapter>()
      val relatedVideos = linkedMapOf<String, VideoItem>()
      val relatedChannels = linkedMapOf<String, Channel>()
      val comments = mutableListOf<CommentItem>()

      val watchHtml = fetchText("https://www.youtube.com/watch?v=$youtubeVideoId&hl=en")
      if (watchHtml != null) {
        extractInnertubeKey(watchHtml)?.let { cachedInnertubeKey = it }

        extractJsonObjectAfterMarker(watchHtml, "ytInitialPlayerResponse")?.let { prStr ->
          runCatching { JSONObject(prStr) }.getOrNull()?.let { pr ->
            val videoDetails = pr.optJSONObject("videoDetails")
            val desc = videoDetails?.optString("shortDescription").orEmpty()
            if (desc.isNotBlank()) {
              fullDescription = desc
              chapters.addAll(parseChaptersFromDescription(desc))
            }
          }
        }

        extractJsonObjectAfterMarker(watchHtml, "ytInitialData")?.let { dataStr ->
          runCatching { JSONObject(dataStr) }.getOrNull()?.let { root ->
            val parsed = parseVideosFromJson(root, defaultCategory = "Up Next", forceShorts = false)
            parsed.channels.forEach { relatedChannels.putIfAbsent(it.id, it) }
            parsed.videos
              .filter { it.youtubeVideoId != youtubeVideoId && !it.isShort }
              .forEach { relatedVideos.putIfAbsent(it.id, it) }
            subscriberCountText = findSubscriberCountText(root)
            likesEstimate = findLikeCount(root)
          }
        }
      }

      // Probe optional unencrypted direct stream (ANDROID_VR / IOS) for ExoPlayer native playback
      val directStreamUrl = resolveDirectStreamUrl(youtubeVideoId)

      YouTubeWatchDetails(
        videoId = youtubeVideoId,
        fullDescription = fullDescription,
        subscriberCountText = subscriberCountText,
        likesEstimate = likesEstimate,
        directStreamUrl = directStreamUrl,
        chapters = chapters,
        relatedVideos = relatedVideos.values.toList(),
        relatedChannels = relatedChannels.values.toList(),
        comments = comments,
      )
    }

  private fun resolveDirectStreamUrl(videoId: String): String? {
    val key = cachedInnertubeKey ?: ensureInnertubeKey() ?: return null

    // Try IOS first (often provides clean HLS manifest or direct mp4 without n-cipher)
    val clientsToTry =
      listOf(
        JSONObject()
          .put("clientName", "IOS")
          .put("clientVersion", "19.45.4")
          .put("deviceMake", "Apple")
          .put("deviceModel", "iPhone16,2")
          .put("osName", "iPhone")
          .put("osVersion", "18.1.0.22B83")
          .put("hl", "en")
          .put("gl", "US"),
        JSONObject()
          .put("clientName", "ANDROID_VR")
          .put("clientVersion", "1.60.19")
          .put("deviceMake", "Oculus")
          .put("deviceModel", "Quest 3")
          .put("androidSdkVersion", 32)
          .put("hl", "en")
          .put("gl", "US"),
      )

    for (clientObj in clientsToTry) {
      val payload =
        JSONObject()
          .put("context", JSONObject().put("client", clientObj))
          .put("videoId", videoId)
          .put("contentCheckOk", true)
          .put("racyCheckOk", true)

      val resp = postJson("https://www.youtube.com/youtubei/v1/player?key=$key", payload) ?: continue
      val playabilityStatus = resp.optJSONObject("playabilityStatus")?.optString("status")
      if (playabilityStatus != "OK") continue

      val streamingData = resp.optJSONObject("streamingData") ?: continue
      val hls = streamingData.optString("hlsManifestUrl")
      if (hls.startsWith("https://")) return hls

      val formats = streamingData.optJSONArray("formats") ?: continue
      // Prefer highest quality direct muxed format (720p itag 22 or 360p itag 18) with direct URL
      var fallback360: String? = null
      for (i in 0 until formats.length()) {
        val f = formats.optJSONObject(i) ?: continue
        val url = f.optString("url")
        if (!url.startsWith("https://")) continue
        val itag = f.optInt("itag", 0)
        if (itag == 22 || f.optInt("height", 0) >= 720) return url
        if (itag == 18 || fallback360 == null) fallback360 = url
      }
      if (fallback360 != null) return fallback360
    }
    return null
  }

  private fun parseVideosFromJson(
    root: JSONObject,
    defaultCategory: String,
    forceShorts: Boolean,
  ): YouTubeFeedResult {
    val videos = linkedMapOf<String, VideoItem>()
    val channels = linkedMapOf<String, Channel>()

    fun walk(node: Any?) {
      when (node) {
        is JSONObject -> {
          if (node.has("videoRenderer")) {
            parseClassicVideoRenderer(node.getJSONObject("videoRenderer"), defaultCategory, forceShorts)
              ?.let { (v, c) ->
                channels.putIfAbsent(c.id, c)
                videos.putIfAbsent(v.id, v)
              }
          }
          if (node.has("compactVideoRenderer")) {
            parseClassicVideoRenderer(
              node.getJSONObject("compactVideoRenderer"),
              defaultCategory,
              forceShorts,
            )?.let { (v, c) ->
              channels.putIfAbsent(c.id, c)
              videos.putIfAbsent(v.id, v)
            }
          }
          if (node.has("gridVideoRenderer")) {
            parseClassicVideoRenderer(
              node.getJSONObject("gridVideoRenderer"),
              defaultCategory,
              forceShorts,
            )?.let { (v, c) ->
              channels.putIfAbsent(c.id, c)
              videos.putIfAbsent(v.id, v)
            }
          }
          if (node.has("lockupViewModel")) {
            parseLockupViewModel(node.getJSONObject("lockupViewModel"), defaultCategory, forceShorts)
              ?.let { (v, c) ->
                channels.putIfAbsent(c.id, c)
                videos.putIfAbsent(v.id, v)
              }
          }
          if (node.has("reelItemRenderer")) {
            parseReelItemRenderer(node.getJSONObject("reelItemRenderer"))?.let { (v, c) ->
              channels.putIfAbsent(c.id, c)
              videos.putIfAbsent(v.id, v)
            }
          }
          if (node.has("shortsLockupViewModel")) {
            parseShortsLockupViewModel(node.getJSONObject("shortsLockupViewModel"))?.let { (v, c) ->
              channels.putIfAbsent(c.id, c)
              videos.putIfAbsent(v.id, v)
            }
          }

          val keys = node.keys()
          while (keys.hasNext()) {
            val k = keys.next()
            walk(node.opt(k))
          }
        }
        is JSONArray -> {
          for (i in 0 until node.length()) {
            walk(node.opt(i))
          }
        }
      }
    }

    walk(root)
    return YouTubeFeedResult(videos.values.toList(), channels.values.toList())
  }

  private fun parseClassicVideoRenderer(
    obj: JSONObject,
    defaultCategory: String,
    forceShorts: Boolean,
  ): Pair<VideoItem, Channel>? {
    val videoId = obj.optString("videoId").trim()
    if (videoId.length < 6) return null

    val title = extractText(obj.optJSONObject("title")).ifBlank { return null }

    val ownerObj = obj.optJSONObject("ownerText") ?: obj.optJSONObject("longBylineText")
      ?: obj.optJSONObject("shortBylineText")
    val channelName = extractText(ownerObj).ifBlank { "YouTube Creator" }
    val channelBrowseId =
      ownerObj
        ?.optJSONArray("runs")
        ?.optJSONObject(0)
        ?.optJSONObject("navigationEndpoint")
        ?.optJSONObject("browseEndpoint")
        ?.optString("browseId")
        .orEmpty()
        .ifBlank { "yt_ch_${abs(channelName.hashCode())}" }

    val channelAvatar =
      extractLargestThumbnailUrl(
        obj
          .optJSONObject("channelThumbnailSupportedRenderers")
          ?.optJSONObject("channelThumbnailWithLinkRenderer")
          ?.optJSONObject("thumbnail")
      ) ?: extractLargestThumbnailUrl(obj.optJSONObject("channelThumbnail"))

    val viewsText =
      extractText(obj.optJSONObject("shortViewCountText"))
        .ifBlank { extractText(obj.optJSONObject("viewCountText")) }
        .ifBlank { "YouTube" }
    val publishedAgo = extractText(obj.optJSONObject("publishedTimeText")).ifBlank { "Recently" }
    val lengthText = extractText(obj.optJSONObject("lengthText"))

    val isLive =
      lengthText.isBlank() &&
        (viewsText.contains("watching", true) || hasLiveOverlay(obj))
    val durationText =
      when {
        isLive -> "LIVE"
        lengthText.isNotBlank() -> lengthText
        else -> "Video"
      }
    val durationSec = parseDurationToSeconds(durationText)

    val navWebUrl =
      obj
        .optJSONObject("navigationEndpoint")
        ?.optJSONObject("commandMetadata")
        ?.optJSONObject("webCommandMetadata")
        ?.optString("url")
        .orEmpty()
    val isShort =
      forceShorts ||
        navWebUrl.contains("/shorts/") ||
        (durationSec in 1..60 && title.contains("#short", true))

    val thumbUrl =
      extractLargestThumbnailUrl(obj.optJSONObject("thumbnail"))
        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    val channel =
      buildChannel(
        id = channelBrowseId,
        name = channelName,
        avatarUrl = channelAvatar,
      )
    val video =
      VideoItem(
        id = "yt_$videoId",
        title = title,
        channelId = channel.id,
        category = if (isShort) "Shorts" else defaultCategory,
        viewsText = viewsText,
        publishedAgo = if (isLive) "Live" else publishedAgo,
        durationText = durationText,
        durationSec = durationSec.coerceAtLeast(if (isShort) 30 else 180),
        isLive = isLive,
        isShort = isShort,
        fallbackThumbRes = R.drawable.img_thumb_tech_1796290841528,
        fallbackRawRes = R.raw.sample_tech,
        accentColorHex = channel.avatarColorHex,
        videoUrl = "https://www.youtube.com/watch?v=$videoId",
        youtubeVideoId = videoId,
        thumbnailUrl = thumbUrl,
        description =
          extractText(obj.optJSONObject("descriptionSnippet"))
            .ifBlank { "$title — watched on StreamTube." },
        baseLikes = 1200 + (abs(videoId.hashCode()) % 45000),
      )
    return video to channel
  }

  private fun parseLockupViewModel(
    obj: JSONObject,
    defaultCategory: String,
    forceShorts: Boolean,
  ): Pair<VideoItem, Channel>? {
    val contentType = obj.optString("contentType")
    if (contentType.isNotEmpty() && !contentType.contains("VIDEO")) return null
    val videoId = obj.optString("contentId").trim()
    if (videoId.length < 6) return null

    val metadata = obj.optJSONObject("metadata")?.optJSONObject("lockupMetadataViewModel")
    val title = metadata?.optJSONObject("title")?.optString("content")?.trim().orEmpty()
    if (title.isBlank()) return null

    val rows =
      metadata
        ?.optJSONObject("metadata")
        ?.optJSONObject("contentMetadataViewModel")
        ?.optJSONArray("metadataRows")

    var channelName = "YouTube Creator"
    var viewsText = "YouTube"
    var publishedAgo = "Recently"
    if (rows != null) {
      if (rows.length() >= 1) {
        val parts0 = rows.optJSONObject(0)?.optJSONArray("metadataParts")
        val cName = parts0?.optJSONObject(0)?.optJSONObject("text")?.optString("content").orEmpty()
        if (cName.isNotBlank()) channelName = cName
      }
      if (rows.length() >= 2) {
        val parts1 = rows.optJSONObject(1)?.optJSONArray("metadataParts")
        val p0 = parts1?.optJSONObject(0)?.optJSONObject("text")?.optString("content").orEmpty()
        val p1 = parts1?.optJSONObject(1)?.optJSONObject("text")?.optString("content").orEmpty()
        if (p0.isNotBlank()) viewsText = p0
        if (p1.isNotBlank()) publishedAgo = p1
      }
    }

    val channelBrowseId =
      metadata
        ?.optJSONObject("image")
        ?.optJSONObject("decoratedAvatarViewModel")
        ?.optJSONObject("rendererContext")
        ?.optJSONObject("commandContext")
        ?.optJSONObject("onTap")
        ?.optJSONObject("innertubeCommand")
        ?.optJSONObject("browseEndpoint")
        ?.optString("browseId")
        .orEmpty()
        .ifBlank { "yt_ch_${abs(channelName.hashCode())}" }

    val avatarUrl =
      extractSourcesMaxUrl(
        metadata
          ?.optJSONObject("image")
          ?.optJSONObject("decoratedAvatarViewModel")
          ?.optJSONObject("avatar")
          ?.optJSONObject("avatarViewModel")
          ?.optJSONObject("image")
      )

    val thumbVm = obj.optJSONObject("contentImage")?.optJSONObject("thumbnailViewModel")
    val thumbUrl =
      extractSourcesMaxUrl(thumbVm?.optJSONObject("image"))
        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    var durationText = "Video"
    var isLive = false
    val overlays = thumbVm?.optJSONArray("overlays")
    if (overlays != null) {
      for (i in 0 until overlays.length()) {
        val badges =
          overlays
            .optJSONObject(i)
            ?.optJSONObject("thumbnailOverlayBadgeViewModel")
            ?.optJSONArray("thumbnailBadges")
            ?: continue
        for (j in 0 until badges.length()) {
          val badge = badges.optJSONObject(j)?.optJSONObject("thumbnailBadgeViewModel") ?: continue
          val txt = badge.optString("text").trim()
          if (txt.equals("LIVE", true)) {
            isLive = true
            durationText = "LIVE"
          } else if (txt.contains(":")) {
            durationText = txt
          }
        }
      }
    }

    val durationSec = parseDurationToSeconds(durationText)
    val isShort = forceShorts

    val channel = buildChannel(channelBrowseId, channelName, avatarUrl)
    val video =
      VideoItem(
        id = "yt_$videoId",
        title = title,
        channelId = channel.id,
        category = if (isShort) "Shorts" else defaultCategory,
        viewsText = viewsText,
        publishedAgo = if (isLive) "Live" else publishedAgo,
        durationText = durationText,
        durationSec = durationSec.coerceAtLeast(if (isShort) 30 else 180),
        isLive = isLive,
        isShort = isShort,
        fallbackThumbRes = R.drawable.img_thumb_tech_1796290841528,
        fallbackRawRes = R.raw.sample_tech,
        accentColorHex = channel.avatarColorHex,
        videoUrl = "https://www.youtube.com/watch?v=$videoId",
        youtubeVideoId = videoId,
        thumbnailUrl = thumbUrl,
        description = "$title — $channelName",
        baseLikes = 1400 + (abs(videoId.hashCode()) % 45000),
      )
    return video to channel
  }

  private fun parseReelItemRenderer(obj: JSONObject): Pair<VideoItem, Channel>? {
    val videoId = obj.optString("videoId").trim()
    if (videoId.length < 6) return null
    val title = extractText(obj.optJSONObject("headline")).ifBlank { "YouTube Short" }
    val views = extractText(obj.optJSONObject("viewCountText")).ifBlank { "Shorts" }
    val thumbUrl =
      extractLargestThumbnailUrl(obj.optJSONObject("thumbnail"))
        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    val channel = buildChannel("yt_shorts_${abs(videoId.hashCode())}", "YouTube Shorts", null)
    val video =
      VideoItem(
        id = "yt_$videoId",
        title = title,
        channelId = channel.id,
        category = "Shorts",
        viewsText = views,
        publishedAgo = "Shorts",
        durationText = "0:45",
        durationSec = 45,
        isShort = true,
        fallbackThumbRes = R.drawable.img_thumb_travel_1796290842567,
        fallbackRawRes = R.raw.sample_travel,
        accentColorHex = channel.avatarColorHex,
        videoUrl = "https://www.youtube.com/shorts/$videoId",
        youtubeVideoId = videoId,
        thumbnailUrl = thumbUrl,
        description = title,
        baseLikes = 5000 + (abs(videoId.hashCode()) % 90000),
      )
    return video to channel
  }

  private fun parseShortsLockupViewModel(obj: JSONObject): Pair<VideoItem, Channel>? {
    val videoId =
      obj
        .optJSONObject("onTap")
        ?.optJSONObject("innertubeCommand")
        ?.optJSONObject("reelWatchEndpoint")
        ?.optString("videoId")
        ?.trim()
        .orEmpty()
    if (videoId.length < 6) return null

    val overlay = obj.optJSONObject("overlayMetadata")
    val title =
      overlay?.optJSONObject("primaryText")?.optString("content").orEmpty().ifBlank { "YouTube Short" }
    val views =
      overlay?.optJSONObject("secondaryText")?.optString("content").orEmpty().ifBlank { "Shorts" }
    val thumbUrl =
      extractSourcesMaxUrl(obj.optJSONObject("thumbnail"))
        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

    val channel = buildChannel("yt_shorts_${abs(videoId.hashCode())}", "YouTube Shorts", null)
    val video =
      VideoItem(
        id = "yt_$videoId",
        title = title,
        channelId = channel.id,
        category = "Shorts",
        viewsText = views,
        publishedAgo = "Shorts",
        durationText = "0:45",
        durationSec = 45,
        isShort = true,
        fallbackThumbRes = R.drawable.img_thumb_travel_1796290842567,
        fallbackRawRes = R.raw.sample_travel,
        accentColorHex = channel.avatarColorHex,
        videoUrl = "https://www.youtube.com/shorts/$videoId",
        youtubeVideoId = videoId,
        thumbnailUrl = thumbUrl,
        description = title,
        baseLikes = 5000 + (abs(videoId.hashCode()) % 90000),
      )
    return video to channel
  }

  private fun parseChannelHeader(root: JSONObject, fallback: Channel): Channel {
    val header = root.optJSONObject("header") ?: return fallback
    val c4 = header.optJSONObject("c4TabbedHeaderRenderer")
    if (c4 != null) {
      val name = c4.optString("title").ifBlank { fallback.name }
      val subs = extractText(c4.optJSONObject("subscriberCountText")).ifBlank { fallback.subscriberCountText }
      val avatar = extractLargestThumbnailUrl(c4.optJSONObject("avatar")) ?: fallback.avatarUrl
      return fallback.copy(name = name, subscriberCountText = subs, avatarUrl = avatar)
    }
    val pageHeader = header.optJSONObject("pageHeaderRenderer")
    if (pageHeader != null) {
      val title = pageHeader.optString("pageTitle").ifBlank { fallback.name }
      return fallback.copy(name = title)
    }
    return fallback
  }

  private fun findSubscriberCountText(root: JSONObject): String? {
    var result: String? = null
    fun walk(node: Any?) {
      if (result != null) return
      when (node) {
        is JSONObject -> {
          if (node.has("videoOwnerRenderer")) {
            val sub =
              extractText(node.getJSONObject("videoOwnerRenderer").optJSONObject("subscriberCountText"))
            if (sub.isNotBlank()) {
              result = sub
              return
            }
          }
          val keys = node.keys()
          while (keys.hasNext()) {
            walk(node.opt(keys.next()))
          }
        }
        is JSONArray -> {
          for (i in 0 until node.length()) {
            walk(node.opt(i))
          }
        }
      }
    }
    walk(root)
    return result
  }

  private fun findLikeCount(root: JSONObject): Int? {
    var result: Int? = null
    fun walk(node: Any?) {
      if (result != null) return
      when (node) {
        is JSONObject -> {
          if (node.has("segmentedLikeDislikeButtonViewModel")) {
            val likeBtn =
              node
                .getJSONObject("segmentedLikeDislikeButtonViewModel")
                .optJSONObject("likeButtonViewModel")
                ?.optJSONObject("likeButtonViewModel")
                ?.optJSONObject("toggleButtonViewModel")
                ?.optJSONObject("toggleButtonViewModel")
                ?.optJSONObject("defaultButtonViewModel")
                ?.optJSONObject("buttonViewModel")
            val title = likeBtn?.optString("title").orEmpty()
            val parsed = parseCompactCountString(title)
            if (parsed != null) {
              result = parsed
              return
            }
          }
          val keys = node.keys()
          while (keys.hasNext()) {
            walk(node.opt(keys.next()))
          }
        }
        is JSONArray -> {
          for (i in 0 until node.length()) {
            walk(node.opt(i))
          }
        }
      }
    }
    walk(root)
    return result
  }

  private fun parseCompactCountString(text: String): Int? {
    val clean = text.trim().uppercase(Locale.US)
    if (clean.isEmpty()) return null
    val numPart = clean.filter { it.isDigit() || it == '.' }.toFloatOrNull() ?: return null
    return when {
      clean.endsWith("M") -> (numPart * 1_000_000f).toInt()
      clean.endsWith("K") -> (numPart * 1_000f).toInt()
      else -> numPart.toInt()
    }
  }

  private fun parseChaptersFromDescription(description: String): List<VideoChapter> {
    val regex = Regex("""(?m)^(\d{1,2}:)?(\d{1,2}):(\d{2})\s+[-–•]?\s*(.+)$""")
    return regex
      .findAll(description)
      .take(12)
      .mapNotNull { match ->
        val ts = match.value.substringBefore(" ").trim()
        val sec = parseDurationToSeconds(ts)
        val label = match.groupValues[4].trim()
        if (label.isNotEmpty()) VideoChapter(label, ts, sec * 1000L) else null
      }
      .toList()
  }

  private fun buildChannel(id: String, name: String, avatarUrl: String?): Channel {
    val cleanName = name.trim().ifBlank { "YouTube Creator" }
    val words = cleanName.split(" ").filter { it.isNotBlank() }
    val initials =
      when {
        words.size >= 2 -> "${words[0].first()}${words[1].first()}".uppercase(Locale.US)
        cleanName.length >= 2 -> cleanName.take(2).uppercase(Locale.US)
        else -> "YT"
      }
    val handle =
      "@" + cleanName.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").ifBlank { "creator" }
    val colorHex = paletteColors[abs(id.hashCode()) % paletteColors.size]
    return Channel(
      id = id,
      name = cleanName,
      handle = handle,
      subscriberCountText = "YouTube Channel",
      avatarColorHex = colorHex,
      avatarInitials = initials,
      avatarUrl = avatarUrl,
      isVerified = true,
      description = "$cleanName on StreamTube.",
    )
  }

  private fun extractText(obj: JSONObject?): String {
    if (obj == null) return ""
    if (obj.has("simpleText")) return obj.optString("simpleText").trim()
    val runs = obj.optJSONArray("runs") ?: return ""
    val sb = StringBuilder()
    for (i in 0 until runs.length()) {
      sb.append(runs.optJSONObject(i)?.optString("text").orEmpty())
    }
    return sb.toString().trim()
  }

  private fun extractLargestThumbnailUrl(thumbObj: JSONObject?): String? {
    val arr = thumbObj?.optJSONArray("thumbnails") ?: return null
    if (arr.length() == 0) return null
    val url = arr.optJSONObject(arr.length() - 1)?.optString("url").orEmpty()
    return normalizeUrl(url)
  }

  private fun extractSourcesMaxUrl(imageObj: JSONObject?): String? {
    val sources = imageObj?.optJSONArray("sources") ?: return null
    if (sources.length() == 0) return null
    val url = sources.optJSONObject(sources.length() - 1)?.optString("url").orEmpty()
    return normalizeUrl(url)
  }

  private fun normalizeUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
  }

  private fun hasLiveOverlay(obj: JSONObject): Boolean {
    val overlays = obj.optJSONArray("thumbnailOverlays") ?: return false
    for (i in 0 until overlays.length()) {
      val style =
        overlays
          .optJSONObject(i)
          ?.optJSONObject("thumbnailOverlayTimeStatusRenderer")
          ?.optString("style")
      if (style == "LIVE") return true
    }
    return false
  }

  private fun parseDurationToSeconds(durationText: String): Int {
    val parts = durationText.trim().split(":").mapNotNull { it.toIntOrNull() }
    return when (parts.size) {
      3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
      2 -> parts[0] * 60 + parts[1]
      1 -> parts[0]
      else -> 0
    }
  }

  private fun fetchText(url: String): String? {
    return runCatching {
      val request =
        Request.Builder()
          .url(url)
          .header("User-Agent", desktopUserAgent)
          .header("Accept-Language", "en-US,en;q=0.9")
          .build()
      httpClient.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        resp.body?.string()
      }
    }.getOrNull()
  }

  private fun postJson(url: String, jsonBody: JSONObject): JSONObject? {
    return runCatching {
      val mediaType = "application/json; charset=utf-8".toMediaType()
      val request =
        Request.Builder()
          .url(url)
          .post(jsonBody.toString().toRequestBody(mediaType))
          .header("User-Agent", desktopUserAgent)
          .header("Accept-Language", "en-US,en;q=0.9")
          .build()
      httpClient.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val text = resp.body?.string() ?: return@use null
        JSONObject(text)
      }
    }.getOrNull()
  }

  private fun ensureInnertubeKey(): String? {
    cachedInnertubeKey?.let { return it }
    val html = fetchText("https://www.youtube.com/?hl=en") ?: return null
    return extractInnertubeKey(html)?.also { cachedInnertubeKey = it }
  }

  private fun extractInnertubeKey(html: String): String? {
    val match = Regex(""""INNERTUBE_API_KEY"\s*:\s*"([^"]+)"""").find(html)
    return match?.groupValues?.getOrNull(1)
  }

  private fun extractJsonObjectAfterMarker(html: String, marker: String): String? {
    val patterns = listOf("var $marker =", "window[\"$marker\"] =", "\"$marker\":")
    var startIdx = -1
    for (p in patterns) {
      val idx = html.indexOf(p)
      if (idx != -1) {
        val braceIdx = html.indexOf('{', idx + p.length)
        if (braceIdx != -1) {
          startIdx = braceIdx
          break
        }
      }
    }
    if (startIdx == -1) return null

    var depth = 0
    var inString = false
    var escaped = false
    for (i in startIdx until html.length) {
      val c = html[i]
      if (escaped) {
        escaped = false
        continue
      }
      if (c == '\\' && inString) {
        escaped = true
        continue
      }
      if (c == '"') {
        inString = !inString
        continue
      }
      if (!inString) {
        if (c == '{') depth++
        else if (c == '}') {
          depth--
          if (depth == 0) {
            return html.substring(startIdx, i + 1)
          }
        }
      }
    }
    return null
  }

  private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
