package com.cryptogrid.browser

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.WindowCompat
import androidx.drawerlayout.widget.DrawerLayout

class MainActivity : AppCompatActivity(), BrowserPaneView.PaneListener {

    private enum class AppSection(val title: String) {
        BROWSER("GRID"),
        SCANNER("SCANNER"),
        TERMINAL("TERMINAL"),
        CALCULATOR("RISK CALC"),
        JOURNAL("JOURNAL")
    }

    private lateinit var prefs: PreferencesManager
    private lateinit var journal: TradeJournal
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var topBar: LinearLayout
    private lateinit var topSectionTitle: TextView
    private lateinit var browserLayoutControls: LinearLayout
    private lateinit var topModePill: TextView
    private lateinit var adBlockWrap: FrameLayout

    private lateinit var container: MultiWindowContainer
    private lateinit var scannerContainer: FrameLayout
    private lateinit var terminalContainer: FrameLayout
    private lateinit var calculatorContainer: FrameLayout
    private lateinit var journalContainer: FrameLayout
    private lateinit var btnRestoreZen: TextView
    private lateinit var fullscreenContainer: FrameLayout

    private lateinit var navBrowser: TextView
    private lateinit var navScanner: TextView
    private lateinit var navTerminal: TextView
    private lateinit var navCalculator: TextView
    private lateinit var navJournal: TextView
    private lateinit var navApiSettings: TextView

    private lateinit var btnLayoutSingle: ImageButton
    private lateinit var btnLayoutSplitV: ImageButton
    private lateinit var btnLayoutSplitH: ImageButton
    private lateinit var btnLayoutTriple: ImageButton
    private lateinit var btnLayoutGrid4: ImageButton
    private lateinit var btnAdBlock: ImageButton
    private lateinit var adBlockBadge: TextView
    private lateinit var btnZen: ImageButton
    private lateinit var btnMore: ImageButton

    private lateinit var scannerWebView: WebView
    private lateinit var terminalView: TradingTerminalView
    private lateinit var calculatorView: RiskCalculatorView
    private lateinit var journalView: TradeJournalView

    private val panes = ArrayList<BrowserPaneView>(4)
    private var activePaneIndex: Int = 0
    private var currentSection: AppSection = AppSection.BROWSER
    private var isZenMode: Boolean = false
    private var customFullscreenView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = PreferencesManager(this)
        journal = TradeJournal(this)
        AdBlocker.enabled = prefs.adBlockEnabled
        activePaneIndex = prefs.activePaneIndex

        applyDarkSystemBars()
        bindViews()
        initPanes()
        initTradingModules()
        applyKeepScreenOn(prefs.keepScreenOn)
        updateLayoutButtons(prefs.layoutMode)
        updateAdBlockUi()
        switchSection(AppSection.BROWSER)
        setupBackNavigation()
    }

    private fun applyDarkSystemBars() {
        val bg = Color.parseColor("#0B0E14")
        window.statusBarColor = bg
        window.navigationBarColor = bg
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
    }

    private fun bindViews() {
        drawerLayout = findViewById(R.id.drawerLayout)
        topBar = findViewById(R.id.topBar)
        topSectionTitle = findViewById(R.id.topSectionTitle)
        browserLayoutControls = findViewById(R.id.browserLayoutControls)
        topModePill = findViewById(R.id.topModePill)
        adBlockWrap = findViewById(R.id.adBlockWrap)

        container = findViewById(R.id.multiWindowContainer)
        scannerContainer = findViewById(R.id.scannerContainer)
        terminalContainer = findViewById(R.id.terminalContainer)
        calculatorContainer = findViewById(R.id.calculatorContainer)
        journalContainer = findViewById(R.id.journalContainer)
        btnRestoreZen = findViewById(R.id.btnRestoreZen)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)

        navBrowser = findViewById(R.id.navBrowser)
        navScanner = findViewById(R.id.navScanner)
        navTerminal = findViewById(R.id.navTerminal)
        navCalculator = findViewById(R.id.navCalculator)
        navJournal = findViewById(R.id.navJournal)
        navApiSettings = findViewById(R.id.navApiSettings)

        btnLayoutSingle = findViewById(R.id.btnLayoutSingle)
        btnLayoutSplitV = findViewById(R.id.btnLayoutSplitV)
        btnLayoutSplitH = findViewById(R.id.btnLayoutSplitH)
        btnLayoutTriple = findViewById(R.id.btnLayoutTriple)
        btnLayoutGrid4 = findViewById(R.id.btnLayoutGrid4)
        btnAdBlock = findViewById(R.id.btnAdBlock)
        adBlockBadge = findViewById(R.id.adBlockBadge)
        btnZen = findViewById(R.id.btnZen)
        btnMore = findViewById(R.id.btnMore)

        findViewById<ImageButton>(R.id.btnMenuDrawer).setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        navBrowser.setOnClickListener { switchSection(AppSection.BROWSER); drawerLayout.closeDrawers() }
        navScanner.setOnClickListener { switchSection(AppSection.SCANNER); drawerLayout.closeDrawers() }
        navTerminal.setOnClickListener { switchSection(AppSection.TERMINAL); drawerLayout.closeDrawers() }
        navCalculator.setOnClickListener { switchSection(AppSection.CALCULATOR); drawerLayout.closeDrawers() }
        navJournal.setOnClickListener { switchSection(AppSection.JOURNAL); drawerLayout.closeDrawers() }
        navApiSettings.setOnClickListener {
            drawerLayout.closeDrawers()
            showApiSettingsDialog()
        }

        btnLayoutSingle.setOnClickListener { switchLayout(LayoutMode.SINGLE) }
        btnLayoutSplitV.setOnClickListener { switchLayout(LayoutMode.SPLIT_VERTICAL) }
        btnLayoutSplitH.setOnClickListener { switchLayout(LayoutMode.SPLIT_HORIZONTAL) }
        btnLayoutTriple.setOnClickListener { switchLayout(LayoutMode.TRIPLE_TOP_MAIN) }
        btnLayoutGrid4.setOnClickListener { switchLayout(LayoutMode.GRID_2X2) }

        btnAdBlock.setOnClickListener {
            AdBlocker.enabled = !AdBlocker.enabled
            prefs.adBlockEnabled = AdBlocker.enabled
            updateAdBlockUi()
            val msg = if (AdBlocker.enabled) {
                "Ad & Tracker Blocker ON (${AdBlocker.getTotalBlocked()} blocked)"
            } else {
                "Ad & Tracker Blocker OFF"
            }
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }

        btnZen.setOnClickListener { toggleZenMode(true) }
        btnRestoreZen.setOnClickListener { toggleZenMode(false) }
        btnMore.setOnClickListener { showOverflowMenu(it) }
    }

    private fun initPanes() {
        panes.clear()
        for (i in 0 until 4) {
            val pane = BrowserPaneView(this, i, prefs, this)
            pane.setHeaderVisible(prefs.showPaneHeaders)
            pane.setActive(i == activePaneIndex)
            panes.add(pane)
        }

        container.splitXRatio = prefs.splitXRatio
        container.splitYRatio = prefs.splitYRatio
        container.tripleBottomXRatio = prefs.tripleBottomXRatio
        container.layoutMode = prefs.layoutMode
        container.setPanes(panes)

        container.onRatiosChanged = { x, y, tripleX ->
            prefs.splitXRatio = x
            prefs.splitYRatio = y
            prefs.tripleBottomXRatio = tripleX
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun initTradingModules() {
        journalView = TradeJournalView(this, journal)
        journalContainer.addView(journalView)

        calculatorView = RiskCalculatorView(this)
        calculatorContainer.addView(calculatorView)

        terminalView = TradingTerminalView(
            context = this,
            prefs = prefs,
            journal = journal,
            onRequestApiSettings = { showApiSettingsDialog() },
            onJournalUpdated = { journalView.refresh() }
        )
        terminalContainer.addView(terminalView)

        scannerWebView = WebView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#0B0E14"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            addJavascriptInterface(ScannerBridge(), "AndroidBridge")
            loadUrl("file:///android_asset/scanner.html")
        }
        scannerContainer.addView(scannerWebView)
    }

    inner class ScannerBridge {
        @JavascriptInterface
        fun openInTerminal(symbol: String, side: String, price: Double, sl: Double, tp: Double, score: Int) {
            runOnUiThread {
                terminalView.prefillFromScanner(symbol, side, price, sl, tp)
                switchSection(AppSection.TERMINAL)
            }
        }

        @JavascriptInterface
        fun openInBrowser(symbol: String) {
            runOnUiThread {
                panes[activePaneIndex].loadUrl("https://www.binance.com/en/futures/$symbol")
                switchSection(AppSection.BROWSER)
            }
        }

        @JavascriptInterface
        fun onSignalCandidate(symbol: String, side: String, price: Double, score: Int, reason: String) {
            terminalView.onScannerSignal(symbol, side, price, score, reason)
        }
    }

    private fun switchSection(section: AppSection) {
        currentSection = section
        topSectionTitle.text = section.title

        container.visibility = if (section == AppSection.BROWSER) View.VISIBLE else View.GONE
        scannerContainer.visibility = if (section == AppSection.SCANNER) View.VISIBLE else View.GONE
        terminalContainer.visibility = if (section == AppSection.TERMINAL) View.VISIBLE else View.GONE
        calculatorContainer.visibility = if (section == AppSection.CALCULATOR) View.VISIBLE else View.GONE
        journalContainer.visibility = if (section == AppSection.JOURNAL) View.VISIBLE else View.GONE

        val isBrowser = section == AppSection.BROWSER
        browserLayoutControls.visibility = if (isBrowser) View.VISIBLE else View.GONE
        adBlockWrap.visibility = if (isBrowser) View.VISIBLE else View.GONE
        topModePill.visibility = if (isBrowser) View.GONE else View.VISIBLE
        topModePill.text = prefs.tradingMode.name + (if (prefs.autoTradeArmed) " · AUTO ON" else "")

        if (section == AppSection.TERMINAL) terminalView.refreshModeAndUi()
        if (section == AppSection.JOURNAL) journalView.refresh()

        val navMap = listOf(
            navBrowser to AppSection.BROWSER,
            navScanner to AppSection.SCANNER,
            navTerminal to AppSection.TERMINAL,
            navCalculator to AppSection.CALCULATOR,
            navJournal to AppSection.JOURNAL
        )
        val green = ContextCompat.getColor(this, R.color.accent_green)
        val primary = ContextCompat.getColor(this, R.color.text_primary)
        for ((tv, sec) in navMap) {
            val selected = sec == section
            tv.setBackgroundResource(if (selected) R.drawable.bg_layout_button_active else R.drawable.bg_chip_button)
            tv.setTextColor(if (selected) green else primary)
        }
    }

    @SuppressLint("InflateParams")
    private fun showApiSettingsDialog() {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_api_settings, null)
        val rgMode = view.findViewById<RadioGroup>(R.id.rgApiMode)
        val rbPaper = view.findViewById<RadioButton>(R.id.rbModePaper)
        val rbTest = view.findViewById<RadioButton>(R.id.rbModeTestnet)
        val rbLive = view.findViewById<RadioButton>(R.id.rbModeLive)
        val etKey = view.findViewById<EditText>(R.id.etApiKey)
        val etSec = view.findViewById<EditText>(R.id.etApiSecret)
        val etMinScore = view.findViewById<EditText>(R.id.etAutoMinScore)
        val etMaxLoss = view.findViewById<EditText>(R.id.etAutoMaxLoss)
        val etTp = view.findViewById<EditText>(R.id.etAutoTp)
        val etSl = view.findViewById<EditText>(R.id.etAutoSl)

        when (prefs.tradingMode) {
            TradingMode.PAPER -> rbPaper.isChecked = true
            TradingMode.TESTNET -> rbTest.isChecked = true
            TradingMode.LIVE -> rbLive.isChecked = true
        }
        etKey.setText(prefs.binanceApiKey)
        etSec.setText(prefs.binanceApiSecret)
        etMinScore.setText(prefs.autoMinScore.toString())
        etMaxLoss.setText(prefs.autoMaxDailyLossUsd.toString())
        etTp.setText(prefs.autoTpPct.toString())
        etSl.setText(prefs.autoSlPct.toString())

        AlertDialog.Builder(this, R.style.Theme_CryptoGridBrowser_Dialog)
            .setView(view)
            .setPositiveButton("Save") { _, _ ->
                prefs.tradingMode = when (rgMode.checkedRadioButtonId) {
                    R.id.rbModeTestnet -> TradingMode.TESTNET
                    R.id.rbModeLive -> TradingMode.LIVE
                    else -> TradingMode.PAPER
                }
                prefs.binanceApiKey = etKey.text?.toString().orEmpty()
                prefs.binanceApiSecret = etSec.text?.toString().orEmpty()
                prefs.autoMinScore = etMinScore.text?.toString()?.toIntOrNull() ?: 70
                prefs.autoMaxDailyLossUsd = etMaxLoss.text?.toString()?.toDoubleOrNull() ?: 5.0
                prefs.autoTpPct = etTp.text?.toString()?.toDoubleOrNull() ?: 2.5
                prefs.autoSlPct = etSl.text?.toString()?.toDoubleOrNull() ?: 1.2
                terminalView.refreshModeAndUi()
                topModePill.text = prefs.tradingMode.name + (if (prefs.autoTradeArmed) " · AUTO ON" else "")
                Toast.makeText(this, "Saved (${prefs.tradingMode.label})", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun switchLayout(mode: LayoutMode) {
        container.layoutMode = mode
        prefs.layoutMode = mode
        updateLayoutButtons(mode)
        if (activePaneIndex >= mode.visibleCount) {
            onPaneActivated(0)
        }
    }

    private fun updateLayoutButtons(mode: LayoutMode) {
        val map = listOf(
            btnLayoutSingle to LayoutMode.SINGLE,
            btnLayoutSplitV to LayoutMode.SPLIT_VERTICAL,
            btnLayoutSplitH to LayoutMode.SPLIT_HORIZONTAL,
            btnLayoutTriple to LayoutMode.TRIPLE_TOP_MAIN,
            btnLayoutGrid4 to LayoutMode.GRID_2X2
        )
        val activeColor = ContextCompat.getColor(this, R.color.accent_green)
        val idleColor = ContextCompat.getColor(this, R.color.text_muted)

        for ((btn, btnMode) in map) {
            val selected = btnMode == mode
            btn.setBackgroundResource(
                if (selected) R.drawable.bg_layout_button_active else R.drawable.bg_layout_button_inactive
            )
            btn.setColorFilter(if (selected) activeColor else idleColor)
        }
    }

    private fun updateAdBlockUi() {
        val enabled = AdBlocker.enabled
        btnAdBlock.setImageResource(if (enabled) R.drawable.ic_shield_on else R.drawable.ic_shield_off)
        btnAdBlock.setColorFilter(
            ContextCompat.getColor(this, if (enabled) R.color.accent_green else R.color.accent_red)
        )
        val count = AdBlocker.getTotalBlocked()
        if (count > 0 && enabled) {
            adBlockBadge.visibility = View.VISIBLE
            adBlockBadge.text = if (count > 99) "99+" else count.toString()
        } else {
            adBlockBadge.visibility = View.GONE
        }
    }

    private fun toggleZenMode(enable: Boolean) {
        isZenMode = enable
        topBar.visibility = if (enable) View.GONE else View.VISIBLE
        btnRestoreZen.visibility = if (enable) View.VISIBLE else View.GONE
        val showHeaders = if (enable) false else prefs.showPaneHeaders
        panes.forEach { it.setHeaderVisible(showHeaders) }
    }

    private fun applyKeepScreenOn(keepOn: Boolean) {
        if (keepOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun showOverflowMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        val menu = popup.menu
        menu.add(0, 1, 0, "Reload All Visible Windows")
        menu.add(0, 2, 1, "Reset Window Sizes (50/50)")
        menu.add(0, 3, 2, if (prefs.showPaneHeaders) "Hide Window URL Bars" else "Show Window URL Bars")
        menu.add(0, 4, 3, if (prefs.keepScreenOn) "Keep Screen On: ON" else "Keep Screen On: OFF")
        menu.add(0, 5, 4, "Quick Crypto Sites (W${activePaneIndex + 1})")
        menu.add(0, 6, 5, "Binance API Keys & Safety")
        menu.add(0, 7, 6, "Clear Cache & Ad Counter")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    if (currentSection == AppSection.SCANNER) scannerWebView.reload()
                    else panes.filter { it.visibility == View.VISIBLE }.forEach { it.reload() }
                }
                2 -> {
                    container.resetRatios()
                    prefs.resetSplitRatios()
                }
                3 -> {
                    val newState = !prefs.showPaneHeaders
                    prefs.showPaneHeaders = newState
                    panes.forEach { it.setHeaderVisible(newState) }
                }
                4 -> {
                    val newState = !prefs.keepScreenOn
                    prefs.keepScreenOn = newState
                    applyKeepScreenOn(newState)
                }
                5 -> showQuickSitesDialog(activePaneIndex)
                6 -> showApiSettingsDialog()
                7 -> {
                    panes.forEach { it.webView.clearCache(true) }
                    AdBlocker.resetCounter()
                    updateAdBlockUi()
                    Toast.makeText(this, "Cache & ad counter cleared", Toast.LENGTH_SHORT).show()
                }
            }
            true
        }
        popup.show()
    }

    @SuppressLint("InflateParams")
    private fun showQuickSitesDialog(paneIndex: Int) {
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_quick_sites, null)
        val title = view.findViewById<TextView>(R.id.dialogTitle)
        val sitesContainer = view.findViewById<LinearLayout>(R.id.sitesListContainer)
        val inputName = view.findViewById<EditText>(R.id.inputBookmarkName)
        val inputUrl = view.findViewById<EditText>(R.id.inputBookmarkUrl)
        val checkDesktop = view.findViewById<CheckBox>(R.id.checkDesktop)
        val btnSave = view.findViewById<Button>(R.id.btnSaveBookmark)

        title.text = "Quick Launch → Window W${paneIndex + 1}"

        val dialog = AlertDialog.Builder(this, R.style.Theme_CryptoGridBrowser_Dialog)
            .setView(view)
            .setNegativeButton("Close", null)
            .create()

        fun populateSites() {
            sitesContainer.removeAllViews()
            val allSites = prefs.getCustomBookmarks() + CryptoSitePresets.builtInSites
            val grouped = allSites.groupBy { it.category }

            for ((category, sites) in grouped) {
                val catLabel = TextView(this).apply {
                    text = category.uppercase()
                    textSize = 11f
                    setTextColor(ContextCompat.getColor(context, R.color.accent_green))
                    setPadding(8, 20, 8, 8)
                    letterSpacing = 0.08f
                }
                sitesContainer.addView(catLabel)

                for (site in sites) {
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setBackgroundResource(R.drawable.bg_chip_button)
                        setPadding(24, 18, 20, 18)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { bottomMargin = 10 }
                    }

                    val textCol = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }

                    val nameTv = TextView(this).apply {
                        text = if (site.preferDesktop) "${site.name}  [Desktop]" else site.name
                        textSize = 14f
                        setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                    }
                    val urlTv = TextView(this).apply {
                        text = site.url.removePrefix("https://").removePrefix("www.")
                        textSize = 11f
                        maxLines = 1
                        setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                    }
                    textCol.addView(nameTv)
                    textCol.addView(urlTv)
                    row.addView(textCol)

                    if (site.category == "Custom") {
                        val delBtn = TextView(this).apply {
                            text = "✕"
                            textSize = 14f
                            setTextColor(ContextCompat.getColor(context, R.color.accent_red))
                            setPadding(20, 4, 8, 4)
                            setOnClickListener {
                                prefs.removeCustomBookmark(site.url)
                                populateSites()
                            }
                        }
                        row.addView(delBtn)
                    }

                    row.setOnClickListener {
                        panes[paneIndex].loadUrl(site.url, preferDesktop = site.preferDesktop)
                        dialog.dismiss()
                    }
                    sitesContainer.addView(row)
                }
            }
        }

        btnSave.setOnClickListener {
            val name = inputName.text?.toString()?.trim().orEmpty()
            var url = inputUrl.text?.toString()?.trim().orEmpty()
            if (name.isEmpty() || url.isEmpty()) {
                Toast.makeText(this, "Enter both name and URL", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
                url = "https://$url"
            }
            prefs.addCustomBookmark(name, url, checkDesktop.isChecked)
            inputName.setText("")
            inputUrl.setText("")
            checkDesktop.isChecked = false
            populateSites()
            Toast.makeText(this, "Saved bookmark", Toast.LENGTH_SHORT).show()
        }

        populateSites()
        dialog.show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    drawerLayout.isDrawerOpen(GravityCompat.START) -> drawerLayout.closeDrawers()
                    customFullscreenView != null -> onExitFullscreen()
                    isZenMode -> toggleZenMode(false)
                    currentSection != AppSection.BROWSER -> switchSection(AppSection.BROWSER)
                    container.maximizedPaneIndex != null -> container.maximizedPaneIndex = null
                    panes.getOrNull(activePaneIndex)?.goBackIfPossible() == true -> Unit
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    override fun onPaneActivated(paneIndex: Int) {
        if (activePaneIndex == paneIndex) return
        activePaneIndex = paneIndex
        prefs.activePaneIndex = paneIndex
        panes.forEachIndexed { idx, pane -> pane.setActive(idx == paneIndex) }
    }

    override fun onToggleMaximize(paneIndex: Int) {
        container.maximizedPaneIndex = if (container.maximizedPaneIndex == paneIndex) null else paneIndex
    }

    override fun onOpenQuickSites(paneIndex: Int) {
        showQuickSitesDialog(paneIndex)
    }

    override fun onAdBlocked() {
        updateAdBlockUi()
    }

    override fun onUrlChanged(paneIndex: Int, url: String) {}

    override fun onEnterFullscreen(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (customFullscreenView != null) {
            callback.onCustomViewHidden()
            return
        }
        customFullscreenView = view
        customViewCallback = callback
        fullscreenContainer.addView(view)
        fullscreenContainer.visibility = View.VISIBLE
        topBar.visibility = View.GONE
        container.visibility = View.GONE
    }

    override fun onExitFullscreen() {
        val view = customFullscreenView ?: return
        fullscreenContainer.removeView(view)
        fullscreenContainer.visibility = View.GONE
        topBar.visibility = if (isZenMode) View.GONE else View.VISIBLE
        container.visibility = View.VISIBLE
        customFullscreenView = null
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        panes.forEach { it.onPausePane() }
        scannerWebView.onPause()
    }

    override fun onResume() {
        super.onResume()
        panes.forEach { it.onResumePane() }
        scannerWebView.onResume()
    }

    override fun onDestroy() {
        panes.forEach { it.destroyPane() }
        scannerWebView.destroy()
        super.onDestroy()
    }
}
