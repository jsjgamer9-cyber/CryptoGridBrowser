package com.cryptogrid.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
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

class MainActivity : AppCompatActivity() {

    private enum class AppSection(val title: String) {
        SCANNER("KALUA CRYPTO VIP"),
        TERMINAL("TERMINAL"),
        CALCULATOR("RISK CALC"),
        JOURNAL("JOURNAL")
    }

    private lateinit var prefs: PreferencesManager
    private lateinit var journal: TradeJournal
    private lateinit var drawerLayout: DrawerLayout
    private lateinit var topBar: LinearLayout
    private lateinit var topSectionTitle: TextView
    private lateinit var topModePill: TextView

    private lateinit var scannerContainer: FrameLayout
    private lateinit var terminalContainer: FrameLayout
    private lateinit var calculatorContainer: FrameLayout
    private lateinit var journalContainer: FrameLayout
    private lateinit var btnRestoreZen: TextView

    private lateinit var navScanner: TextView
    private lateinit var navTerminal: TextView
    private lateinit var navCalculator: TextView
    private lateinit var navJournal: TextView
    private lateinit var navApiSettings: TextView

    private lateinit var btnZen: ImageButton
    private lateinit var btnMore: ImageButton

    private lateinit var scannerWebView: WebView
    private lateinit var terminalView: TradingTerminalView
    private lateinit var calculatorView: RiskCalculatorView
    private lateinit var journalView: TradeJournalView

    private var currentSection: AppSection = AppSection.SCANNER
    private var isZenMode: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = PreferencesManager(this)
        journal = TradeJournal(this)

        applyDarkSystemBars()
        bindViews()
        initTradingModules()
        applyKeepScreenOn(prefs.keepScreenOn)
        switchSection(AppSection.SCANNER)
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
        topModePill = findViewById(R.id.topModePill)

        scannerContainer = findViewById(R.id.scannerContainer)
        terminalContainer = findViewById(R.id.terminalContainer)
        calculatorContainer = findViewById(R.id.calculatorContainer)
        journalContainer = findViewById(R.id.journalContainer)
        btnRestoreZen = findViewById(R.id.btnRestoreZen)

        navScanner = findViewById(R.id.navScanner)
        navTerminal = findViewById(R.id.navTerminal)
        navCalculator = findViewById(R.id.navCalculator)
        navJournal = findViewById(R.id.navJournal)
        navApiSettings = findViewById(R.id.navApiSettings)

        btnZen = findViewById(R.id.btnZen)
        btnMore = findViewById(R.id.btnMore)

        findViewById<ImageButton>(R.id.btnMenuDrawer).setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        navScanner.setOnClickListener { switchSection(AppSection.SCANNER); drawerLayout.closeDrawers() }
        navTerminal.setOnClickListener { switchSection(AppSection.TERMINAL); drawerLayout.closeDrawers() }
        navCalculator.setOnClickListener { switchSection(AppSection.CALCULATOR); drawerLayout.closeDrawers() }
        navJournal.setOnClickListener { switchSection(AppSection.JOURNAL); drawerLayout.closeDrawers() }
        navApiSettings.setOnClickListener {
            drawerLayout.closeDrawers()
            showApiSettingsDialog()
        }

        btnZen.setOnClickListener { toggleZenMode(true) }
        btnRestoreZen.setOnClickListener { toggleZenMode(false) }
        btnMore.setOnClickListener { showOverflowMenu(it) }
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
                try {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.tradingview.com/chart/?symbol=BINANCE:${symbol}.P")
                    )
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "No external browser found", Toast.LENGTH_SHORT).show()
                }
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

        scannerContainer.visibility = if (section == AppSection.SCANNER) View.VISIBLE else View.GONE
        terminalContainer.visibility = if (section == AppSection.TERMINAL) View.VISIBLE else View.GONE
        calculatorContainer.visibility = if (section == AppSection.CALCULATOR) View.VISIBLE else View.GONE
        journalContainer.visibility = if (section == AppSection.JOURNAL) View.VISIBLE else View.GONE

        topModePill.text = prefs.tradingMode.name + (if (prefs.autoTradeArmed) " · AUTO ON" else "")

        if (section == AppSection.TERMINAL) terminalView.refreshModeAndUi()
        if (section == AppSection.JOURNAL) journalView.refresh()

        val navMap = listOf(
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

    private fun toggleZenMode(enable: Boolean) {
        isZenMode = enable
        topBar.visibility = if (enable) View.GONE else View.VISIBLE
        btnRestoreZen.visibility = if (enable) View.VISIBLE else View.GONE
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
        menu.add(0, 1, 0, "Reload Scanner")
        menu.add(0, 2, 1, if (prefs.keepScreenOn) "Keep Screen On: ON" else "Keep Screen On: OFF")
        menu.add(0, 3, 2, "Binance API Keys & Safety")

        popup.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> scannerWebView.reload()
                2 -> {
                    val newState = !prefs.keepScreenOn
                    prefs.keepScreenOn = newState
                    applyKeepScreenOn(newState)
                }
                3 -> showApiSettingsDialog()
            }
            true
        }
        popup.show()
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    drawerLayout.isDrawerOpen(GravityCompat.START) -> drawerLayout.closeDrawers()
                    isZenMode -> toggleZenMode(false)
                    currentSection != AppSection.SCANNER -> switchSection(AppSection.SCANNER)
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })
    }

    override fun onPause() {
        super.onPause()
        scannerWebView.onPause()
    }

    override fun onResume() {
        super.onResume()
        scannerWebView.onResume()
    }

    override fun onDestroy() {
        scannerWebView.destroy()
        super.onDestroy()
    }
}
