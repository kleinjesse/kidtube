package com.kidtube.app

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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

private const val BUILD = "b8"

private class Bridge(val onEnded: () -> Unit, val onError: (Int) -> Unit, val onState: (String) -> Unit) {
    private val h = Handler(Looper.getMainLooper())
    @JavascriptInterface fun ended() { h.post(onEnded) }
    @JavascriptInterface fun error(code: Int) { h.post { onError(code) } }
    @JavascriptInterface fun status(text: String) { h.post { onState(text) } }
}

private const val VIDEO = "document.querySelector('video')"

// Runs inside YouTube's embed page: reports status, detects the end of the video and playback errors.
private const val WATCHER = """
(function(){
  if (window.__kt) return; window.__kt = 1;
  setInterval(function(){
    var v = document.querySelector('video');
    if (document.querySelector('.ytp-error')) { Android.error(150); return; }
    if (!v) { Android.status('waiting for video'); return; }
    if (!v.__kt) { v.__kt = 1; v.addEventListener('ended', function(){ Android.ended(); }); }
    Android.status((v.paused ? 'paused ' : 'playing ') + Math.floor(v.currentTime) + 's  video ' + v.videoWidth + 'x' + v.videoHeight);
  }, 1000);
})();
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

    fun next() { if (hasNext) { errorCode = null; status = "loading..."; index++ } else onClose() }
    fun prev() { if (index > 0) { errorCode = null; status = "loading..."; index-- } }
    fun js(s: String) { webRef.value?.evaluateJavascript(s, null) }

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionCenter, Key.Enter, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                        js("(function(){var v=$VIDEO; if(v){ v.paused ? v.play() : v.pause(); }})()"); true
                    }
                    Key.DirectionLeft, Key.MediaRewind -> { js("(function(){var v=$VIDEO; if(v) v.currentTime=Math.max(0,v.currentTime-10);})()"); true }
                    Key.DirectionRight, Key.MediaFastForward -> { js("(function(){var v=$VIDEO; if(v) v.currentTime=v.currentTime+10;})()"); true }
                    Key.MediaNext, Key.DirectionDown -> { next(); true }
                    Key.MediaPrevious, Key.DirectionUp -> { prev(); true }
                    else -> false
                }
            }
    ) {
        // Status bar (temporary debugging aid) - sits above the video so nothing can cover it.
        Text(
            "$BUILD  ·  $status", color = Color.White, fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().background(Color(0xFF222222)).padding(horizontal = 10.dp, vertical = 4.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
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
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                // Block every link the kid could tap inside the player (title, logo, suggestions).
                                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true
                                override fun onPageFinished(v: WebView, url: String?) {
                                    status = "page loaded"
                                    v.evaluateJavascript(WATCHER, null)
                                }
                                override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                                    if (r.isForMainFrame) status = "web error ${e.errorCode} ${e.description}"
                                }
                            }
                            addJavascriptInterface(
                                Bridge({ next() }, { errorCode = it; status = "error $it" }, { status = it }), "Android",
                            )
                            val safeId = video.id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }
                            val url = "https://www.youtube-nocookie.com/embed/$safeId" +
                                "?autoplay=1&rel=0&playsinline=1&fs=0&controls=1&iv_load_policy=3&modestbranding=1"
                            loadUrl(url, mapOf("Referer" to "https://${ctx.packageName}"))
                            webRef.value = this
                        }
                    },
                    onRelease = { it.stopLoading(); it.loadUrl("about:blank"); it.destroy(); if (webRef.value === it) webRef.value = null },
                )
            }
            errorCode?.let {
                Column(
                    Modifier.fillMaxSize().background(Color(0xCC000000)),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("This video can't be played here.", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (hasNext) Button(onClick = { next() }) { Text("Next video") }
                        Button(onClick = onClose) { Text("Go back") }
                    }
                }
            }
        }
    }
}
