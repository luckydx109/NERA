package com.adshield.app.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.adshield.app.AdShieldApp
import com.adshield.app.filtering.matcher.FilterMatcher
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicInteger

/**
 * A small browser with NERA's block lists built in.
 *
 * Unlike the VPN, which only sees website names, this screen sees every full address a page asks
 * for, so it can also block YouTube advert requests by path and tidy advert boxes off the page.
 */
class ShieldBrowserActivity : Activity() {

    private lateinit var screen: FrameLayout
    private lateinit var chrome: LinearLayout
    private lateinit var web: WebView
    private lateinit var address: EditText
    private lateinit var progress: ProgressBar
    private lateinit var counter: TextView

    private val blockedCount = AtomicInteger()
    private var dark = false
    private var fullscreenView: View? = null
    private var fullscreenCallback: WebChromeClient.CustomViewCallback? = null

    private val backgroundColour get() = if (dark) 0xFF0F0B24.toInt() else 0xFFEBEBFC.toInt()
    private val textColour get() = if (dark) 0xFFF4F2FF.toInt() else 0xFF1C1A33.toInt()
    private val subtleColour get() = if (dark) 0xFFB4B0D6.toInt() else 0xFF55536F.toInt()
    private val accentColour get() = if (dark) 0xFFFF7AB8.toInt() else 0xFFC9245F.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        dark = intent.getBooleanExtra(EXTRA_DARK, false)
        // Web pages follow the theme's light/dark setting.
        if (dark) setTheme(android.R.style.Theme_Material_NoActionBar)
        super.onCreate(savedInstanceState)

        buildScreen()
        setContentView(screen)
        styleSystemBars()
        configureWeb()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                OnBackInvokedCallback { handleBack() }
            )
        }

        if (savedInstanceState == null || web.restoreState(savedInstanceState) == null) {
            web.loadUrl(BrowserRules.YOUTUBE)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        chrome.removeView(web)
        web.destroy()
        super.onDestroy()
    }

    @Deprecated("Used on Android 12 and older")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() = handleBack()

    private fun handleBack() {
        when {
            fullscreenView != null -> leaveFullscreen()
            web.canGoBack() -> web.goBack()
            else -> finish()
        }
    }

    // ---- Layout ----

    private fun buildScreen() {
        screen = FrameLayout(this)
        chrome = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Holds focus at start so the address bar doesn't, and can show the page address.
            isFocusableInTouchMode = true
        }

        address = EditText(this).apply {
            setSingleLine()
            hint = "Search or type a website"
            textSize = 15f
            setTextColor(textColour)
            setHintTextColor(subtleColour)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setSelectAllOnFocus(true)
            background = glass(22f, highlight = false)
            setPadding(dp(16), 0, dp(16), 0)
            setOnEditorActionListener { _, action, event ->
                val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
                if (action == EditorInfo.IME_ACTION_GO || enter) {
                    open(text.toString())
                    true
                } else {
                    false
                }
            }
        }

        val toolbar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(10), dp(8), dp(10), dp(4))
        }
        toolbar.addView(button("‹", "Back", 22f) { handleBack() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        toolbar.addView(
            address,
            LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(8), 0, dp(8), 0) }
        )
        toolbar.addView(button("↻", "Reload", 20f) { web.reload() }, LinearLayout.LayoutParams(dp(44), dp(44)))

        counter = TextView(this).apply {
            textSize = 12f
            setTextColor(subtleColour)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        val shortcuts = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(dp(10), dp(4), dp(14), dp(8))
        }
        shortcuts.addView(
            button("YouTube", "Open YouTube", 13f) { web.loadUrl(BrowserRules.YOUTUBE) },
            LinearLayout.LayoutParams(WRAP_CONTENT, dp(34))
        )
        shortcuts.addView(
            button("Google", "Open Google", 13f) { web.loadUrl(BrowserRules.GOOGLE) },
            LinearLayout.LayoutParams(WRAP_CONTENT, dp(34)).apply { marginStart = dp(8) }
        )
        shortcuts.addView(counter, LinearLayout.LayoutParams(0, dp(34), 1f))
        showCount()

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progressTintList = android.content.res.ColorStateList.valueOf(accentColour)
        }

        web = WebView(this)

        chrome.clipChildren = false
        chrome.addView(toolbar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        chrome.addView(shortcuts, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        chrome.addView(progress, LinearLayout.LayoutParams(MATCH_PARENT, dp(3)))
        chrome.addView(web, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        chrome.setOnApplyWindowInsetsListener { view, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                )
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            } else {
                @Suppress("DEPRECATION")
                view.setPadding(
                    insets.systemWindowInsetLeft,
                    insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,
                    insets.systemWindowInsetBottom
                )
            }
            insets
        }
        screen.addView(chrome, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** A glossy pill that squashes when pressed and springs back. */
    @SuppressLint("ClickableViewAccessibility")
    private fun button(label: String, description: String, size: Float, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            contentDescription = description
            textSize = size
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColour)
            gravity = Gravity.CENTER
            background = glass(22f, highlight = true)
            setPadding(dp(14), 0, dp(14), 0)
            elevation = dp(5).toFloat()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                outlineAmbientShadowColor = accentColour
                outlineSpotShadowColor = accentColour
            }
            setOnClickListener { action() }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN ->
                        view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90L)
                            .setInterpolator(null).start()

                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.animate().scaleX(1f).scaleY(1f).setDuration(420L)
                            .setInterpolator(OvershootInterpolator(4f)).start()
                }
                false
            }
        }

    private fun glass(radius: Float, highlight: Boolean): GradientDrawable {
        val top = if (dark) 0xFF312B57.toInt() else 0xFFFFFFFF.toInt()
        val bottom = when {
            !highlight -> if (dark) 0xFF201B40.toInt() else 0xFFF8F7FF.toInt()
            dark -> 0xFF3A1F4A.toInt()
            else -> 0xFFFBE7F2.toInt()
        }
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radius.toInt()).toFloat()
            setStroke(dp(1), if (dark) 0x40FFFFFF else 0xFFFFFFFF.toInt())
        }
    }

    private fun styleSystemBars() {
        window.setBackgroundDrawable(ColorDrawable(backgroundColour))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else lightBars, lightBars)
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = normalSystemUi()
        }
    }

    @Suppress("DEPRECATION")
    private fun normalSystemUi(): Int =
        if (dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

    private fun setSystemBarsHidden(hidden: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = window.insetsController ?: return
            if (hidden) {
                controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsets.Type.systemBars())
            } else {
                controller.show(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (hidden) {
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            } else {
                normalSystemUi()
            }
        }
    }

    // ---- Web ----

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWeb() {
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            setGeolocationEnabled(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
        }

        val matcher = (application as AdShieldApp).container.filterMatcher
        blockInServiceWorkers(matcher)

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val response = blockedResponse(matcher, request) ?: return null
                if (!request.isForMainFrame) {
                    blockedCount.incrementAndGet()
                    view.post { showCount() }
                }
                return response
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                return when (url.scheme?.lowercase()) {
                    "https" -> false
                    "http" -> {
                        if (request.isForMainFrame) {
                            view.loadUrl(url.buildUpon().scheme("https").build().toString())
                        }
                        true
                    }
                    // Links that would jump into another app or the Play Store stay closed.
                    "about", "data", "blob" -> request.isForMainFrame
                    else -> true
                }
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                blockedCount.set(0)
                showCount()
                showAddress(url)
                view.evaluateJavascript(PageScripts.SHIELD, null)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                showAddress(url)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript(PageScripts.SHIELD, null)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                finish()
                return true
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress >= 100) View.INVISIBLE else View.VISIBLE
            }

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (fullscreenView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                fullscreenView = view
                fullscreenCallback = callback
                view.setBackgroundColor(Color.BLACK)
                view.keepScreenOn = true
                screen.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                chrome.visibility = View.INVISIBLE
                setSystemBarsHidden(true)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            override fun onHideCustomView() = leaveFullscreen()
        }
    }

    private fun leaveFullscreen() {
        val view = fullscreenView ?: return
        fullscreenView = null
        screen.removeView(view)
        chrome.visibility = View.VISIBLE
        setSystemBarsHidden(false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        fullscreenCallback?.onCustomViewHidden()
        fullscreenCallback = null
    }

    private fun open(input: String) {
        val url = BrowserRules.toAddress(input) ?: return
        (getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(address.windowToken, 0)
        address.clearFocus()
        web.requestFocus()
        web.loadUrl(url)
    }

    private fun showAddress(url: String?) {
        if (url != null && url.startsWith("https://") && !address.hasFocus()) address.setText(url)
    }

    private fun showCount() {
        counter.text = TextUtils.concat("Blocked: ", blockedCount.get().toString())
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val EXTRA_DARK = "dark"

        fun open(context: Context, dark: Boolean) {
            context.startActivity(
                Intent(context, ShieldBrowserActivity::class.java).putExtra(EXTRA_DARK, dark)
            )
        }

        /** An empty answer for advert requests, a short notice for blocked pages, else null. */
        private fun blockedResponse(matcher: FilterMatcher, request: WebResourceRequest): WebResourceResponse? {
            val host = request.url.host ?: return null
            val blocked = BrowserRules.isVideoAdRequest(host, request.url.path.orEmpty()) ||
                matcher.evaluate(host).blocked
            if (!blocked) return null
            val type = if (request.isForMainFrame) "text/html" else "text/plain"
            val body = if (request.isForMainFrame) {
                "<meta name=viewport content=\"width=device-width\">" +
                    "<h3 style=\"font-family:sans-serif;text-align:center;margin-top:30vh\">" +
                    "Blocked by NERA<br><small>${TextUtils.htmlEncode(host)}</small></h3>"
            } else {
                ""
            }
            return WebResourceResponse(type, "utf-8", ByteArrayInputStream(body.toByteArray()))
        }

        /** Sites such as YouTube fetch through a service worker, which needs its own filter. */
        private fun blockInServiceWorkers(matcher: FilterMatcher) {
            runCatching {
                ServiceWorkerController.getInstance().setServiceWorkerClient(object : ServiceWorkerClient() {
                    override fun shouldInterceptRequest(request: WebResourceRequest): WebResourceResponse? =
                        blockedResponse(matcher, request)
                })
            }
        }
    }
}
