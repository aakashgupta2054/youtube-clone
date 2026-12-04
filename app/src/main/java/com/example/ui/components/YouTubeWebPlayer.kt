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
              "if(window.ytPlayer&&ytPlayer.mute)ytPlayer.mute();else{var v=document.querySelector('video');if(v)v.muted=true;}",
              null,
            )
          cmd == "unmute" ->
            wv.evaluateJavascript(
              "if(window.ytPlayer&&ytPlayer.unMute)ytPlayer.unMute();else{var v=document.querySelector('video');if(v)v.muted=false;}",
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
              "if(window.ytPlayer&&ytPlayer.setPlaybackRate)ytPlayer.setPlaybackRate($spd);else{var v=document.querySelector('video');if(v)v.playbackRate=$spd;}",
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
      wv.evaluateJavascript(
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
  }

  AndroidView(
    factory = { context ->
      BackgroundAwareWebView(context).apply {
        keepAliveInBackground = backgroundPlayEnabled
        setBackgroundColor(Color.BLACK)
        val cm = CookieManager.getInstance()
        cm.setAcceptCookie(true)
        cm.setAcceptThirdPartyCookies(this, true)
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
              if (url.startsWith("intent:") || url.startsWith("vnd.youtube:") || url.contains("accounts.google.com")) {
                return true
              }
              return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              super.onPageFinished(view, url)
              if (backgroundPlayEnabled) {
                view?.evaluateJavascript(
                  """
                  try {
                    Object.defineProperty(document,'hidden',{configurable:true,get:function(){return false;}});
                    Object.defineProperty(document,'visibilityState',{configurable:true,get:function(){return 'visible';}});
                    window.addEventListener('visibilitychange', function(e){ e.stopImmediatePropagation(); }, true);
                    document.addEventListener('visibilitychange', function(e){ e.stopImmediatePropagation(); }, true);
                  } catch(e){}
                  """.trimIndent(),
                  null,
                )
              }
              if (url?.contains("m.youtube.com/watch") == true) {
                // Ensure video autoplays & hides sticky app/sign-in banners in mobile web fallback
                view?.evaluateJavascript(
                  """
                  (function(){
                    var style=document.createElement('style');
                    style.innerHTML='ytm-mobile-topbar-renderer,.ytm-autonav-bar,ytm-app-banner,ytm-mealbar-promo-renderer,ytm-upsell-dialog-renderer,tp-yt-paper-dialog,.upsell-dialog{display:none!important;}';
                    document.head.appendChild(style);
                    if(window.__stPoll) clearInterval(window.__stPoll);
                    window.__stPoll=setInterval(function(){
                      var v=document.querySelector('video');
                      if(v){
                        if(v.paused && !v.ended && !window.__stUserPaused){try{v.play();}catch(e){}}
                        if(window.AndroidBridge){
                          AndroidBridge.onStateUpdate(!v.paused, v.readyState<3, Math.floor((v.currentTime||0)*1000), Math.floor((v.duration||0)*1000));
                        }
                      }
                    }, 600);
                  })();
                  """.trimIndent(),
                  null,
                )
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
        if (engineMode == PlaybackEngineMode.YOUTUBE_EMBED) {
          webView.loadDataWithBaseURL(
            "https://www.youtube.com",
            buildEmbedHtml(videoId),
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

private fun buildEmbedHtml(videoId: String): String {
  val safeId = videoId.replace(Regex("[^A-Za-z0-9_-]"), "")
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
        #player {
          position: fixed;
          top: 0;
          left: 0;
          width: 100%;
          height: 100%;
        }
      </style>
    </head>
    <body>
      <div id="player"></div>
      <script>
        var ytPlayer = null;
        var pollTimer = null;
        var apiReady = false;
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
                if (s === 0) {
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
            reportState(s === 1, s === 3);
          }, 500);
        }
      </script>
      <script src="https://www.youtube.com/iframe_api"></script>
    </body>
    </html>
  """.trimIndent()
}
