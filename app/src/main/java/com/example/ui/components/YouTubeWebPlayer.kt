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
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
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
  val mainHandler = remember { Handler(Looper.getMainLooper()) }

  DisposableEffect(playerManager) {
    playerManager.webCommandHandler = { cmd ->
      mainHandler.post {
        val wv = webViewRef ?: return@post
        when {
          cmd == "play" ->
            wv.evaluateJavascript(
              "window.__stUserPaused=false;if(window.ytPlayer&&ytPlayer.playVideo)ytPlayer.playVideo();else{var v=document.querySelector('video');if(v)v.play();}",
              null,
            )
          cmd == "pause" ->
            wv.evaluateJavascript(
              "window.__stUserPaused=true;if(window.ytPlayer&&ytPlayer.pauseVideo)ytPlayer.pauseVideo();else{var v=document.querySelector('video');if(v)v.pause();}",
              null,
            )
          cmd == "stop" ->
            wv.evaluateJavascript(
              "window.__stUserPaused=true;if(window.ytPlayer&&ytPlayer.stopVideo)ytPlayer.stopVideo();else{var v=document.querySelector('video');if(v){v.pause();v.src='';}}",
              null,
            )
          cmd == "mute" ->
            wv.evaluateJavascript(
              "window.__stUserMuted=true;if(window.ytPlayer&&ytPlayer.mute)ytPlayer.mute();else{var v=document.querySelector('video');if(v)v.muted=true;}",
              null,
            )
          cmd == "unmute" ->
            wv.evaluateJavascript(
              "window.__stUserMuted=false;if(window.ytPlayer&&ytPlayer.unMute)ytPlayer.unMute();else{var v=document.querySelector('video');if(v)v.muted=false;}",
              null,
            )
          cmd.startsWith("seekTo:") -> {
            val sec = cmd.removePrefix("seekTo:")
            wv.evaluateJavascript(
              "if(window.ytPlayer&&ytPlayer.seekTo)ytPlayer.seekTo($sec,true);else{var v=document.querySelector('video');if(v)v.currentTime=$sec;}",
              null,
            )
          }
          cmd.startsWith("speed:") -> {
            val spd = cmd.removePrefix("speed:")
            wv.evaluateJavascript(
              "window.__stDesiredSpeed=$spd;if(window.ytPlayer&&ytPlayer.setPlaybackRate)ytPlayer.setPlaybackRate($spd);else{var v=document.querySelector('video');if(v)v.playbackRate=$spd;}",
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
        setBackgroundColor(Color.BLACK)
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(this, true)
        cm.setCookie(
          "https://.youtube.com",
          "SOCS=CAESHAgBEhJnd3NfMjAyMzA4MTAtMF9SQzIaAmVuIAEaBgiA_LyaBg; Domain=.youtube.com; Path=/; Secure",
        )
        cm.setCookie(
          "https://.youtube.com",
          "PREF=f6=400&hl=en&autoplay=1; Domain=.youtube.com; Path=/; Secure",
        )
        cm.flush()
        settings.apply {
          javaScriptEnabled = true
          domStorageEnabled = true
          mediaPlaybackRequiresUserGesture = false
          useWideViewPort = true
          loadWithOverviewMode = true
          mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
          userAgentString =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/133.0.0.0 Mobile Safari/537.36"
        }
        webChromeClient = WebChromeClient()
        webViewClient =
          object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
              view: WebView?,
              request: WebResourceRequest?,
            ): Boolean {
              val url = request?.url?.toString().orEmpty()
              // Prevent external YouTube app deep links or login redirects from hijacking playback
              if (
                url.startsWith("intent:") ||
                  url.startsWith("vnd.youtube:") ||
                  url.contains("accounts.google.com")
              ) {
                return true
              }
              return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              val wv = view ?: return
              if (backgroundPlayEnabled) {
                injectBackgroundKeepAliveJs(wv)
              }
              injectPlayerFitCssJs(wv, fillViewport)
              if (url?.contains("youtube.com") == true || url?.contains("youtu.be") == true) {
                injectMobileWatchControlLoopJs(wv)
              }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
              super.doUpdateVisitedHistory(view, url, isReload)
              val wv = view ?: return
              injectPlayerFitCssJs(wv, fillViewport)
              if (url?.contains("youtube.com") == true || url?.contains("youtu.be") == true) {
                injectMobileWatchControlLoopJs(wv)
              }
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
        webView.evaluateJavascript(
          "window.__stEndedSent=false;window.__stFirstFrameSent=false;window.__stUserPaused=false;",
          null,
        )
        if (engineMode == PlaybackEngineMode.YOUTUBE_EMBED) {
          webView.loadDataWithBaseURL(
            "https://www.youtube.com",
            buildEmbedHtml(videoId, fillViewport),
            "text/html",
            "utf-8",
            "https://www.youtube.com",
          )
        } else if (engineMode == PlaybackEngineMode.YOUTUBE_MOBILE_WEB) {
          webView.loadUrl("https://m.youtube.com/watch?v=$videoId")
        }
      }
    },
    modifier = modifier,
  )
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
        '.ytp-ce-element,.ytp-pause-overlay,.ytp-chrome-top,.ytp-show-cards-title{display:none!important;}'+
        '#player-container-id,ytm-player{'+
          'position:fixed!important;inset:0!important;top:0!important;left:0!important;right:0!important;bottom:0!important;'+
          'width:100%!important;height:100%!important;max-width:100%!important;max-height:100%!important;'+
          'margin:0!important;padding:0!important;background:#000!important;z-index:9999!important;'+
        '}'+
        '#movie_player,.html5-video-player,.html5-video-container{'+
          'position:relative!important;width:100%!important;height:100%!important;background:#000!important;'+
        '}'+
        'video.html5-main-video,video{'+
          'position:absolute!important;top:0!important;left:0!important;width:100%!important;height:100%!important;'+
          'max-width:100%!important;max-height:100%!important;object-fit:$fitMode!important;'+
        '}';
    })();
    """.trimIndent(),
    null,
  )
}

private fun injectMobileWatchControlLoopJs(webView: WebView) {
  webView.evaluateJavascript(
    """
    (function(){
      if(window.__stPoll) clearInterval(window.__stPoll);
      window.__stEndedSent=false;
      window.__stFirstFrameSent=false;
      window.__stAutoMuteTried=false;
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
        if(!window.__stFirstFrameSent && !v.paused && v.readyState>=2 && (v.videoWidth>0 || v.currentTime>0.05)){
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

private fun buildEmbedHtml(videoId: String, fillViewport: Boolean): String {
  val safeId = videoId.replace(Regex("[^A-Za-z0-9_-]"), "")
  val fitMode = if (fillViewport) "cover" else "contain"
  return """
    <!DOCTYPE html>
    <html>
    <head>
      <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no">
      <style>
        html, body {
          margin: 0;
          padding: 0;
          width: 100%;
          height: 100%;
          background: #000000;
          overflow: hidden;
        }
        #player, iframe {
          position: fixed;
          top: 0;
          left: 0;
          width: 100%;
          height: 100%;
        }
        video {
          object-fit: $fitMode !important;
        }
      </style>
    </head>
    <body>
      <div id="player"></div>
      <script>
        var ytPlayer = null;
        var pollTimer = null;
        var apiReady = false;
        var firstFrameSent = false;
        var endedSent = false;
        setTimeout(function() {
          if (!apiReady && window.AndroidBridge) {
            AndroidBridge.onError(153);
          }
        }, 6000);
        function onYouTubeIframeAPIReady() {
          apiReady = true;
          ytPlayer = new YT.Player('player', {
            width: '100%',
            height: '100%',
            videoId: '$safeId',
            playerVars: {
              autoplay: 1,
              playsinline: 1,
              controls: 0,
              rel: 0,
              fs: 0,
              modestbranding: 1,
              iv_load_policy: 3,
              enablejsapi: 1,
              origin: 'https://www.youtube.com'
            },
            events: {
              onReady: function(e) {
                try { e.target.playVideo(); } catch(err) {}
                startPolling();
              },
              onStateChange: function(e) {
                var s = e.data;
                if (s === 1 && !firstFrameSent) {
                  firstFrameSent = true;
                  if (window.AndroidBridge) AndroidBridge.onFirstFrameRendered();
                }
                if (s === 0 && !endedSent) {
                  endedSent = true;
                  if (window.AndroidBridge) AndroidBridge.onEnded();
                } else {
                  reportState(s === 1, s === 3);
                }
              },
              onError: function(e) {
                if (window.AndroidBridge) AndroidBridge.onError(e.data || 150);
              }
            }
          });
        }
        function reportState(playing, buffering) {
          if (!ytPlayer || !window.AndroidBridge) return;
          try {
            var pos = Math.floor((ytPlayer.getCurrentTime ? ytPlayer.getCurrentTime() : 0) * 1000);
            var dur = Math.floor((ytPlayer.getDuration ? ytPlayer.getDuration() : 0) * 1000);
            AndroidBridge.onStateUpdate(playing, buffering, pos, dur);
          } catch(e) {}
        }
        function startPolling() {
          if (pollTimer) clearInterval(pollTimer);
          pollTimer = setInterval(function() {
            if (!ytPlayer || !window.AndroidBridge) return;
            var s = ytPlayer.getPlayerState ? ytPlayer.getPlayerState() : -1;
            if (s === 1 && !firstFrameSent) {
              firstFrameSent = true;
              AndroidBridge.onFirstFrameRendered();
            }
            reportState(s === 1, s === 3);
          }, 400);
        }
      </script>
      <script src="https://www.youtube.com/iframe_api"></script>
    </body>
    </html>
  """.trimIndent()
}
