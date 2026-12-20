package com.kidtube.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Plays whitelisted videos in YouTube's embed page, in a plain Android screen (no Compose),
 * which draws video reliably. The caller only passes video IDs from the whitelisted channels.
 * A big, colorful button bar sits under the video: Home, Back, Pause/Play, Next.
 */
class PlayerActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var pauseButton: Button
    private lateinit var bar: LinearLayout
    private var isPaused = false
    private var swipeStartY = -1f
    private lateinit var ids: List<String>
    private var index = 0
    private val main = Handler(Looper.getMainLooper())

    companion object {
        fun intent(ctx: Context, ids: List<String>, index: Int): Intent =
            Intent(ctx, PlayerActivity::class.java)
                .putStringArrayListExtra("ids", ArrayList(ids)).putExtra("index", index)

        // Runs inside YouTube's embed page: detects the end of the video, errors and the paused state.
        private const val WATCHER = """
(function(){
  if (window.__kt) return; window.__kt = 1;
  setInterval(function(){
    var v = document.querySelector('video');
    if (document.querySelector('.ytp-error')) { Android.error(150); return; }
    var cc = document.querySelector('.ytp-subtitles-button');
    if (cc && cc.getAttribute('aria-pressed') === 'true') { cc.click(); }
    if (!v) return;
    if (!v.__kt) { v.__kt = 1; v.addEventListener('ended', function(){ Android.ended(); }); }
    Android.paused(v.paused);
  }, 700);
})();
"""
        private const val TOGGLE = "(function(){var v=document.querySelector('video'); if(v){ v.paused ? v.play() : v.pause(); }})()"
    }

    private inner class Bridge {
        @JavascriptInterface fun ended() { main.post { next() } }
        @JavascriptInterface fun error(code: Int) { main.post { onPlayError() } }
        @JavascriptInterface fun paused(p: Boolean) {
            main.post {
                isPaused = p
                pauseButton.text = if (p) "▶  Play" else "❚❚  Pause"
                if (p) showBar()
            }
        }
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics)

    private fun kidButton(label: String, color: Int, onClick: () -> Unit): Button {
        val bg = GradientDrawable().apply { setColor(color); cornerRadius = dp(22) }
        return Button(this).apply {
            text = label
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            isAllCaps = false
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = bg
            minHeight = dp(44).toInt()
            minimumHeight = dp(44).toInt()
            setPadding(dp(8).toInt(), 0, dp(8).toInt(), 0)
            setOnClickListener { onClick() }
            // Clear focus ring for TV remotes.
            setOnFocusChangeListener { _, focused -> bg.setStroke(if (focused) dp(3).toInt() else 0, Color.WHITE) }
        }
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
                override fun onPageFinished(v: WebView, url: String?) { v.evaluateJavascript(WATCHER, null) }
                override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                    if (r.isForMainFrame) {
                        Toast.makeText(this@PlayerActivity, "Can't load the video - check the internet", Toast.LENGTH_LONG).show()
                    }
                }
            }
            addJavascriptInterface(Bridge(), "Android")
        }

        pauseButton = kidButton("❚❚  Pause", 0xFFE53935.toInt()) { web.evaluateJavascript(TOGGLE, null) }
        val homeButton = kidButton("⌂  Home", 0xFFFB8C00.toInt()) { finish() }
        val backButton = kidButton("◀  Back", 0xFF8E24AA.toInt()) { prev() }
        val nextButton = kidButton("Next  ▶", 0xFF43A047.toInt()) { next() }

        bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(0xB3101018.toInt())
            setPadding(dp(8).toInt(), dp(6).toInt(), dp(8).toInt(), dp(14).toInt())
        }
        for (b in listOf(homeButton, backButton, pauseButton, nextButton)) {
            bar.addView(b, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(6).toInt(), 0, dp(6).toInt(), 0)
            })
        }
        root.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(bar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        // If the system bars slide in (tablet: swipe up from the bottom edge), bring our buttons back too.
        ViewCompat.setOnApplyWindowInsetsListener(root) { _, insets ->
            if (insets.isVisible(WindowInsetsCompat.Type.navigationBars())) showBar()
            insets
        }

        // Full screen: draw edge to edge, hide the system bars (swipe from an edge to bring them back).
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        setContentView(root)
        play()
        showBar()
    }

    private fun play() {
        val id = ids[index].filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        pauseButton.text = "❚❚  Pause"
        val url = "https://www.youtube-nocookie.com/embed/$id" +
            "?autoplay=1&rel=0&playsinline=1&fs=0&controls=1&iv_load_policy=3&modestbranding=1&cc_load_policy=0"
        web.loadUrl(url, mapOf("Referer" to "https://$packageName"))
    }

    private val hideRunnable = Runnable {
        if (isPaused) scheduleHide()      // keep the buttons while paused
        else if (bar.visibility == View.VISIBLE) {
            bar.animate().alpha(0f).setDuration(250).withEndAction { bar.visibility = View.GONE }.start()
        }
    }

    private fun scheduleHide() {
        main.removeCallbacks(hideRunnable)
        main.postDelayed(hideRunnable, 4000)
    }

    private fun showBar(focusPause: Boolean = false) {
        bar.animate().cancel()
        if (bar.visibility != View.VISIBLE) { bar.alpha = 0f; bar.visibility = View.VISIBLE }
        bar.animate().alpha(1f).setDuration(150).start()
        if (focusPause || (!bar.hasFocus() && currentFocus == null)) pauseButton.requestFocus()
        scheduleHide()
    }

    private fun next() { if (index < ids.lastIndex) { index++; play() } else finish() }

    /** Back = the previous video; on the first one, restart it. */
    private fun prev() {
        if (index > 0) { index--; play() }
        else web.evaluateJavascript("(function(){var v=document.querySelector('video'); if(v){ v.currentTime=0; v.play(); }})()", null)
    }

    private fun onPlayError() {
        Toast.makeText(this, "This video can't be played here - skipping", Toast.LENGTH_SHORT).show()
        main.postDelayed({ next() }, 2500)
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN) {
            when (e.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    web.evaluateJavascript(TOGGLE, null); showBar(); return true
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    web.evaluateJavascript("(function(){var v=document.querySelector('video'); if(v) v.currentTime=Math.max(0,v.currentTime-10);})()", null); return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    web.evaluateJavascript("(function(){var v=document.querySelector('video'); if(v) v.currentTime=v.currentTime+10;})()", null); return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> { next(); return true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { prev(); return true }
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (bar.visibility != View.VISIBLE || bar.alpha < 0.5f) {
                        // Buttons are hidden: this key press just brings them back (Down arrow on the remote).
                        showBar(focusPause = true)
                        return true
                    }
                    scheduleHide()
                }
            }
        }
        // D-pad left/right/OK move between and press the big buttons.
        return super.dispatchKeyEvent(e)
    }

    // Tablet: a swipe up from the bottom edge brings the buttons back.
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val h = resources.displayMetrics.heightPixels
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> swipeStartY = if (e.rawY > h * 0.8f) e.rawY else -1f
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (swipeStartY >= 0 && swipeStartY - e.rawY > dp(40)) { swipeStartY = -1f; showBar() }
            }
        }
        if (bar.visibility == View.VISIBLE) scheduleHide()
        return super.dispatchTouchEvent(e)
    }

    private fun hideBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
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
