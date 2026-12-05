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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class YouTubeFeedResult(
  val videos: List<VideoItem>,
  val channels: List<Channel>,
  val continuationToken: String? = null,
)

data class ResolvedStream(
  val videoUrl: String,
  val audioUrl: String? = null,
  val userAgent: String? = null,
  val isHls: Boolean = false,
)

data class YouTubeWatchDetails(
  val videoId: String,
  val fullDescription: String?,
  val subscriberCountText: String?,
  val likesEstimate: Int?,
  val resolvedStream: ResolvedStream?,
  val chapters: List<VideoChapter>,
  val relatedVideos: List<VideoItem>,
  val relatedChannels: List<Channel>,
  val comments: List<CommentItem>,
)

class YouTubeInnerTubeClient {
  private val consentCookie =
    Cookie.Builder()
      .name("SOCS")
      .value("CAESHAgBEhJnd3NfMjAyMzA4MTAtMF9SQzIaAmVuIAEaBgiA_LyaBg")
      .domain("youtube.com")
      .path("/")
      .build()

  private val cookieJar =
    object : CookieJar {
      private val store = mutableMapOf<String, MutableList<Cookie>>()

      override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val list = store.getOrPut(url.host) { mutableListOf() }
        cookies.forEach { c ->
          list.removeAll { it.name == c.name }
          list.add(c)
        }
      }

      override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val list = mutableListOf<Cookie>()
        if (url.host.endsWith("youtube.com")) {
          list.add(consentCookie)
        }
        store[url.host]?.let { list.addAll(it) }
        return list
      }
    }

  private val httpClient =
    OkHttpClient.Builder()
      .cookieJar(cookieJar)
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(12, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()

  // Clean cookie-free client with short timeouts for mobile InnerTube & mirror API calls
  private val mobileApiClient =
    OkHttpClient.Builder()
      .connectTimeout(4, TimeUnit.SECONDS)
      .readTimeout(5, TimeUnit.SECONDS)
      .followRedirects(true)
      .build()

  @Volatile private var cachedInnertubeKey: String? = null
  @Volatile private var cachedVisitorData: String? = null
  @Volatile private var cachedInvidiousInstances: List<String> = emptyList()

  private val desktopUserAgent =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Safari/537.36"

  private val androidVrUserAgent =
    "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"

  private val iosUserAgent =
    "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

  private val androidUserAgent =
    "com.google.android.youtube/20.10.38 (Linux; U; Android 15; Pixel 9) gzip"

  private val fallbackInvidiousInstances =
    listOf(
      "https://invidious.nerdvpn.de",
    )

  private val fallbackPipedInstances =
    listOf(
      "https://api.piped.private.coffee",
    )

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
      var continuation: String? = null

      val queries =
        when (category.lowercase(Locale.US)) {
          "all", "new to you" ->
            listOf(
              "trending videos today",
              "new hindi songs 2026",
              "latest tech review 2026",
              "viral gaming gameplay",
            )
          "music" -> listOf("latest hit songs official music video", "hindi bollywood songs 2026")
          "gaming" -> listOf("bgmi gaming gameplay 2026", "gta 6 ps5 gameplay")
          "tech" -> listOf("smartphone review unboxing 2026", "ai gadgets tech")
          "travel" -> listOf("4k travel vlog cinematic", "india travel documentary 4k")
          "live" -> listOf("live news stream", "lofi hip hop radio live")
          "coding" -> listOf("android kotlin jetpack compose tutorial", "full stack coding project")
          "cinema" -> listOf("official movie trailer 2026", "hindi dubbed action movie")
          "podcasts" -> listOf("podcast full episode interview", "tech entrepreneur podcast")
          else -> listOf(category)
        }

      // First try YouTube Home / Browse via InnerTube for "All"
      if (category.equals("All", true) || category.equals("New to you", true)) {
        val homeHtml = fetchText("https://www.youtube.com/?gl=$gl&hl=en")
        if (homeHtml != null) {
          extractConfigFromHtml(homeHtml)
          extractJsonObjectAfterMarker(homeHtml, "ytInitialData")?.let { jsonStr ->
            runCatching { JSONObject(jsonStr) }.getOrNull()?.let { root ->
              val parsed = parseVideosFromJson(root, "Trending", forceShorts = false)
              parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
              parsed.videos.filter { !it.isShort }.forEach { videos.putIfAbsent(it.id, it) }
              continuation = parsed.continuationToken
            }
          }
        }
      }

      // Always ensure a rich 25-40+ video initial feed by querying real YouTube search endpoints
      for (q in queries) {
        if (videos.size >= 30) break
        val extraParam = if (category.equals("Live", true)) "&sp=EgJAAQ%253D%253D" else ""
        val url = "https://www.youtube.com/results?search_query=${encode(q)}$extraParam&gl=$gl&hl=en"
        val html = fetchText(url) ?: continue
        extractConfigFromHtml(html)
        val jsonStr = extractJsonObjectAfterMarker(html, "ytInitialData") ?: continue
        val root = runCatching { JSONObject(jsonStr) }.getOrNull() ?: continue
        val parsed =
          parseVideosFromJson(
            root = root,
            defaultCategory = if (category == "All") "Trending" else category,
            forceShorts = false,
          )
        parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
        parsed.videos.filter { !it.isShort }.forEach { videos.putIfAbsent(it.id, it) }
        if (continuation == null) continuation = parsed.continuationToken
      }

      // Invidious fallback if YouTube HTML returned empty
      if (videos.isEmpty()) {
        val inv = fetchInvidiousSearch(queries.first())
        inv.channels.forEach { channels.putIfAbsent(it.id, it) }
        inv.videos.forEach { videos.putIfAbsent(it.id, it) }
      }

      YouTubeFeedResult(
        videos = videos.values.toList(),
        channels = channels.values.toList(),
        continuationToken = continuation,
      )
    }

  suspend fun fetchMoreSearchOrFeed(
    continuationToken: String?,
    fallbackQuery: String,
    category: String,
    forceShorts: Boolean = false,
  ): YouTubeFeedResult =
    withContext(Dispatchers.IO) {
      val gl = Locale.getDefault().country.ifBlank { "IN" }
      val key = cachedInnertubeKey ?: ensureInnertubeKey()
      if (!continuationToken.isNullOrBlank() && key != null) {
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
                    .put("gl", gl)
                    .apply { cachedVisitorData?.let { put("visitorData", it) } },
                ),
            )
            .put("continuation", continuationToken)

        val endpoint =
          if (category == "Trending" || category == "All") "browse" else "search"
        val json = postJson("https://www.youtube.com/youtubei/v1/$endpoint?key=$key", payload)
        if (json != null) {
          val parsed = parseVideosFromJson(json, category, forceShorts = forceShorts)
          if (parsed.videos.isNotEmpty()) {
            return@withContext parsed
          }
        }
      }

      // Fallback query if continuation token expired or wasn't present
      val url =
        "https://www.youtube.com/results?search_query=${encode(fallbackQuery)}&gl=$gl&hl=en"
      val html = fetchText(url) ?: return@withContext YouTubeFeedResult(emptyList(), emptyList())
      extractConfigFromHtml(html)
      val jsonStr =
        extractJsonObjectAfterMarker(html, "ytInitialData")
          ?: return@withContext YouTubeFeedResult(emptyList(), emptyList())
      val root =
        runCatching { JSONObject(jsonStr) }.getOrNull()
          ?: return@withContext YouTubeFeedResult(emptyList(), emptyList())
      parseVideosFromJson(root, category, forceShorts = forceShorts)
    }

  suspend fun fetchShortsFeed(): YouTubeFeedResult =
    withContext(Dispatchers.IO) {
      val gl = Locale.getDefault().country.ifBlank { "IN" }
      val videos = linkedMapOf<String, VideoItem>()
      val channels = linkedMapOf<String, Channel>()
      var continuation: String? = null

      val urls =
        listOf(
          "https://www.youtube.com/hashtag/shorts?gl=$gl&hl=en",
          "https://www.youtube.com/results?search_query=%23shorts+trending&gl=$gl&hl=en",
          "https://www.youtube.com/results?search_query=%23shorts+music+comedy&gl=$gl&hl=en",
        )
      for (url in urls) {
        if (videos.size >= 25) break
        val html = fetchText(url) ?: continue
        extractConfigFromHtml(html)
        val jsonStr = extractJsonObjectAfterMarker(html, "ytInitialData") ?: continue
        val root = runCatching { JSONObject(jsonStr) }.getOrNull() ?: continue
        val parsed = parseVideosFromJson(root, defaultCategory = "Shorts", forceShorts = true)
        parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
        parsed.videos.forEach { videos.putIfAbsent(it.id, it.copy(isShort = true)) }
        if (continuation == null) continuation = parsed.continuationToken
      }

      YouTubeFeedResult(
        videos = videos.values.toList(),
        channels = channels.values.toList(),
        continuationToken = continuation,
      )
    }

  suspend fun searchVideos(query: String): YouTubeFeedResult =
    withContext(Dispatchers.IO) {
      val cleanQuery = query.trim()
      if (cleanQuery.isEmpty()) return@withContext YouTubeFeedResult(emptyList(), emptyList())

      val gl = Locale.getDefault().country.ifBlank { "IN" }
      val videos = linkedMapOf<String, VideoItem>()
      val channels = linkedMapOf<String, Channel>()
      var continuation: String? = null

      val searchUrl =
        "https://www.youtube.com/results?search_query=${encode(cleanQuery)}&gl=$gl&hl=en"
      val html = fetchText(searchUrl)
      if (html != null) {
        extractConfigFromHtml(html)
        val jsonStr = extractJsonObjectAfterMarker(html, "ytInitialData")
        if (jsonStr != null) {
          val root = runCatching { JSONObject(jsonStr) }.getOrNull()
          if (root != null) {
            val parsed = parseVideosFromJson(root, defaultCategory = "Search", forceShorts = false)
            parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
            parsed.videos.forEach { videos.putIfAbsent(it.id, it) }
            continuation = parsed.continuationToken
          }
        }
      }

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
                      .put("gl", gl)
                      .apply { cachedVisitorData?.let { put("visitorData", it) } },
                  ),
              )
              .put("query", cleanQuery)
          val jsonResponse = postJson("https://www.youtube.com/youtubei/v1/search?key=$key", payload)
          if (jsonResponse != null) {
            val parsed =
              parseVideosFromJson(jsonResponse, defaultCategory = "Search", forceShorts = false)
            parsed.channels.forEach { channels.putIfAbsent(it.id, it) }
            parsed.videos.forEach { videos.putIfAbsent(it.id, it) }
            continuation = parsed.continuationToken
          }
        }
      }

      if (videos.isEmpty()) {
        val inv = fetchInvidiousSearch(cleanQuery)
        inv.channels.forEach { channels.putIfAbsent(it.id, it) }
        inv.videos.forEach { videos.putIfAbsent(it.id, it) }
      }

      YouTubeFeedResult(
        videos = videos.values.toList(),
        channels = channels.values.toList(),
        continuationToken = continuation,
      )
    }

  suspend fun fetchSearchSuggestions(query: String): List<String> =
    withContext(Dispatchers.IO) {
      val q = query.trim()
      if (q.isEmpty()) return@withContext emptyList()
      val gl = Locale.getDefault().country.ifBlank { "IN" }
      val encoded = encode(q)
      val urls =
        listOf(
          "https://suggestqueries.google.com/complete/search?client=firefox&ds=yt&hl=en&gl=$gl&q=$encoded",
          "https://suggestqueries-clients6.youtube.com/complete/search?client=youtube&ds=yt&hl=en&gl=$gl&q=$encoded",
          "https://clients1.google.com/complete/search?client=youtube&ds=yt&hl=en&gl=$gl&q=$encoded",
        )
      for (url in urls) {
        val raw = fetchText(url) ?: continue
        val parsed =
          runCatching {
            val start = raw.indexOf('[')
            val end = raw.lastIndexOf(']')
            if (start == -1 || end <= start) return@runCatching emptyList()
            val outer = JSONArray(raw.substring(start, end + 1))
            val inner = outer.optJSONArray(1) ?: return@runCatching emptyList()
            buildList {
              for (i in 0 until inner.length()) {
                val rawItem = inner.opt(i)
                val text =
                  when (rawItem) {
                    is String -> rawItem.trim()
                    is JSONArray -> rawItem.optString(0).trim()
                    else -> ""
                  }
                if (text.isNotEmpty()) add(text)
              }
            }.distinct().take(12)
          }.getOrDefault(emptyList())
        if (parsed.isNotEmpty()) return@withContext parsed
      }
      emptyList()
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
      extractConfigFromHtml(html)
      val jsonStr =
        extractJsonObjectAfterMarker(html, "ytInitialData")
          ?: return@withContext YouTubeFeedResult(emptyList(), emptyList())
      val root =
        runCatching { JSONObject(jsonStr) }.getOrNull()
          ?: return@withContext YouTubeFeedResult(emptyList(), emptyList())

      val parsed = parseVideosFromJson(root, defaultCategory = "Channel", forceShorts = false)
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
        continuationToken = parsed.continuationToken,
      )
    }

  suspend fun fetchWatchDetails(youtubeVideoId: String): YouTubeWatchDetails =
    coroutineScope {
      val streamDeferred = async { resolvePlayableStream(youtubeVideoId) }
      val metaDeferred = async { fetchWatchDetailsMetadata(youtubeVideoId) }
      val meta = metaDeferred.await()
      meta.copy(resolvedStream = streamDeferred.await())
    }

  suspend fun fetchWatchDetailsMetadata(youtubeVideoId: String): YouTubeWatchDetails =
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
        extractConfigFromHtml(watchHtml)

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

      // InnerTube /next fallback if watch HTML didn't yield related Up Next videos
      if (relatedVideos.size < 4) {
        val key = cachedInnertubeKey ?: ensureInnertubeKey()
        if (key != null) {
          val gl = Locale.getDefault().country.ifBlank { "IN" }
          val nextPayload =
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
                      .put("gl", gl)
                      .apply { cachedVisitorData?.let { put("visitorData", it) } },
                  ),
              )
              .put("videoId", youtubeVideoId)
          postJson("https://www.youtube.com/youtubei/v1/next?key=$key", nextPayload)?.let { nextRoot ->
            val parsed = parseVideosFromJson(nextRoot, defaultCategory = "Up Next", forceShorts = false)
            parsed.channels.forEach { relatedChannels.putIfAbsent(it.id, it) }
            parsed.videos
              .filter { it.youtubeVideoId != youtubeVideoId && !it.isShort }
              .forEach { relatedVideos.putIfAbsent(it.id, it) }
            if (subscriberCountText == null) subscriberCountText = findSubscriberCountText(nextRoot)
            if (likesEstimate == null) likesEstimate = findLikeCount(nextRoot)
          }
        }
      }

      YouTubeWatchDetails(
        videoId = youtubeVideoId,
        fullDescription = fullDescription,
        subscriberCountText = subscriberCountText,
        likesEstimate = likesEstimate,
        resolvedStream = null,
        chapters = chapters,
        relatedVideos = relatedVideos.values.toList(),
        relatedChannels = relatedChannels.values.toList(),
        comments = comments,
      )
    }

  suspend fun resolvePlayableStream(videoId: String): ResolvedStream? =
    withContext(Dispatchers.IO) {
      withTimeoutOrNull(3_400L) {
        coroutineScope {
          val innertubeTask = async { resolveViaInnertubeFast(videoId) }
          val mirrorsTask = async { withTimeoutOrNull(2_400L) { resolveViaMirrorsParallel(videoId) } }
          innertubeTask.await() ?: mirrorsTask.await()
        }
      }
    }

  private data class InnertubeClientSpec(
    val clientName: String,
    val clientVersion: String,
    val clientIdHeader: String,
    val userAgent: String,
    val isBrowserClient: Boolean = false,
    val extraFields: JSONObject.() -> Unit,
  )

  private suspend fun resolveViaInnertubeFast(videoId: String): ResolvedStream? =
    coroutineScope {
      val key = cachedInnertubeKey ?: ensureInnertubeKey() ?: return@coroutineScope null
      val specs =
        listOf(
          InnertubeClientSpec(
            clientName = "ANDROID_VR",
            clientVersion = "1.62.27",
            clientIdHeader = "28",
            userAgent = androidVrUserAgent,
            extraFields = {
              put("deviceMake", "Oculus")
              put("deviceModel", "Quest 3")
              put("osName", "Android")
              put("osVersion", "12L")
              put("androidSdkVersion", 32)
            },
          ),
          InnertubeClientSpec(
            clientName = "ANDROID",
            clientVersion = "20.10.38",
            clientIdHeader = "3",
            userAgent = androidUserAgent,
            extraFields = {
              put("deviceMake", "Google")
              put("deviceModel", "Pixel 9")
              put("osName", "Android")
              put("osVersion", "15")
              put("androidSdkVersion", 35)
            },
          ),
          InnertubeClientSpec(
            clientName = "IOS",
            clientVersion = "20.10.4",
            clientIdHeader = "5",
            userAgent = iosUserAgent,
            extraFields = {
              put("deviceMake", "Apple")
              put("deviceModel", "iPhone16,2")
              put("osName", "iPhone")
              put("osVersion", "18.3.2.22D82")
            },
          ),
        )

      val results =
        specs.map { spec ->
          async {
            val candidate = queryInnertubeClient(videoId, key, spec) ?: return@async null
            if (verifyStreamPlayable(candidate)) candidate else null
          }
        }.awaitAll()
      results.firstOrNull { it != null }
    }

  private fun queryInnertubeClient(
    videoId: String,
    key: String,
    spec: InnertubeClientSpec,
  ): ResolvedStream? {
    val gl = Locale.getDefault().country.ifBlank { "US" }
    val clientJson =
      JSONObject()
        .put("clientName", spec.clientName)
        .put("clientVersion", spec.clientVersion)
        .put("hl", "en")
        .put("gl", gl)
        .apply {
          if (spec.isBrowserClient) {
            cachedVisitorData?.let { put("visitorData", it) }
          }
          spec.extraFields(this)
        }

    val payload =
      JSONObject()
        .put(
          "context",
          JSONObject()
            .put("client", clientJson)
            .apply {
              if (spec.clientName == "TVHTML5_SIMPLY_EMBEDDED_PLAYER") {
                put(
                  "thirdParty",
                  JSONObject().put("embedUrl", "https://www.youtube.com/watch?v=$videoId"),
                )
              }
            },
        )
        .put("videoId", videoId)
        .put("contentCheckOk", true)
        .put("racyCheckOk", true)

    val headers =
      mutableMapOf(
        "User-Agent" to spec.userAgent,
        "X-YouTube-Client-Name" to spec.clientIdHeader,
        "X-YouTube-Client-Version" to spec.clientVersion,
      )
    if (spec.isBrowserClient) {
      headers["Origin"] = "https://www.youtube.com"
    }

    val resp =
      postJson(
        url = "https://www.youtube.com/youtubei/v1/player?key=$key",
        jsonBody = payload,
        extraHeaders = headers,
        useCookieJar = spec.isBrowserClient,
      ) ?: return null

    if (cachedVisitorData == null) {
      resp.optJSONObject("responseContext")?.optString("visitorData")?.takeIf { it.isNotBlank() }?.let {
        cachedVisitorData = it
      }
    }

    val status = resp.optJSONObject("playabilityStatus")?.optString("status")
    if (status != "OK") return null

    val streamingData = resp.optJSONObject("streamingData") ?: return null

    // 1. Prefer progressive 720p+ muxed MP4 if available
    val formats = streamingData.optJSONArray("formats")
    var best360Muxed: String? = null
    if (formats != null) {
      for (i in 0 until formats.length()) {
        val f = formats.optJSONObject(i) ?: continue
        val url = f.optString("url")
        if (!url.startsWith("https://")) continue
        val itag = f.optInt("itag", 0)
        if (itag == 22 || f.optInt("height", 0) >= 720) {
          return ResolvedStream(videoUrl = url, userAgent = spec.userAgent)
        }
        if (itag == 18 || best360Muxed == null) best360Muxed = url
      }
    }

    // 2. Adaptive H.264 (avc1) video (up to 720p) + M4A audio via ExoPlayer MergingMediaSource
    // Restrict to avc1 (H.264) because AV1 (av01) causes audio-only black screens on many Android phones
    val adaptive = streamingData.optJSONArray("adaptiveFormats")
    if (adaptive != null) {
      var bestVideoUrl: String? = null
      var bestHeight = 0
      var bestAudioUrl: String? = null
      var bestBitrate = 0

      for (i in 0 until adaptive.length()) {
        val f = adaptive.optJSONObject(i) ?: continue
        val url = f.optString("url")
        if (!url.startsWith("https://")) continue
        val mime = f.optString("mimeType")
        if (mime.startsWith("video/mp4") && mime.contains("avc1", ignoreCase = true)) {
          val h = f.optInt("height", 0)
          if (h in 1..720 && h > bestHeight) {
            bestHeight = h
            bestVideoUrl = url
          }
        } else if (mime.startsWith("audio/mp4")) {
          val br = f.optInt("bitrate", 0)
          if (br > bestBitrate) {
            bestBitrate = br
            bestAudioUrl = url
          }
        }
      }
      if (bestVideoUrl != null && bestAudioUrl != null) {
        return ResolvedStream(
          videoUrl = bestVideoUrl,
          audioUrl = bestAudioUrl,
          userAgent = spec.userAgent,
        )
      }
    }

    if (best360Muxed != null) {
      return ResolvedStream(videoUrl = best360Muxed, userAgent = spec.userAgent)
    }

    // 3. Fallback to HLS manifest (verified via probe before passing to ExoPlayer)
    val hlsUrl = streamingData.optString("hlsManifestUrl")
    if (hlsUrl.startsWith("https://")) {
      return ResolvedStream(videoUrl = hlsUrl, userAgent = spec.userAgent, isHls = true)
    }

    return null
  }

  private fun verifyStreamPlayable(stream: ResolvedStream): Boolean {
    return runCatching {
      val ua = stream.userAgent ?: desktopUserAgent
      if (stream.isHls) {
        val req = Request.Builder().url(stream.videoUrl).header("User-Agent", ua).build()
        mobileApiClient.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) return@use false
          val body = resp.body?.string().orEmpty()
          if (!body.contains("#EXTM3U")) return@use false
          val mediaLine =
            body.lineSequence()
              .map { it.trim() }
              .firstOrNull { it.startsWith("https://") }
              ?: return@use true
          val segReq = Request.Builder().url(mediaLine).header("User-Agent", ua).build()
          mobileApiClient.newCall(segReq).execute().use { segResp -> segResp.isSuccessful }
        }
      } else {
        val vReq =
          Request.Builder()
            .url(stream.videoUrl)
            .header("User-Agent", ua)
            .header("Range", "bytes=0-1023")
            .build()
        val vOk = mobileApiClient.newCall(vReq).execute().use { it.code in 200..299 }
        if (!vOk) return@runCatching false
        val aUrl = stream.audioUrl ?: return@runCatching true
        val aReq =
          Request.Builder()
            .url(aUrl)
            .header("User-Agent", ua)
            .header("Range", "bytes=0-1023")
            .build()
        mobileApiClient.newCall(aReq).execute().use { it.code in 200..299 }
      }
    }.getOrDefault(false)
  }

  private suspend fun resolveViaMirrorsParallel(videoId: String): ResolvedStream? =
    coroutineScope {
      val pipedTasks =
        fallbackPipedInstances.map { base ->
          async {
            resolveSinglePiped(base, videoId)?.takeIf { verifyStreamPlayable(it) }
          }
        }
      pipedTasks.awaitAll().firstOrNull { it != null }
    }

  private fun resolveSinglePiped(base: String, videoId: String): ResolvedStream? {
    val text = fetchFastText("$base/streams/$videoId") ?: return null
    val json = runCatching { JSONObject(text) }.getOrNull() ?: return null

    val videoStreams = json.optJSONArray("videoStreams")
    val audioStreams = json.optJSONArray("audioStreams")

    var bestMuxedUrl: String? = null
    var bestAdaptiveVideo: String? = null
    var bestHeight = 0

    if (videoStreams != null) {
      for (i in 0 until videoStreams.length()) {
        val vs = videoStreams.optJSONObject(i) ?: continue
        val url = vs.optString("url")
        if (!url.startsWith("https://")) continue
        val videoOnly = vs.optBoolean("videoOnly", true)
        val mime = vs.optString("mimeType")
        val height = vs.optInt("height", 0)
        if (!videoOnly && mime.contains("mp4")) {
          if (height >= 720) return ResolvedStream(videoUrl = url)
          if (bestMuxedUrl == null) bestMuxedUrl = url
        } else if (videoOnly && mime.contains("mp4") && height in 1..1080 && height > bestHeight) {
          bestHeight = height
          bestAdaptiveVideo = url
        }
      }
    }

    if (bestAdaptiveVideo != null && audioStreams != null) {
      var bestAudio: String? = null
      var bestBr = 0
      for (i in 0 until audioStreams.length()) {
        val a = audioStreams.optJSONObject(i) ?: continue
        val url = a.optString("url")
        val mime = a.optString("mimeType")
        val br = a.optInt("bitrate", 0)
        if (url.startsWith("https://") && mime.contains("mp4") && br > bestBr) {
          bestBr = br
          bestAudio = url
        }
      }
      if (bestAudio != null) {
        return ResolvedStream(videoUrl = bestAdaptiveVideo, audioUrl = bestAudio)
      }
    }

    if (bestMuxedUrl != null) return ResolvedStream(videoUrl = bestMuxedUrl)

    val hls = json.optString("hls")
    if (hls.startsWith("https://")) {
      return ResolvedStream(videoUrl = hls, isHls = true)
    }
    return null
  }

  private fun resolveSingleInvidious(base: String, videoId: String): ResolvedStream? {
    val text = fetchFastText("$base/api/v1/videos/$videoId?local=true") ?: return null
    val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
    val formats = json.optJSONArray("formatStreams")
    var bestUrl: String? = null
    if (formats != null) {
      for (i in 0 until formats.length()) {
        val f = formats.optJSONObject(i) ?: continue
        val url = f.optString("url")
        if (url.isBlank()) continue
        val fullUrl = if (url.startsWith("/")) "$base$url" else url
        if (!fullUrl.startsWith("https://")) continue
        val quality = f.optString("qualityLabel")
        if (quality.contains("720")) return ResolvedStream(videoUrl = fullUrl)
        if (bestUrl == null) bestUrl = fullUrl
      }
    }
    if (bestUrl != null) return ResolvedStream(videoUrl = bestUrl)

    val hlsUrl = json.optString("hlsUrl")
    if (hlsUrl.startsWith("https://") || hlsUrl.startsWith("/")) {
      val fullHls = if (hlsUrl.startsWith("/")) "$base$hlsUrl" else hlsUrl
      return ResolvedStream(videoUrl = fullHls, isHls = true)
    }
    return null
  }

  private fun fetchInvidiousSearch(query: String): YouTubeFeedResult {
    val instances = getInvidiousInstances()
    for (base in instances) {
      val text = fetchText("$base/api/v1/search?q=${encode(query)}&type=video") ?: continue
      val arr = runCatching { JSONArray(text) }.getOrNull() ?: continue
      val videos = mutableListOf<VideoItem>()
      val channels = mutableListOf<Channel>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val videoId = obj.optString("videoId").trim()
        val title = obj.optString("title").trim()
        if (videoId.length < 6 || title.isBlank()) continue
        val author = obj.optString("author").ifBlank { "YouTube Creator" }
        val authorId = obj.optString("authorId").ifBlank { "yt_ch_${abs(author.hashCode())}" }
        val lengthSec = obj.optInt("lengthSeconds", 180)
        val views = obj.optLong("viewCount", 0L)
        val viewsText = if (views > 0) "${formatCount(views)} views" else "YouTube"
        val published = obj.optString("publishedText").ifBlank { "Recently" }
        val thumb = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val channel = buildChannel(authorId, author, null)
        channels.add(channel)
        videos.add(
          VideoItem(
            id = "yt_$videoId",
            title = title,
            channelId = channel.id,
            category = "Search",
            viewsText = viewsText,
            publishedAgo = published,
            durationText = formatDuration(lengthSec),
            durationSec = lengthSec.coerceAtLeast(30),
            isLive = obj.optBoolean("liveNow", false),
            isShort = false,
            fallbackThumbRes = R.drawable.img_thumb_tech_1796290841528,
            fallbackRawRes = R.raw.sample_tech,
            accentColorHex = channel.avatarColorHex,
            videoUrl = "https://www.youtube.com/watch?v=$videoId",
            youtubeVideoId = videoId,
            thumbnailUrl = thumb,
            description = obj.optString("description").ifBlank { title },
            baseLikes = 1200,
          )
        )
      }
      if (videos.isNotEmpty()) {
        return YouTubeFeedResult(videos, channels.distinctBy { it.id })
      }
    }
    return YouTubeFeedResult(emptyList(), emptyList())
  }

  private fun getInvidiousInstances(): List<String> {
    if (cachedInvidiousInstances.isNotEmpty()) return cachedInvidiousInstances
    val dynamic =
      runCatching {
        val raw = fetchText("https://api.invidious.io/instances.json?sort_by=health") ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        buildList {
          for (i in 0 until arr.length()) {
            val pair = arr.optJSONArray(i) ?: continue
            val meta = pair.optJSONObject(1) ?: continue
            if (meta.optString("type") == "https" && meta.optBoolean("api", false)) {
              val uri = meta.optString("uri").trimEnd('/')
              if (uri.startsWith("https://")) add(uri)
            }
          }
        }.take(6)
      }.getOrDefault(emptyList())
    val merged = (dynamic + fallbackInvidiousInstances).distinct()
    cachedInvidiousInstances = merged
    return merged
  }

  private fun parseVideosFromJson(
    root: JSONObject,
    defaultCategory: String,
    forceShorts: Boolean,
  ): YouTubeFeedResult {
    val videos = linkedMapOf<String, VideoItem>()
    val channels = linkedMapOf<String, Channel>()
    var continuationToken: String? = null

    fun walk(node: Any?) {
      when (node) {
        is JSONObject -> {
          if (continuationToken == null && node.has("continuationItemRenderer")) {
            val token =
              node
                .optJSONObject("continuationItemRenderer")
                ?.optJSONObject("continuationEndpoint")
                ?.optJSONObject("continuationCommand")
                ?.optString("token")
                .orEmpty()
            if (token.isNotBlank()) continuationToken = token
          }
          if (continuationToken == null && node.has("nextContinuationData")) {
            val token =
              node.optJSONObject("nextContinuationData")?.optString("continuation").orEmpty()
            if (token.isNotBlank()) continuationToken = token
          }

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
    return YouTubeFeedResult(videos.values.toList(), channels.values.toList(), continuationToken)
  }

  private fun parseClassicVideoRenderer(
    obj: JSONObject,
    defaultCategory: String,
    forceShorts: Boolean,
  ): Pair<VideoItem, Channel>? {
    val videoId = obj.optString("videoId").trim()
    if (videoId.length < 6) return null

    val title = extractText(obj.optJSONObject("title")).ifBlank { return null }

    val ownerObj =
      obj.optJSONObject("ownerText")
        ?: obj.optJSONObject("longBylineText")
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
      lengthText.isBlank() && (viewsText.contains("watching", true) || hasLiveOverlay(obj))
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

    val channel = buildChannel(id = channelBrowseId, name = channelName, avatarUrl = channelAvatar)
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
    val channel = buildChannel(channelBrowseId, channelName, avatarUrl)
    val video =
      VideoItem(
        id = "yt_$videoId",
        title = title,
        channelId = channel.id,
        category = if (forceShorts) "Shorts" else defaultCategory,
        viewsText = viewsText,
        publishedAgo = if (isLive) "Live" else publishedAgo,
        durationText = durationText,
        durationSec = durationSec.coerceAtLeast(if (forceShorts) 30 else 180),
        isLive = isLive,
        isShort = forceShorts,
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
      val subs =
        extractText(c4.optJSONObject("subscriberCountText")).ifBlank { fallback.subscriberCountText }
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
              extractText(
                node.getJSONObject("videoOwnerRenderer").optJSONObject("subscriberCountText")
              )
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

  private fun formatCount(n: Long): String {
    return when {
      n >= 1_000_000_000L -> String.format(Locale.US, "%.1fB", n / 1_000_000_000.0)
      n >= 1_000_000L -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
      n >= 1_000L -> String.format(Locale.US, "%.1fK", n / 1_000.0)
      else -> n.toString()
    }
  }

  private fun formatDuration(sec: Int): String {
    if (sec <= 0) return "Video"
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
  }

  private fun fetchFastText(url: String): String? {
    return runCatching {
      val request =
        Request.Builder()
          .url(url)
          .header("User-Agent", desktopUserAgent)
          .header("Accept-Language", "en-US,en;q=0.9")
          .build()
      mobileApiClient.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        resp.body?.string()
      }
    }.getOrNull()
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

  private fun postJson(
    url: String,
    jsonBody: JSONObject,
    extraHeaders: Map<String, String> = emptyMap(),
    useCookieJar: Boolean = true,
  ): JSONObject? {
    return runCatching {
      val mediaType = "application/json; charset=utf-8".toMediaType()
      val builder =
        Request.Builder()
          .url(url)
          .post(jsonBody.toString().toRequestBody(mediaType))
          .header("Accept-Language", "en-US,en;q=0.9")
      if (!extraHeaders.containsKey("User-Agent")) {
        builder.header("User-Agent", desktopUserAgent)
      }
      extraHeaders.forEach { (k, v) -> builder.header(k, v) }
      val client = if (useCookieJar) httpClient else mobileApiClient
      client.newCall(builder.build()).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val text = resp.body?.string() ?: return@use null
        JSONObject(text)
      }
    }.getOrNull()
  }

  private fun ensureInnertubeKey(): String? {
    cachedInnertubeKey?.let { return it }
    val html = fetchText("https://www.youtube.com/?hl=en") ?: return null
    extractConfigFromHtml(html)
    return cachedInnertubeKey
  }

  private fun extractConfigFromHtml(html: String) {
    if (cachedInnertubeKey == null) {
      Regex(""""INNERTUBE_API_KEY"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1)?.let {
        cachedInnertubeKey = it
      }
    }
    if (cachedVisitorData == null) {
      Regex(""""VISITOR_DATA"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1)?.let {
        cachedVisitorData = it
      } ?: Regex(""""visitorData"\s*:\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1)?.let {
        cachedVisitorData = it
      }
    }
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
