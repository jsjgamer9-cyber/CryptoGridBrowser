package com.cryptogrid.browser

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Message
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import java.net.URLEncoder

@SuppressLint("ViewConstructor")
class BrowserPaneView(
    context: Context,
    val paneIndex: Int,
    private val prefs: PreferencesManager,
    private val listener: PaneListener
) : FrameLayout(context) {

    interface PaneListener {
        fun onPaneActivated(paneIndex: Int)
        fun onToggleMaximize(paneIndex: Int)
        fun onOpenQuickSites(paneIndex: Int)
        fun onAdBlocked()
        fun onUrlChanged(paneIndex: Int, url: String)
        fun onEnterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback)
        fun onExitFullscreen()
    }

    private val paneRoot: LinearLayout
    private val headerBar: LinearLayout
    private val paneBadge: TextView
    private val urlInput: EditText
    private val btnBack: ImageButton
    private val btnForward: ImageButton
    private val btnReload: ImageButton
    private val btnDesktop: ImageButton
    private val btnBookmarks: ImageButton
    private val btnMaximize: ImageButton
    private val progressBar: ProgressBar
    private val webContainer: FrameLayout
    val webView: WebView

    private var isDesktopMode: Boolean = prefs.isPaneDesktopMode(paneIndex)
    private var isMaximized: Boolean = false
    private var isLoading: Boolean = false
    private var isActive: Boolean = false
    private var hasLoadedInitialUrl: Boolean = false
    private var defaultUserAgent: String = ""

    var currentUrl: String = prefs.getPaneUrl(paneIndex)
        private set

    init {
        LayoutInflater.from(context).inflate(R.layout.view_browser_pane, this, true)

        paneRoot = findViewById(R.id.paneRoot)
        headerBar = findViewById(R.id.paneHeader)
        paneBadge = findViewById(R.id.paneBadge)
        urlInput = findViewById(R.id.urlInput)
        btnBack = findViewById(R.id.btnBack)
        btnForward = findViewById(R.id.btnForward)
        btnReload = findViewById(R.id.btnReload)
        btnDesktop = findViewById(R.id.btnDesktop)
        btnBookmarks = findViewById(R.id.btnBookmarks)
        btnMaximize = findViewById(R.id.btnMaximize)
        progressBar = findViewById(R.id.paneProgress)
        webContainer = findViewById(R.id.webContainer)

        paneBadge.text = "W${paneIndex + 1}"

        webView = WebView(context).apply {
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.parseColor("#0B0E14"))
            overScrollMode = View.OVER_SCROLL_NEVER
        }
        webContainer.addView(webView)

        configureWebView()
        bindControls()
        updateDesktopIcon()
        updateActiveBorder()
        urlInput.setText(shortenUrl(currentUrl))
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private fun configureWebView() {
        val settings = webView.settings
        defaultUserAgent = settings.userAgentString ?: ""

        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.setSupportZoom(true)
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.allowFileAccess = false
        settings.allowContentAccess = true

        applyUserAgent(isDesktopMode)

        // Dark trading theme support inside WebView pages
        try {
            if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
                WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, true)
            } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
                @Suppress("DEPRECATION")
                WebSettingsCompat.setForceDark(settings, WebSettingsCompat.FORCE_DARK_ON)
            }
        } catch (_: Exception) {
            // Safely ignore on older WebView implementations
        }

        // Persist exchange logins & session cookies properly
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                listener.onPaneActivated(paneIndex)
            }
            false
        }

        webView.webViewClient = object : WebViewClient() {

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val uri = request?.url
                if (AdBlocker.shouldBlock(uri)) {
                    post { listener.onAdBlocked() }
                    return AdBlocker.blockedResponse()
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase() ?: return false
                return if (scheme == "http" || scheme == "https") {
                    false
                } else {
                    // Handle external links (e.g. WalletConnect / Telegram / app deep links) safely
                    try {
                        val intent = Intent(Intent.ACTION_VIEW, uri)
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        // Ignore if no app can handle this scheme
                    }
                    true
                }
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                isLoading = true
                updateReloadIcon()
                if (!url.isNullOrBlank()) {
                    currentUrl = url
                    prefs.setPaneUrl(paneIndex, url)
                    if (!urlInput.hasFocus()) {
                        urlInput.setText(shortenUrl(url))
                    }
                    listener.onUrlChanged(paneIndex, url)
                }
                updateNavButtons()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                isLoading = false
                updateReloadIcon()
                updateNavButtons()
                if (!url.isNullOrBlank()) {
                    currentUrl = url
                    prefs.setPaneUrl(paneIndex, url)
                    if (!urlInput.hasFocus()) {
                        urlInput.setText(shortenUrl(url))
                    }
                }
                if (AdBlocker.enabled) {
                    view?.evaluateJavascript(AdBlocker.COSMETIC_HIDE_JS, null)
                }
                CookieManager.getInstance().flush()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                super.onProgressChanged(view, newProgress)
                progressBar.progress = newProgress
                progressBar.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
            }

            // Load target="_blank" links cleanly inside the same window instead of failing silently
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val href = view?.hitTestResult?.extra
                if (!href.isNullOrBlank() && (href.startsWith("http://") || href.startsWith("https://"))) {
                    loadUrl(href)
                    return true
                }
                val tempWebView = WebView(context)
                tempWebView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                        val targetUrl = req?.url?.toString()
                        if (!targetUrl.isNullOrBlank()) {
                            this@BrowserPaneView.loadUrl(targetUrl)
                        }
                        tempWebView.post { tempWebView.destroy() }
                        return true
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                transport.webView = tempWebView
                resultMsg.sendToTarget()
                return true
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view != null && callback != null) {
                    listener.onEnterFullscreen(view, callback)
                } else {
                    super.onShowCustomView(view, callback)
                }
            }

            override fun onHideCustomView() {
                listener.onExitFullscreen()
                super.onHideCustomView()
            }
        }
    }

    private fun bindControls() {
        paneBadge.setOnClickListener {
            listener.onPaneActivated(paneIndex)
        }

        urlInput.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                listener.onPaneActivated(paneIndex)
                urlInput.setText(currentUrl)
                urlInput.post { urlInput.selectAll() }
            } else {
                urlInput.setText(shortenUrl(currentUrl))
            }
        }

        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                val raw = urlInput.text?.toString().orEmpty().trim()
                if (raw.isNotEmpty()) {
                    loadUrl(normalizeInputToUrl(raw))
                }
                urlInput.clearFocus()
                hideKeyboard(urlInput)
                true
            } else {
                false
            }
        }

        btnBack.setOnClickListener {
            listener.onPaneActivated(paneIndex)
            if (webView.canGoBack()) webView.goBack()
        }

        btnForward.setOnClickListener {
            listener.onPaneActivated(paneIndex)
            if (webView.canGoForward()) webView.goForward()
        }

        btnReload.setOnClickListener {
            listener.onPaneActivated(paneIndex)
            if (isLoading) webView.stopLoading() else webView.reload()
        }

        btnDesktop.setOnClickListener {
            listener.onPaneActivated(paneIndex)
            setDesktopMode(!isDesktopMode, reloadNow = true)
        }

        btnBookmarks.setOnClickListener {
            listener.onPaneActivated(paneIndex)
            listener.onOpenQuickSites(paneIndex)
        }

        btnMaximize.setOnClickListener {
            listener.onPaneActivated(paneIndex)
            listener.onToggleMaximize(paneIndex)
        }
    }

    fun ensureLoaded() {
        if (!hasLoadedInitialUrl) {
            hasLoadedInitialUrl = true
            webView.loadUrl(currentUrl)
        }
    }

    fun loadUrl(url: String, preferDesktop: Boolean? = null) {
        hasLoadedInitialUrl = true
        if (preferDesktop != null && preferDesktop != isDesktopMode) {
            setDesktopMode(preferDesktop, reloadNow = false)
        }
        val normalized = normalizeInputToUrl(url)
        currentUrl = normalized
        prefs.setPaneUrl(paneIndex, normalized)
        urlInput.setText(shortenUrl(normalized))
        webView.loadUrl(normalized)
    }

    fun reload() {
        if (hasLoadedInitialUrl) {
            webView.reload()
        } else {
            ensureLoaded()
        }
    }

    fun goBackIfPossible(): Boolean {
        return if (webView.canGoBack()) {
            webView.goBack()
            true
        } else {
            false
        }
    }

    fun setDesktopMode(enabled: Boolean, reloadNow: Boolean) {
        isDesktopMode = enabled
        prefs.setPaneDesktopMode(paneIndex, enabled)
        applyUserAgent(enabled)
        updateDesktopIcon()
        if (reloadNow && hasLoadedInitialUrl) {
            webView.reload()
        }
    }

    private fun applyUserAgent(desktop: Boolean) {
        val settings = webView.settings
        if (desktop) {
            settings.userAgentString =
                "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
        } else {
            settings.userAgentString = defaultUserAgent
        }
    }

    fun setActive(active: Boolean) {
        isActive = active
        updateActiveBorder()
    }

    fun setMaximizedState(maximized: Boolean) {
        isMaximized = maximized
        btnMaximize.setImageResource(if (maximized) R.drawable.ic_restore else R.drawable.ic_maximize)
        btnMaximize.contentDescription = if (maximized) "Restore Grid" else "Maximize Window"
    }

    fun setHeaderVisible(visible: Boolean) {
        headerBar.visibility = if (visible) View.VISIBLE else View.GONE
    }

    fun onPausePane() {
        webView.onPause()
    }

    fun onResumePane() {
        webView.onResume()
    }

    fun destroyPane() {
        webContainer.removeView(webView)
        webView.stopLoading()
        webView.destroy()
    }

    private fun updateActiveBorder() {
        paneRoot.setBackgroundResource(
            if (isActive) R.drawable.bg_pane_active else R.drawable.bg_pane_inactive
        )
        val badgeColor = ContextCompat.getColor(
            context,
            if (isActive) R.color.accent_green else R.color.text_muted
        )
        paneBadge.setTextColor(badgeColor)
    }

    private fun updateDesktopIcon() {
        btnDesktop.setImageResource(if (isDesktopMode) R.drawable.ic_desktop else R.drawable.ic_mobile)
        val tint = ContextCompat.getColor(
            context,
            if (isDesktopMode) R.color.accent_green else R.color.text_muted
        )
        btnDesktop.setColorFilter(tint)
    }

    private fun updateReloadIcon() {
        btnReload.setImageResource(if (isLoading) R.drawable.ic_close else R.drawable.ic_reload)
    }

    private fun updateNavButtons() {
        btnBack.alpha = if (webView.canGoBack()) 1.0f else 0.35f
        btnForward.alpha = if (webView.canGoForward()) 1.0f else 0.35f
    }

    private fun hideKeyboard(view: View) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    private fun normalizeInputToUrl(raw: String): String {
        val input = raw.trim()
        if (input.startsWith("http://", true) || input.startsWith("https://", true)) {
            return input
        }
        val looksLikeHost = !input.contains(' ') && (
            input.contains('.') ||
                input.equals("localhost", true) ||
                input.startsWith("localhost:")
            )
        return if (looksLikeHost) {
            "https://$input"
        } else {
            val encoded = URLEncoder.encode(input, "UTF-8")
            "https://duckduckgo.com/?q=$encoded"
        }
    }

    private fun shortenUrl(url: String): String {
        return try {
            val uri = Uri.parse(url)
            val host = uri.host?.removePrefix("www.") ?: return url
            val path = uri.path.orEmpty().trimEnd('/')
            if (path.isEmpty()) host else "$host$path"
        } catch (_: Exception) {
            url
        }
    }
}
