package com.cryptogrid.browser

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat

class MainActivity : AppCompatActivity(), BrowserPaneView.PaneListener {

    private lateinit var prefs: PreferencesManager
    private lateinit var topBar: LinearLayout
    private lateinit var container: MultiWindowContainer
    private lateinit var btnRestoreZen: TextView
    private lateinit var fullscreenContainer: FrameLayout

    private lateinit var btnLayoutSingle: ImageButton
    private lateinit var btnLayoutSplitV: ImageButton
    private lateinit var btnLayoutSplitH: ImageButton
    private lateinit var btnLayoutTriple: ImageButton
    private lateinit var btnLayoutGrid4: ImageButton
    private lateinit var btnAdBlock: ImageButton
    private lateinit var adBlockBadge: TextView
    private lateinit var btnZen: ImageButton
    private lateinit var btnMore: ImageButton

    private val panes = ArrayList<BrowserPaneView>(4)
    private var activePaneIndex: Int = 0
    private var isZenMode: Boolean = false
    private var customFullscreenView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = PreferencesManager(this)
        AdBlocker.enabled = prefs.adBlockEnabled
        activePaneIndex = prefs.activePaneIndex

        applyDarkSystemBars()
        bindViews()
        initPanes()
        applyKeepScreenOn(prefs.keepScreenOn)
        updateLayoutButtons(prefs.layoutMode)
        updateAdBlockUi()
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
        topBar = findViewById(R.id.topBar)
        container = findViewById(R.id.multiWindowContainer)
        btnRestoreZen = findViewById(R.id.btnRestoreZen)
        fullscreenContainer = findViewById(R.id.fullscreenContainer)

        btnLayoutSingle = findViewById(R.id.btnLayoutSingle)
        btnLayoutSplitV = findViewById(R.id.btnLayoutSplitV)
        btnLayoutSplitH = findViewById(R.id.btnLayoutSplitH)
        btnLayoutTriple = findViewById(R.id.btnLayoutTriple)
        btnLayoutGrid4 = findViewById(R.id.btnLayoutGrid4)
        btnAdBlock = findViewById(R.id.btnAdBlock)
        adBlockBadge = findViewById(R.id.adBlockBadge)
        btnZen = findViewById(R.id.btnZen)
        btnMore = findViewById(R.id.btnMore)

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
        menu.add(0, 6, 5, "Clear Cache & Ad Counter")
        menu.add(0, 7, 6, "Clear All Cookies & Site Data")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> {
                    panes.filter { it.visibility == View.VISIBLE }.forEach { it.reload() }
                    Toast.makeText(this, "Reloading visible windows…", Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(
                        this,
                        if (newState) "Screen will stay awake" else "Default screen timeout restored",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                5 -> showQuickSitesDialog(activePaneIndex)
                6 -> {
                    panes.forEach { it.webView.clearCache(true) }
                    AdBlocker.resetCounter()
                    updateAdBlockUi()
                    Toast.makeText(this, "Cache & ad counter cleared", Toast.LENGTH_SHORT).show()
                }
                7 -> confirmClearSiteData()
            }
            true
        }
        popup.show()
    }

    private fun confirmClearSiteData() {
        AlertDialog.Builder(this, R.style.Theme_CryptoGridBrowser_Dialog)
            .setTitle("Clear Cookies & Logins?")
            .setMessage("This will sign you out of exchanges and clear saved site storage across all windows.")
            .setPositiveButton("Clear") { _, _ ->
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                WebStorage.getInstance().deleteAllData()
                panes.forEach { it.webView.clearCache(true) }
                Toast.makeText(this, "All site data cleared", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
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
                    customFullscreenView != null -> onExitFullscreen()
                    isZenMode -> toggleZenMode(false)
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

    // --- BrowserPaneView.PaneListener ---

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

    override fun onUrlChanged(paneIndex: Int, url: String) {
        // Already persisted inside BrowserPaneView
    }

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
    }

    override fun onResume() {
        super.onResume()
        panes.forEach { it.onResumePane() }
    }

    override fun onDestroy() {
        panes.forEach { it.destroyPane() }
        super.onDestroy()
    }
}
