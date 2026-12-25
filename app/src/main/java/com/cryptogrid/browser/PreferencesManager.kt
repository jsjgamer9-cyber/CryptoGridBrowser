package com.cryptogrid.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class PreferencesManager(context: Context) {

    private val prefs = context.getSharedPreferences("cryptogrid_prefs", Context.MODE_PRIVATE)

    var layoutMode: LayoutMode
        get() = LayoutMode.fromId(prefs.getString(KEY_LAYOUT_MODE, LayoutMode.GRID_2X2.id))
        set(value) = prefs.edit().putString(KEY_LAYOUT_MODE, value.id).apply()

    var adBlockEnabled: Boolean
        get() = prefs.getBoolean(KEY_AD_BLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_AD_BLOCK, value).apply()

    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true)
        set(value) = prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, value).apply()

    var showPaneHeaders: Boolean
        get() = prefs.getBoolean(KEY_SHOW_HEADERS, true)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_HEADERS, value).apply()

    var activePaneIndex: Int
        get() = prefs.getInt(KEY_ACTIVE_PANE, 0).coerceIn(0, 3)
        set(value) = prefs.edit().putInt(KEY_ACTIVE_PANE, value.coerceIn(0, 3)).apply()

    var splitXRatio: Float
        get() = prefs.getFloat(KEY_SPLIT_X, 0.5f).coerceIn(0.15f, 0.85f)
        set(value) = prefs.edit().putFloat(KEY_SPLIT_X, value.coerceIn(0.15f, 0.85f)).apply()

    var splitYRatio: Float
        get() = prefs.getFloat(KEY_SPLIT_Y, 0.5f).coerceIn(0.15f, 0.85f)
        set(value) = prefs.edit().putFloat(KEY_SPLIT_Y, value.coerceIn(0.15f, 0.85f)).apply()

    var tripleBottomXRatio: Float
        get() = prefs.getFloat(KEY_TRIPLE_BOTTOM_X, 0.5f).coerceIn(0.15f, 0.85f)
        set(value) = prefs.edit().putFloat(KEY_TRIPLE_BOTTOM_X, value.coerceIn(0.15f, 0.85f)).apply()

    fun getPaneUrl(index: Int): String {
        val defaultUrl = CryptoSitePresets.defaultPaneUrls.getOrElse(index) { CryptoSitePresets.defaultPaneUrls[0] }
        return prefs.getString("${KEY_PANE_URL}_$index", defaultUrl).orEmpty().ifBlank { defaultUrl }
    }

    fun setPaneUrl(index: Int, url: String) {
        prefs.edit().putString("${KEY_PANE_URL}_$index", url).apply()
    }

    fun isPaneDesktopMode(index: Int): Boolean {
        return prefs.getBoolean("${KEY_PANE_DESKTOP}_$index", false)
    }

    fun setPaneDesktopMode(index: Int, desktop: Boolean) {
        prefs.edit().putBoolean("${KEY_PANE_DESKTOP}_$index", desktop).apply()
    }

    fun getCustomBookmarks(): List<CryptoSite> {
        val raw = prefs.getString(KEY_CUSTOM_BOOKMARKS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val name = obj.optString("name").trim()
                    val url = obj.optString("url").trim()
                    if (name.isNotEmpty() && url.isNotEmpty()) {
                        add(
                            CryptoSite(
                                name = name,
                                url = url,
                                category = "Custom",
                                preferDesktop = obj.optBoolean("desktop", false)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addCustomBookmark(name: String, url: String, preferDesktop: Boolean) {
        val list = getCustomBookmarks().toMutableList()
        list.removeAll { it.url.equals(url, ignoreCase = true) }
        list.add(0, CryptoSite(name.trim(), url.trim(), "Custom", preferDesktop))
        saveCustomBookmarks(list)
    }

    fun removeCustomBookmark(url: String) {
        val list = getCustomBookmarks().filterNot { it.url.equals(url, ignoreCase = true) }
        saveCustomBookmarks(list)
    }

    private fun saveCustomBookmarks(list: List<CryptoSite>) {
        val arr = JSONArray()
        for (site in list) {
            arr.put(
                JSONObject().apply {
                    put("name", site.name)
                    put("url", site.url)
                    put("desktop", site.preferDesktop)
                }
            )
        }
        prefs.edit().putString(KEY_CUSTOM_BOOKMARKS, arr.toString()).apply()
    }

    fun resetSplitRatios() {
        prefs.edit()
            .putFloat(KEY_SPLIT_X, 0.5f)
            .putFloat(KEY_SPLIT_Y, 0.5f)
            .putFloat(KEY_TRIPLE_BOTTOM_X, 0.5f)
            .apply()
    }

    // --- Binance API & Auto-Trader Settings ---
    var tradingMode: TradingMode
        get() = TradingMode.fromId(prefs.getString(KEY_TRADING_MODE, TradingMode.PAPER.id))
        set(value) = prefs.edit().putString(KEY_TRADING_MODE, value.id).apply()

    var binanceApiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    var binanceApiSecret: String
        get() = prefs.getString(KEY_API_SECRET, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_SECRET, value.trim()).apply()

    var autoTradeArmed: Boolean
        get() = prefs.getBoolean(KEY_AUTO_ARMED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_ARMED, value).apply()

    var autoMarginUsd: Double
        get() = prefs.getFloat(KEY_AUTO_MARGIN, 2.0f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_AUTO_MARGIN, value.toFloat().coerceIn(1f, 5000f)).apply()

    var autoLeverage: Int
        get() = prefs.getInt(KEY_AUTO_LEV, 5).coerceIn(1, 25)
        set(value) = prefs.edit().putInt(KEY_AUTO_LEV, value.coerceIn(1, 25)).apply()

    var autoTpPct: Double
        get() = prefs.getFloat(KEY_AUTO_TP, 2.5f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_AUTO_TP, value.toFloat().coerceIn(0.4f, 50f)).apply()

    var autoSlPct: Double
        get() = prefs.getFloat(KEY_AUTO_SL, 1.2f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_AUTO_SL, value.toFloat().coerceIn(0.3f, 25f)).apply()

    var autoMinScore: Int
        get() = prefs.getInt(KEY_AUTO_MIN_SCORE, 70).coerceIn(40, 95)
        set(value) = prefs.edit().putInt(KEY_AUTO_MIN_SCORE, value.coerceIn(40, 95)).apply()

    var autoMaxDailyLossUsd: Double
        get() = prefs.getFloat(KEY_AUTO_MAX_LOSS, 5.0f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_AUTO_MAX_LOSS, value.toFloat().coerceIn(1f, 10000f)).apply()

    var paperBalanceUsd: Double
        get() = prefs.getFloat(KEY_PAPER_BAL, 100.0f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_PAPER_BAL, value.toFloat().coerceAtLeast(0f)).apply()

    companion object {
        private const val KEY_LAYOUT_MODE = "layout_mode"
        private const val KEY_AD_BLOCK = "ad_block_enabled"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_SHOW_HEADERS = "show_pane_headers"
        private const val KEY_ACTIVE_PANE = "active_pane"
        private const val KEY_SPLIT_X = "split_x_ratio"
        private const val KEY_SPLIT_Y = "split_y_ratio"
        private const val KEY_TRIPLE_BOTTOM_X = "triple_bottom_x_ratio"
        private const val KEY_PANE_URL = "pane_url"
        private const val KEY_PANE_DESKTOP = "pane_desktop"
        private const val KEY_CUSTOM_BOOKMARKS = "custom_bookmarks"
        private const val KEY_TRADING_MODE = "trading_mode"
        private const val KEY_API_KEY = "binance_api_key"
        private const val KEY_API_SECRET = "binance_api_secret"
        private const val KEY_AUTO_ARMED = "auto_trade_armed"
        private const val KEY_AUTO_MARGIN = "auto_margin_usd"
        private const val KEY_AUTO_LEV = "auto_leverage"
        private const val KEY_AUTO_TP = "auto_tp_pct"
        private const val KEY_AUTO_SL = "auto_sl_pct"
        private const val KEY_AUTO_MIN_SCORE = "auto_min_score"
        private const val KEY_AUTO_MAX_LOSS = "auto_max_daily_loss"
        private const val KEY_PAPER_BAL = "paper_balance_usd"
    }
}
