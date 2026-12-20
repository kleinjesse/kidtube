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
import android.os.Build
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.view.WindowInsetsCompat

/**
 * Plays whitelisted videos in YouTube's embed page, in a plain Android screen (no Compose),
 * which draws video reliably. The caller only passes video IDs from the whitelisted channels.
 */
class PlayerActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var ids: List<String>
    private var index = 0
    private val main = Handler(Looper.getMainLooper())

    companion object {
        fun intent(ctx: Context, ids: List<String>, index: Int): Intent =
            Intent(ctx, PlayerActivity::class.java)
                .putStringArrayListExtra("ids", ArrayList(ids)).putExtra("index", index)

        // Runs inside YouTube's embed page: detects the end of the video and playback errors.
        private const val WATCHER = """
(function(){
  if (window.__kt) return; window.__kt = 1;
  setInterval(function(){
    var v = document.querySelector('video');
    if (document.querySelector('.ytp-error')) { Android.error(150); return; }
    if (v && !v.__kt) { v.__kt = 1; v.addEventListener('ended', function(){ Android.ended(); }); }
  }, 1000);
})();
"""
    }

    private inner class Bridge {
        @JavascriptInterface fun ended() { main.post { next() } }
        @JavascriptInterface fun error(code: Int) { main.post { onPlayError() } }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ids = intent.getStringArrayListExtra("ids") ?: emptyList()
        index = intent.getIntExtra("index", 0).coerceIn(0, (ids.size - 1).coerceAtLeast(0))
        if (ids.isEmpty()) { finish(); return }

        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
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
                    v.evaluateJavascript(WATCHER, null)
                }
                override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                    if (r.isForMainFrame) {
                        Toast.makeText(this@PlayerActivity, "Can't load the video - check the internet", Toast.LENGTH_LONG).show()
                    }
                }
            }
            addJavascriptInterface(Bridge(), "Android")
        }
        root.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Full screen: draw edge to edge, hide the system bars (swipe from an edge to bring them back).
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        setContentView(root)
        play()
    }

    private fun play() {
        val id = ids[index].filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        val url = "https://www.youtube-nocookie.com/embed/$id" +
            "?autoplay=1&rel=0&playsinline=1&fs=0&controls=1&iv_load_policy=3&modestbranding=1"
        web.loadUrl(url, mapOf("Referer" to "https://$packageName"))
    }

    private fun next() { if (index < ids.lastIndex) { index++; play() } else finish() }
    private fun prev() { if (index > 0) { index--; play() } }

    private fun onPlayError() {
        Toast.makeText(this, "This video can't be played here - skipping", Toast.LENGTH_SHORT).show()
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

    private fun hideBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideBars()
    }

    override fun onPause() { super.onPause(); web.onPause() }
    override fun onResume() { super.onResume(); web.onResume() }
    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        web.stopLoading(); web.loadUrl("about:blank"); web.destroy()
        super.onDestroy()
    }
}
