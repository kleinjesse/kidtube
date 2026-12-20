package com.kidtube.app

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

private class Bridge(val onEnded: () -> Unit, val onError: (Int) -> Unit, val onState: (String) -> Unit) {
    private val h = Handler(Looper.getMainLooper())
    @JavascriptInterface fun ended() { h.post(onEnded) }
    @JavascriptInterface fun error(code: Int) { h.post { onError(code) } }
    @JavascriptInterface fun status(text: String) { h.post { onState(text) } }
}

private fun html(id: String) = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<style>
html,body{height:100%;width:100%;margin:0;padding:0;background-color:#000;overflow:hidden;position:absolute}
iframe{position:absolute;top:0;left:0;width:100%;height:100%;border:0}
</style></head>
<body><div id="player"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
var player;
function onYouTubeIframeAPIReady(){
  Android.status('api ready');
  player = new YT.Player('player',{height:'100%',width:'100%',videoId:'$id',
    playerVars:{autoplay:1,rel:0,playsinline:1,fs:0,iv_load_policy:3,modestbranding:1,cc_load_policy:0,controls:1},
    events:{
      onReady:function(e){Android.status('player ready'); e.target.playVideo();},
      onStateChange:function(e){ Android.status('state '+e.data); if(e.data===0) Android.ended(); },
      onError:function(e){ Android.error(e.data); }
    }});
}
function toggle(){ if(!player) return; player.getPlayerState()===1 ? player.pauseVideo() : player.playVideo(); }
function seek(d){ if(!player) return; player.seekTo(player.getCurrentTime()+d,true); }
</script></body></html>
"""

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PlayerScreen(videos: List<Video>, start: Int, onClose: () -> Unit) {
    var index by remember { mutableIntStateOf(start) }
    var errorCode by remember { mutableStateOf<Int?>(null) }
    var status by remember { mutableStateOf("loading...") }
    val webRef = remember { mutableStateOf<WebView?>(null) }
    val focus = remember { FocusRequester() }
    val video = videos[index]
    val hasNext = index < videos.lastIndex

    fun next() { if (hasNext) { errorCode = null; index++ } else onClose() }
    fun prev() { if (index > 0) { errorCode = null; index-- } }
    fun js(s: String) { webRef.value?.evaluateJavascript(s, null) }

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.requestFocus() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> { js("toggle()"); true }
                    Key.DirectionLeft, Key.MediaRewind -> { js("seek(-10)"); true }
                    Key.DirectionRight, Key.MediaFastForward -> { js("seek(10)"); true }
                    Key.MediaNext, Key.DirectionDown -> { next(); true }
                    Key.MediaPrevious, Key.DirectionUp -> { prev(); true }
                    else -> false
                }
            }
    ) {
        key(video.id) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        isFocusable = false
                        isFocusableInTouchMode = false
                        setLayerType(View.LAYER_TYPE_HARDWARE, null)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.setSupportMultipleWindows(false)
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        // Keep the child inside the player: block every top-level navigation.
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true
                            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: android.webkit.WebResourceError) {
                                if (r.isForMainFrame) status = "web error ${e.errorCode}"
                            }
                        }
                        webChromeClient = android.webkit.WebChromeClient()
                        addJavascriptInterface(Bridge({ next() }, { errorCode = it; status = "error $it" }, { status = it }), "Android")
                        val safeId = video.id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                        loadDataWithBaseURL("https://www.youtube.com", html(safeId), "text/html", "utf-8", null)
                        webRef.value = this
                    }
                },
                onRelease = { it.stopLoading(); it.loadUrl("about:blank"); it.destroy(); if (webRef.value === it) webRef.value = null },
            )
        }
        Text(status, color = Color(0x99FFFFFF), fontSize = 11.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
        errorCode?.let {
            Column(
                Modifier.fillMaxSize().background(Color(0xCC000000)),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("This video can't be played here.", color = Color.White, style = androidx.compose.material3.MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (hasNext) Button(onClick = { next() }) { Text("Next video") }
                    Button(onClick = onClose) { Text("Go back") }
                }
            }
        }
    }
}
