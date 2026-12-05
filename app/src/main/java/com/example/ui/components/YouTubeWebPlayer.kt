package com.example.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.PlaybackEngineMode
import com.example.player.VideoPlayerManager

private class BackgroundAwareWebView(context: Context) : WebView(context) {
  var keepAliveInBackground: Boolean = true

  override fun onWindowVisibilityChanged(visibility: Int) {
    if (keepAliveInBackground && visibility != View.VISIBLE) {
      super.onWindowVisibilityChanged(View.VISIBLE)
    } else {
      super.onWindowVisibilityChanged(visibility)
    }
  }
}

private fun configureYouTubeCookies(webView: WebView) {
  val cm = CookieManager.getInstance()
  cm.setAcceptCookie(true)
  cm.setAcceptThirdPartyCookies(webView, true)
  listOf(
    "https://www.youtube.com",
    "https://m.youtube.com",
    "https://www.youtube-nocookie.com",
  ).forEach { origin ->
    val existing = cm.getCookie(origin).orEmpty()
    if (!existing.contains("SOCS=")) {
      cm.setCookie(
        origin,
        "SOCS=CAESHAgBEhJnd3NfMjAyMzA4MTAtMF9SQzIaAmVuIAEaBgiA_LyaBg; Domain=.youtube.com; Path=/; Secure",
      )
    }
    if (!existing.contains("PREF=")) {
      cm.setCookie(
        origin,
        "PREF=f6=400&hl=en&autoplay=1; Domain=.youtube.com; Path=/; Secure",
      )
    }
  }
  cm.flush()
}

private fun cleanChromeUserAgent(rawUa: String): String =
  rawUa.replace("; wv)", ")").replace("Version/4.0 ", "")

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeWebPlayer(
  videoId: String,
  engineMode: PlaybackEngineMode,
  backgroundPlayEnabled: Boolean,
  fillViewport: Boolean = false,
  playerManager: VideoPlayerManager,
  modifier: Modifier = Modifier,
) {
  var webViewRef by remember { mutableStateOf<BackgroundAwareWebView?>(null) }
  var loadedKey by remember { mutableStateOf<String?>(null) }
  var fallbackStage by remember(videoId) { mutableIntStateOf(0) }
  var activeStageEpoch by remember(videoId) { mutableIntStateOf(0) }
  val currentVideoId by rememberUpdatedState(videoId)
  val currentEngineMode by rememberUpdatedState(engineMode)
  val mainHandler = remember { Handler(Looper.getMainLooper()) }

  fun stopOldPollAndPrepareLoad(wv: WebView) {
    activeStageEpoch += 1
    wv.stopLoading()
    wv.evaluateJavascript(
      "if(window.__stPoll){clearInterval(window.__stPoll);window.__stPoll=null;}window.__stBotSent=true;window.__stEndedSent=false;window.__stFirstFrameSent=false;window.__stUserPaused=false;",
      null,
    )
  }

  fun loadYouTubeEmbed(wv: WebView, vid: String, useNoCookie: Boolean) {
    stopOldPollAndPrepareLoad(wv)
    val host = if (useNoCookie) "https://www.youtube-nocookie.com" else "https://www.youtube.com"
    val url =
      "$host/embed/$vid?autoplay=1&playsinline=1&rel=0&modestbranding=1&iv_load_policy=3&enablejsapi=1"
    wv.loadUrl(url, mapOf("Referer" to "https://www.youtube.com/"))
  }

  fun loadMobileWatch(wv: WebView, vid: String) {
    stopOldPollAndPrepareLoad(wv)
    wv.loadUrl("https://m.youtube.com/watch?v=$vid")
  }

  fun advanceFallbackStage(sourceEpoch: Int, reason: String) {
    if (sourceEpoch != activeStageEpoch) return
    val wv = webViewRef ?: return
    val vid = currentVideoId
    fallbackStage += 1
    when (fallbackStage) {
      1 -> {
        if (currentEngineMode == PlaybackEngineMode.YOUTUBE_EMBED) {
          loadYouTubeEmbed(wv, vid, useNoCookie = true)
        } else {
          loadYouTubeEmbed(wv, vid, useNoCookie = false)
        }
      }
      2 -> {
        if (currentEngineMode == PlaybackEngineMode.YOUTUBE_EMBED) {
          loadMobileWatch(wv, vid)
        } else {
          loadYouTubeEmbed(wv, vid, useNoCookie = true)
        }
      }
      else -> {
        playerManager.onWebPlaybackBlocked(reason)
      }
    }
  }

  DisposableEffect(playerManager) {
    playerManager.webCommandHandler = { cmd ->
      mainHandler.post {
        val wv = webViewRef ?: return@post
        when {
          cmd == "play" ->
            wv.evaluateJavascript(
              "window.__stUserPaused=false;var v=document.querySelector('video');if(v)v.play();",
              null,
            )
          cmd == "pause" ->
            wv.evaluateJavascript(
              "window.__stUserPaused=true;var v=document.querySelector('video');if(v)v.pause();",
              null,
            )
          cmd == "stop" ->
            wv.evaluateJavascript(
              "window.__stUserPaused=true;var v=document.querySelector('video');if(v){v.pause();v.src='';}",
              null,
            )
          cmd == "mute" ->
            wv.evaluateJavascript(
              "window.__stUserMuted=true;var v=document.querySelector('video');if(v)v.muted=true;",
              null,
            )
          cmd == "unmute" ->
            wv.evaluateJavascript(
              "window.__stUserMuted=false;var v=document.querySelector('video');if(v)v.muted=false;",
              null,
            )
          cmd.startsWith("seekTo:") -> {
            val sec = cmd.removePrefix("seekTo:")
            wv.evaluateJavascript(
              "var v=document.querySelector('video');if(v)v.currentTime=$sec;",
              null,
            )
          }
          cmd.startsWith("loadEmbed:") -> {
            val vid = cmd.removePrefix("loadEmbed:").trim()
            val targetKey = "${PlaybackEngineMode.YOUTUBE_EMBED.name}:$vid"
            if (vid.isNotEmpty() && loadedKey != targetKey) {
              loadedKey = targetKey
              fallbackStage = 0
              loadYouTubeEmbed(wv, vid, useNoCookie = false)
            }
          }
          cmd.startsWith("loadWatch:") -> {
            val vid = cmd.removePrefix("loadWatch:").trim()
            val targetKey = "${PlaybackEngineMode.YOUTUBE_MOBILE_WEB.name}:$vid"
            if (vid.isNotEmpty() && loadedKey != targetKey) {
              loadedKey = targetKey
              fallbackStage = 0
              loadMobileWatch(wv, vid)
            }
          }
          cmd.startsWith("speed:") -> {
            val spd = cmd.removePrefix("speed:")
            wv.evaluateJavascript(
              "window.__stDesiredSpeed=$spd;var v=document.querySelector('video');if(v)v.playbackRate=$spd;",
              null,
            )
          }
        }
      }
    }
    onDispose {
      playerManager.webCommandHandler = null
      webViewRef?.apply {
        stopLoading()
        loadUrl("about:blank")
        destroy()
      }
      webViewRef = null
    }
  }

  LaunchedEffect(backgroundPlayEnabled, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    wv.keepAliveInBackground = backgroundPlayEnabled
    if (backgroundPlayEnabled) {
      injectBackgroundKeepAliveJs(wv)
    }
  }

  LaunchedEffect(fillViewport, webViewRef) {
    val wv = webViewRef ?: return@LaunchedEffect
    injectPlayerFitCssJs(wv, fillViewport)
  }

  AndroidView(
    factory = { context ->
      BackgroundAwareWebView(context).apply {
        keepAliveInBackground = backgroundPlayEnabled
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        setBackgroundColor(Color.BLACK)
        configureYouTubeCookies(this)
        settings.apply {
          javaScriptEnabled = true
          domStorageEnabled = true
          mediaPlaybackRequiresUserGesture = false
          useWideViewPort = true
          loadWithOverviewMode = true
          mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
          userAgentString = cleanChromeUserAgent(userAgentString)
        }
        webChromeClient = WebChromeClient()
        webViewClient =
          object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val url = request?.url?.toString().orEmpty()
              // Block external app links, sign-in redirects, and Anubis-gated mirrors inside player
              if (
                url.startsWith("intent:") ||
                  url.startsWith("vnd.youtube:") ||
                  url.contains("accounts.google.com") ||
                  url.contains("inv.nadeko.net") ||
                  url.contains("yewtu.be")
              ) {
                return true
              }
              return false
            }

            override fun onReceivedError(
              view: WebView?,
              request: WebResourceRequest?,
              error: WebResourceError?,
            ) {
              super.onReceivedError(view, request, error)
              if (request?.isForMainFrame == true) {
                val epoch = activeStageEpoch
                mainHandler.post {
                  advanceFallbackStage(epoch, "Network error loading video player.")
                }
              }
            }

            override fun onReceivedHttpError(
              view: WebView?,
              request: WebResourceRequest?,
              errorResponse: WebResourceResponse?,
            ) {
              super.onReceivedHttpError(view, request, errorResponse)
              if (request?.isForMainFrame == true && (errorResponse?.statusCode ?: 0) >= 400) {
                val epoch = activeStageEpoch
                mainHandler.post {
                  advanceFallbackStage(epoch, "YouTube requested verification on this network.")
                }
              }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              val wv = view ?: return
              if (url == "about:blank") return
              if (backgroundPlayEnabled) {
                injectBackgroundKeepAliveJs(wv)
              }
              injectPlayerFitCssJs(wv, fillViewport)
              injectMobileWatchControlLoopJs(wv, activeStageEpoch)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
              super.doUpdateVisitedHistory(view, url, isReload)
              val wv = view ?: return
              if (url == "about:blank") return
              injectPlayerFitCssJs(wv, fillViewport)
              injectMobileWatchControlLoopJs(wv, activeStageEpoch)
            }
          }

        addJavascriptInterface(
          object {
            @JavascriptInterface
            fun onStateUpdate(
              isPlaying: Boolean,
              isBuffering: Boolean,
              positionMs: Long,
              durationMs: Long,
            ) {
              mainHandler.post {
                playerManager.onWebPlayerStateUpdate(isPlaying, isBuffering, positionMs, durationMs)
              }
            }

            @JavascriptInterface
            fun onFirstFrameRendered() {
              mainHandler.post { playerManager.onWebFirstFrameRendered() }
            }

            @JavascriptInterface
            fun onBotCheckDetected(epoch: Int, reason: String) {
              mainHandler.post { advanceFallbackStage(epoch, reason) }
            }

            @JavascriptInterface
            fun onError(code: Int) {
              mainHandler.post { playerManager.onWebPlayerError(code) }
            }

            @JavascriptInterface
            fun onEnded() {
              mainHandler.post { playerManager.onWebPlayerEnded() }
            }
          },
          "AndroidBridge",
        )
        webViewRef = this
      }
    },
    update = { webView ->
      webViewRef = webView
      webView.keepAliveInBackground = backgroundPlayEnabled
      val targetKey = "${engineMode.name}:$videoId"
      if (loadedKey != targetKey) {
        loadedKey = targetKey
        fallbackStage = 0
        if (engineMode == PlaybackEngineMode.YOUTUBE_EMBED) {
          loadYouTubeEmbed(webView, videoId, useNoCookie = false)
        } else if (engineMode == PlaybackEngineMode.YOUTUBE_MOBILE_WEB) {
          loadMobileWatch(webView, videoId)
        }
      }
    },
    modifier = modifier,
  )
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeSignInDialog(
  videoId: String?,
  onDismiss: () -> Unit,
  onSignedIn: () -> Unit,
) {
  val continueUrl =
    if (!videoId.isNullOrBlank()) {
      "https://m.youtube.com/watch?v=$videoId"
    } else {
      "https://m.youtube.com"
    }
  val loginUrl =
    "https://accounts.google.com/ServiceLogin?service=youtube&passive=true&continue=" +
      java.net.URLEncoder.encode(continueUrl, "UTF-8")
  var signInCompleted by remember { mutableStateOf(false) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      color = MaterialTheme.colorScheme.surface,
      modifier = Modifier.fillMaxSize(),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        Row(
          modifier =
            Modifier
              .fillMaxWidth()
              .background(MaterialTheme.colorScheme.surfaceContainerHigh)
              .statusBarsPadding()
              .padding(horizontal = 8.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(onClick = onDismiss) {
            Icon(
              imageVector = Icons.Default.Close,
              contentDescription = "Close verification",
              tint = MaterialTheme.colorScheme.onSurface,
            )
          }
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = "Sign in to YouTube to verify",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }

        AndroidView(
          factory = { context ->
            WebView(context).apply {
              configureYouTubeCookies(this)
              settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                userAgentString = cleanChromeUserAgent(userAgentString)
              }
              webChromeClient = WebChromeClient()
              webViewClient =
                object : WebViewClient() {
                  private fun checkSignedIn(url: String?) {
                    CookieManager.getInstance().flush()
                    val target = url.orEmpty()
                    val cookies =
                      CookieManager.getInstance().getCookie("https://www.youtube.com").orEmpty() +
                        CookieManager.getInstance().getCookie("https://m.youtube.com").orEmpty()
                    val hasAuthCookie = cookies.contains("SAPISID=") || cookies.contains("SID=")
                    if (!signInCompleted &&
                      (target.startsWith("https://m.youtube.com") ||
                        target.startsWith("https://www.youtube.com")) &&
                      hasAuthCookie
                    ) {
                      signInCompleted = true
                      onSignedIn()
                    }
                  }

                  override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    checkSignedIn(url)
                  }

                  override fun doUpdateVisitedHistory(
                    view: WebView?,
                    url: String?,
                    isReload: Boolean,
                  ) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    checkSignedIn(url)
                  }
                }
              loadUrl(loginUrl)
            }
          },
          modifier = Modifier.weight(1f).fillMaxWidth(),
        )
      }
    }
  }
}

private fun injectBackgroundKeepAliveJs(webView: WebView) {
  webView.evaluateJavascript(
    """
    (function(){
      try {
        Object.defineProperty(document,'hidden',{configurable:true,get:function(){return false;}});
        Object.defineProperty(document,'visibilityState',{configurable:true,get:function(){return 'visible';}});
        window.addEventListener('visibilitychange', function(e){ e.stopImmediatePropagation(); }, true);
        document.addEventListener('visibilitychange', function(e){ e.stopImmediatePropagation(); }, true);
        window.addEventListener('pagehide', function(e){ e.stopImmediatePropagation(); }, true);
      } catch(e){}
    })();
    """.trimIndent(),
    null,
  )
}

private fun injectPlayerFitCssJs(webView: WebView, fillViewport: Boolean) {
  val fitMode = if (fillViewport) "cover" else "contain"
  webView.evaluateJavascript(
    """
    (function(){
      var id='__st_player_fit_css';
      var s=document.getElementById(id);
      if(!s){
        s=document.createElement('style');
        s.id=id;
        (document.head||document.documentElement).appendChild(s);
      }
      s.textContent=
        'html,body{margin:0!important;padding:0!important;overflow:hidden!important;background:#000!important;}'+
        'ytm-mobile-topbar-renderer,ytm-app-banner,ytm-mealbar-promo-renderer,ytm-upsell-dialog-renderer,tp-yt-paper-dialog,'+
        '.upsell-dialog,.ytp-ad-overlay-container,.ytp-ad-message-container,.ytp-ad-image-overlay,ytm-promoted-sparkles-web-renderer,'+
        'ytm-companion-ad-renderer,ytm-ad-slot-renderer,#player-ads,ytm-promoted-video-renderer,.ytp-autonav-endscreen-countdown-overlay,'+
        '.ytp-ce-element,.ytp-pause-overlay,.ytp-chrome-top,.ytp-show-cards-title,.ytp-cued-thumbnail-overlay,.player-controls-background-container{display:none!important;}'+
        '#player-container-id,.player-container,ytm-player,#movie_player,.html5-video-player,.html5-video-container{'+
          'position:fixed!important;inset:0!important;top:0!important;left:0!important;right:0!important;bottom:0!important;'+
          'width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;'+
          'margin:0!important;padding:0!important;background:transparent!important;overflow:visible!important;z-index:9999!important;'+
        '}'+
        'video.html5-main-video,video{'+
          'position:fixed!important;inset:0!important;top:0!important;left:0!important;right:0!important;bottom:0!important;'+
          'width:100vw!important;height:100vh!important;max-width:100vw!important;max-height:100vh!important;'+
          'object-fit:$fitMode!important;background:#000!important;display:block!important;visibility:visible!important;opacity:1!important;z-index:2147483640!important;'+
        '}'+
        'ytm-custom-control,.player-controls-content,.ytp-chrome-bottom{'+
          'z-index:2147483647!important;'+
        '}';
    })();
    """.trimIndent(),
    null,
  )
}

private fun injectMobileWatchControlLoopJs(webView: WebView, epoch: Int) {
  webView.evaluateJavascript(
    """
    (function(){
      if(window.__stPoll) clearInterval(window.__stPoll);
      window.__stEpoch=$epoch;
      window.__stLoadedAt=Date.now();
      window.__stEndedSent=false;
      window.__stFirstFrameSent=false;
      window.__stAutoMuteTried=false;
      window.__stBotSent=false;
      window.__stPoll=setInterval(function(){
        var consentBtn=document.querySelector('form[action*="consent"] button, button[aria-label*="Reject all"], button[aria-label*="Accept all"]');
        if(consentBtn){
          try{ consentBtn.click(); }catch(e){}
        }
        var skipSelectors='.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-skip-ad-button,button[id^="skip-button"],.ytp-ad-skip-button-container button,.ytp-ad-overlay-close-button';
        var skipBtns=document.querySelectorAll(skipSelectors);
        for(var i=0;i<skipBtns.length;i++){
          try{ skipBtns[i].click(); }catch(e){}
        }
        var unmuteBtn=document.querySelector('.ytp-unmute');
        if(unmuteBtn && unmuteBtn.offsetParent!==null && !window.__stUserMuted){
          try{ unmuteBtn.click(); }catch(e){}
        }
        var p=document.querySelector('#movie_player,.html5-video-player');
        var isAd=!!(p&&(p.classList.contains('ad-showing')||p.classList.contains('ad-interrupting')));
        var v=document.querySelector('video');
        var bodyTxt=(document.body&&document.body.innerText)||'';
        var hasElapsed=(Date.now()-window.__stLoadedAt)>1200;
        var isBotGate=/confirm you.?re not a bot|sign in to confirm|sign in to continue watching|checking your browser|automated verification failed|verifying your browser|verify you are human/i.test(bodyTxt);
        var isEmbedBlocked=/playback on other websites has been disabled|video unavailable|watch video on youtube|video player configuration error/i.test(bodyTxt);
        if(hasElapsed && (isBotGate || isEmbedBlocked) && (!v || v.readyState===0 || v.videoWidth===0 || v.paused)){
          if(!window.__stBotSent && window.AndroidBridge){
            window.__stBotSent=true;
            var msg=isEmbedBlocked ? 'Playback restricted on embed — switching player.' : 'YouTube requested verification on this network.';
            AndroidBridge.onBotCheckDetected(window.__stEpoch, msg);
          }
          return;
        }
        if(!v) return;
        if(isAd){
          if(!v.muted){ window.__stAdMuted=true; v.muted=true; }
          if(isFinite(v.duration)&&v.duration>0){
            try{
              v.playbackRate=16;
              if(v.currentTime<v.duration-0.15){
                v.currentTime=Math.max(v.currentTime, v.duration-0.1);
              }
            }catch(e){}
          }
          if(window.AndroidBridge){
            AndroidBridge.onStateUpdate(true, true, 0, 0);
          }
          return;
        }
        if(window.__stAdMuted && !window.__stUserMuted){
          v.muted=false;
          window.__stAdMuted=false;
        }
        if(v.playbackRate>4){
          v.playbackRate=window.__stDesiredSpeed||1.0;
        }
        if(v.paused && !v.ended && !window.__stUserPaused){
          try{
            var playBtn=document.querySelector('.ytp-large-play-button, .ytp-play-button[aria-label*="Play"]');
            if(playBtn && playBtn.offsetParent!==null) playBtn.click();
            var pr=v.play();
            if(pr && typeof pr.catch==='function'){
              pr.catch(function(){
                if(!window.__stUserMuted && !window.__stAutoMuteTried){
                  window.__stAutoMuteTried=true;
                  v.muted=true;
                  v.play().catch(function(){});
                  setTimeout(function(){
                    if(!window.__stUserMuted) v.muted=false;
                  }, 400);
                }
              });
            }
          }catch(e){}
        }
        if(!window.__stFirstFrameSent && v.readyState>=2 && v.videoWidth>0 && (!v.paused || v.currentTime>0.05)){
          window.__stFirstFrameSent=true;
          if(window.AndroidBridge) AndroidBridge.onFirstFrameRendered();
        }
        if(!window.__stEndedSent && (v.ended || (isFinite(v.duration)&&v.duration>3&&v.currentTime>=v.duration-0.35))){
          window.__stEndedSent=true;
          if(window.AndroidBridge) AndroidBridge.onEnded();
          return;
        }
        if(window.AndroidBridge){
          AndroidBridge.onStateUpdate(!v.paused, v.readyState<3, Math.floor((v.currentTime||0)*1000), Math.floor((v.duration||0)*1000));
        }
      }, 250);
    })();
    """.trimIndent(),
    null,
  )
}
