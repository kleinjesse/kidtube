package com.kidtube.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Plays whitelisted videos in YouTube's embed page, in a plain Android screen (no Compose),
 * which draws video reliably. The caller only passes video IDs from the whitelisted channels.
 */
class PlayerActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var statusView: TextView
    private lateinit var ids: List<String>
    private var index = 0
    private val main = Handler(Looper.getMainLooper())

    companion object {
        private const val BUILD = "b9"
        fun intent(ctx: Context, ids: List<String>, index: Int): Intent =
            Intent(ctx, PlayerActivity::class.java)
                .putStringArrayListExtra("ids", ArrayList(ids)).putExtra("index", index)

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
    }

    private inner class Bridge {
        @JavascriptInterface fun ended() { main.post { next() } }
        @JavascriptInterface fun error(code: Int) { main.post { onPlayError() } }
        @JavascriptInterface fun status(text: String) { main.post { statusView.text = "$BUILD  ·  $text" } }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ids = intent.getStringArrayListExtra("ids") ?: emptyList()
        index = intent.getIntExtra("index", 0).coerceIn(0, (ids.size - 1).coerceAtLeast(0))
        if (ids.isEmpty()) { finish(); return }

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.BLACK) }
        statusView = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 13f; setBackgroundColor(0xFF222222.toInt())
            val p = (8 * resources.displayMetrics.density).toInt(); setPadding(p, p / 2, p, p / 2); text = "$BUILD  ·  loading..."
        }
        web = WebView(this).apply {
            isFocusable = false
            isFocusableInTouchMode = false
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
                    statusView.text = "$BUILD  ·  page loaded"
                    v.evaluateJavascript(WATCHER, null)
                }
                override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                    if (r.isForMainFrame) statusView.text = "$BUILD  ·  web error ${e.errorCode} ${e.description}"
                }
            }
            addJavascriptInterface(Bridge(), "Android")
        }
        root.addView(statusView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        // Keep clear of the status/navigation bars.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        setContentView(root)
        play()
    }

    private fun play() {
        val id = ids[index].filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        statusView.text = "$BUILD  ·  loading..."
        val url = "https://www.youtube-nocookie.com/embed/$id" +
            "?autoplay=1&rel=0&playsinline=1&fs=0&controls=1&iv_load_policy=3&modestbranding=1"
        web.loadUrl(url, mapOf("Referer" to "https://$packageName"))
    }

    private fun next() { if (index < ids.lastIndex) { index++; play() } else finish() }
    private fun prev() { if (index > 0) { index--; play() } }

    private fun onPlayError() {
        statusView.text = "$BUILD  ·  this video can't be played here - skipping"
        main.postDelayed({ next() }, 2500)
    }

    private fun js(s: String) = web.evaluateJavascript(s, null)

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN) {
            when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    js("(function(){var v=document.querySelector('video'); if(v){ v.paused ? v.play() : v.pause(); }})()"); return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    js("(function(){var v=document.querySelector('video'); if(v) v.currentTime=Math.max(0,v.currentTime-10);})()"); return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    js("(function(){var v=document.querySelector('video'); if(v) v.currentTime=v.currentTime+10;})()"); return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_DPAD_DOWN -> { next(); return true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_DPAD_UP -> { prev(); return true }
            }
        }
        return super.dispatchKeyEvent(e)
    }

    override fun onPause() { super.onPause(); web.onPause() }
    override fun onResume() { super.onResume(); web.onResume() }
    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        web.stopLoading(); web.loadUrl("about:blank"); web.destroy()
        super.onDestroy()
    }
}
