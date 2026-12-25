package com.cryptogrid.browser

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs

@SuppressLint("ViewConstructor")
class TradingTerminalView(
    context: Context,
    private val prefs: PreferencesManager,
    private val journal: TradeJournal,
    private val onRequestApiSettings: () -> Unit,
    private val onJournalUpdated: () -> Unit
) : FrameLayout(context) {

    private val termModeLabel: TextView
    private val termBalanceText: TextView
    private val etSymbol: EditText
    private val tvMarkPrice: TextView
    private val etMargin: EditText
    private val etLeverage: EditText
    private val etSl: EditText
    private val etTp: EditText
    private val switchAutoTrade: SwitchCompat
    private val tvAutoSummary: TextView
    private val tvAutoLog: TextView
    private val positionsContainer: LinearLayout

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoCooldown = HashMap<String, Long>()

    init {
        LayoutInflater.from(context).inflate(R.layout.view_trading_terminal, this, true)

        termModeLabel = findViewById(R.id.termModeLabel)
        termBalanceText = findViewById(R.id.termBalanceText)
        etSymbol = findViewById(R.id.etTermSymbol)
        tvMarkPrice = findViewById(R.id.tvTermMarkPrice)
        etMargin = findViewById(R.id.etTermMargin)
        etLeverage = findViewById(R.id.etTermLeverage)
        etSl = findViewById(R.id.etTermSl)
        etTp = findViewById(R.id.etTermTp)
        switchAutoTrade = findViewById(R.id.switchAutoTrade)
        tvAutoSummary = findViewById(R.id.tvAutoSummary)
        tvAutoLog = findViewById(R.id.tvAutoLog)
        positionsContainer = findViewById(R.id.positionsListContainer)

        etMargin.setText(String.format(Locale.US, "%.1f", prefs.autoMarginUsd))
        etLeverage.setText(prefs.autoLeverage.toString())

        findViewById<Button>(R.id.btnApiConfig).setOnClickListener { onRequestApiSettings() }
        findViewById<Button>(R.id.btnRefreshAccount).setOnClickListener { syncAccount() }
        findViewById<Button>(R.id.btnFetchPrice).setOnClickListener { fetchMarkPrice() }
        findViewById<Button>(R.id.btnOrderLong).setOnClickListener { submitManualOrder(isLong = true) }
        findViewById<Button>(R.id.btnOrderShort).setOnClickListener { submitManualOrder(isLong = false) }

        switchAutoTrade.isChecked = prefs.autoTradeArmed
        switchAutoTrade.setOnCheckedChangeListener { _, isChecked ->
            prefs.autoTradeArmed = isChecked
            updateAutoUi()
        }

        refreshModeAndUi()
    }

    fun refreshModeAndUi() {
        val mode = prefs.tradingMode
        termModeLabel.text = mode.label
        val colorRes = if (mode == TradingMode.LIVE) R.color.accent_red else R.color.accent_green
        termModeLabel.setTextColor(ContextCompat.getColor(context, colorRes))
        updateAutoUi()
        syncAccount()
    }

    private fun updateAutoUi() {
        tvAutoSummary.text = String.format(
            Locale.US,
            "Score ≥ %d · Margin $%.1f (%dx) · TP %.1f%% / SL %.1f%% · Daily Max Loss $%.1f",
            prefs.autoMinScore, prefs.autoMarginUsd, prefs.autoLeverage,
            prefs.autoTpPct, prefs.autoSlPct, prefs.autoMaxDailyLossUsd
        )
        if (!prefs.autoTradeArmed) {
            tvAutoLog.text = "Auto-Trader: DISARMED (open Scanner to feed live signals)"
        } else {
            tvAutoLog.text = "Auto-Trader: ARMED in ${prefs.tradingMode.name} mode — waiting for Score ≥ ${prefs.autoMinScore}…"
        }
    }

    fun prefillFromScanner(symbol: String, side: String, price: Double, sl: Double, tp: Double) {
        etSymbol.setText(symbol)
        tvMarkPrice.text = String.format(Locale.US, "Mark Price: %.6f", price)
        etSl.setText(String.format(Locale.US, "%.6f", sl))
        etTp.setText(String.format(Locale.US, "%.6f", tp))
        Toast.makeText(context, "Loaded $symbol ($side) into Terminal", Toast.LENGTH_SHORT).show()
    }

    fun onScannerSignal(symbol: String, side: String, price: Double, score: Int, reason: String) {
        if (!prefs.autoTradeArmed) return
        if (score < prefs.autoMinScore) return

        val now = System.currentTimeMillis()
        val last = autoCooldown[symbol] ?: 0L
        if (now - last < 15 * 60 * 1000L) return // 15-min cooldown per symbol

        // Daily loss kill-switch check
        val todayPnl = journal.getEntries()
            .filter { now - it.timestamp < 24 * 60 * 60 * 1000L && it.status != "OPEN" }
            .sumOf { it.pnlUsd }
        if (todayPnl <= -prefs.autoMaxDailyLossUsd) {
            mainHandler.post {
                prefs.autoTradeArmed = false
                switchAutoTrade.isChecked = false
                tvAutoLog.text = "KILL-SWITCH TRIGGERED: Daily loss limit ($${prefs.autoMaxDailyLossUsd}) reached. Disarmed."
            }
            return
        }

        autoCooldown[symbol] = now
        val isLong = side.equals("LONG", ignoreCase = true)
        val sl = if (isLong) price * (1.0 - prefs.autoSlPct / 100.0) else price * (1.0 + prefs.autoSlPct / 100.0)
        val tp = if (isLong) price * (1.0 + prefs.autoTpPct / 100.0) else price * (1.0 - prefs.autoTpPct / 100.0)

        executeOrder(
            symbol = symbol,
            isLong = isLong,
            marginUsd = prefs.autoMarginUsd,
            leverage = prefs.autoLeverage,
            slPrice = sl,
            tpPrice = tp,
            source = "AUTO($reason/$score)"
        )
    }

    private fun fetchMarkPrice() {
        val sym = etSymbol.text.toString().trim().uppercase()
        if (sym.isEmpty()) return
        val mode = prefs.tradingMode
        tvMarkPrice.text = "Fetching mark price…"
        executor.execute {
            try {
                val p = BinanceFuturesApi.getMarkPrice(sym, mode)
                mainHandler.post {
                    tvMarkPrice.text = String.format(Locale.US, "Mark Price: %.6f", p)
                    if (etSl.text.isNullOrBlank()) {
                        etSl.setText(String.format(Locale.US, "%.6f", p * 0.988))
                    }
                    if (etTp.text.isNullOrBlank()) {
                        etTp.setText(String.format(Locale.US, "%.6f", p * 1.025))
                    }
                }
            } catch (e: Exception) {
                mainHandler.post { tvMarkPrice.text = "Price error: ${e.message}" }
            }
        }
    }

    private fun submitManualOrder(isLong: Boolean) {
        val sym = etSymbol.text.toString().trim().uppercase()
        val margin = etMargin.text.toString().toDoubleOrNull() ?: 0.0
        val lev = (etLeverage.text.toString().toIntOrNull() ?: 5).coerceIn(1, 25)
        val sl = etSl.text.toString().toDoubleOrNull()
        val tp = etTp.text.toString().toDoubleOrNull()

        if (sym.isEmpty() || margin <= 0) {
            Toast.makeText(context, "Enter valid symbol & margin", Toast.LENGTH_SHORT).show()
            return
        }
        prefs.autoMarginUsd = margin
        prefs.autoLeverage = lev
        executeOrder(sym, isLong, margin, lev, sl, tp, "MANUAL")
    }

    private fun executeOrder(
        symbol: String,
        isLong: Boolean,
        marginUsd: Double,
        leverage: Int,
        slPrice: Double?,
        tpPrice: Double?,
        source: String
    ) {
        val mode = prefs.tradingMode
        if (mode == TradingMode.PAPER) {
            executor.execute {
                val mark = try {
                    BinanceFuturesApi.getMarkPrice(symbol, TradingMode.PAPER)
                } catch (_: Exception) {
                    0.0
                }
                val entry = if (mark > 0) mark else 1.0
                val id = System.currentTimeMillis()
                journal.addEntry(
                    JournalEntry(
                        id = id,
                        timestamp = id,
                        symbol = symbol,
                        side = if (isLong) "LONG" else "SHORT",
                        mode = "PAPER",
                        entryPrice = entry,
                        slPrice = slPrice ?: 0.0,
                        tpPrice = tpPrice ?: 0.0,
                        marginUsd = marginUsd,
                        leverage = leverage,
                        status = "OPEN",
                        pnlUsd = 0.0,
                        source = source
                    )
                )
                mainHandler.post {
                    Toast.makeText(context, "Paper ${if (isLong) "LONG" else "SHORT"} $symbol @ $entry", Toast.LENGTH_SHORT).show()
                    tvAutoLog.text = "Last order [$source]: PAPER ${if (isLong) "LONG" else "SHORT"} $symbol @ $entry"
                    syncAccount()
                    onJournalUpdated()
                }
            }
            return
        }

        val key = prefs.binanceApiKey
        val sec = prefs.binanceApiSecret
        if (key.isBlank() || sec.isBlank()) {
            Toast.makeText(context, "Set Binance API Key & Secret first", Toast.LENGTH_SHORT).show()
            onRequestApiSettings()
            return
        }

        executor.execute {
            val res = try {
                BinanceFuturesApi.placeMarketBracketOrder(
                    symbol = symbol,
                    isLong = isLong,
                    usdtMargin = marginUsd,
                    leverage = leverage,
                    slPrice = slPrice,
                    tpPrice = tpPrice,
                    apiKey = key,
                    apiSecret = sec,
                    mode = mode
                )
            } catch (e: Exception) {
                OrderResult(false, e.message ?: "Order failed")
            }

            if (res.success) {
                val id = System.currentTimeMillis()
                journal.addEntry(
                    JournalEntry(
                        id = id,
                        timestamp = id,
                        symbol = symbol,
                        side = if (isLong) "LONG" else "SHORT",
                        mode = mode.name,
                        entryPrice = res.executedPrice,
                        slPrice = slPrice ?: 0.0,
                        tpPrice = tpPrice ?: 0.0,
                        marginUsd = marginUsd,
                        leverage = leverage,
                        status = "OPEN",
                        pnlUsd = 0.0,
                        source = source
                    )
                )
            }

            mainHandler.post {
                Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                tvAutoLog.text = "Last order [$source]: ${res.message}"
                syncAccount()
                onJournalUpdated()
            }
        }
    }

    fun syncAccount() {
        val mode = prefs.tradingMode
        if (mode == TradingMode.PAPER) {
            termBalanceText.text = String.format(Locale.US, "Paper Balance: $%.2f USDT", prefs.paperBalanceUsd)
            renderPaperPositions()
            return
        }

        val key = prefs.binanceApiKey
        val sec = prefs.binanceApiSecret
        if (key.isBlank() || sec.isBlank()) {
            termBalanceText.text = "${mode.name}: Set API Keys to sync balance & positions"
            positionsContainer.removeAllViews()
            return
        }

        executor.execute {
            try {
                val bal = BinanceFuturesApi.getBalance(key, sec, mode)
                val pos = BinanceFuturesApi.getOpenPositions(key, sec, mode)
                mainHandler.post {
                    termBalanceText.text = String.format(
                        Locale.US,
                        "Wallet: $%.2f · Avail: $%.2f · Unr. PnL: %s$%.2f",
                        bal.walletBalance, bal.availableBalance,
                        if (bal.unrealizedPnl >= 0) "+" else "-", abs(bal.unrealizedPnl)
                    )
                    renderApiPositions(pos, key, sec, mode)
                }
            } catch (e: Exception) {
                mainHandler.post {
                    termBalanceText.text = "API sync error: ${e.message}"
                }
            }
        }
    }

    private fun renderPaperPositions() {
        positionsContainer.removeAllViews()
        val open = journal.getEntries().filter { it.status == "OPEN" && it.mode == "PAPER" }
        if (open.isEmpty()) {
            positionsContainer.addView(TextView(context).apply {
                text = "No open Paper positions."
                setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                textSize = 12f
            })
            return
        }

        for (p in open) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_chip_button)
                setPadding(20, 16, 20, 16)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
            }
            row.addView(TextView(context).apply {
                text = String.format(Locale.US, "%s %s (%dx) · Margin $%.2f @ %.6f", p.symbol, p.side, p.leverage, p.marginUsd, p.entryPrice)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                textSize = 12f
            })
            val btns = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 10, 0, 0)
            }
            val tpBtn = Button(context).apply {
                text = "Close TP (+)"
                textSize = 10f
                setOnClickListener {
                    val tpDist = if (p.tpPrice > 0 && p.entryPrice > 0) abs(p.tpPrice - p.entryPrice) / p.entryPrice else 0.025
                    val pnl = p.marginUsd * p.leverage * tpDist
                    journal.updateStatus(p.id, "TP_HIT", pnl)
                    prefs.paperBalanceUsd += pnl
                    syncAccount()
                    onJournalUpdated()
                }
            }
            val slBtn = Button(context).apply {
                text = "Close SL (-)"
                textSize = 10f
                setOnClickListener {
                    val slDist = if (p.slPrice > 0 && p.entryPrice > 0) abs(p.entryPrice - p.slPrice) / p.entryPrice else 0.012
                    val pnl = -(p.marginUsd * p.leverage * slDist)
                    journal.updateStatus(p.id, "SL_HIT", pnl)
                    prefs.paperBalanceUsd += pnl
                    syncAccount()
                    onJournalUpdated()
                }
            }
            btns.addView(tpBtn)
            btns.addView(slBtn)
            row.addView(btns)
            positionsContainer.addView(row)
        }
    }

    private fun renderApiPositions(list: List<FuturesPosition>, key: String, sec: String, mode: TradingMode) {
        positionsContainer.removeAllViews()
        if (list.isEmpty()) {
            positionsContainer.addView(TextView(context).apply {
                text = "No open ${mode.name} positions."
                setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                textSize = 12f
            })
            return
        }
        for (p in list) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                setBackgroundResource(R.drawable.bg_chip_button)
                setPadding(20, 16, 20, 16)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
            }
            val info = TextView(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                text = String.format(
                    Locale.US,
                    "%s %s (%.4f)\nEntry %.5f · PnL %s$%.2f",
                    p.symbol, if (p.positionAmt > 0) "LONG" else "SHORT", abs(p.positionAmt),
                    p.entryPrice, if (p.unrealizedPnl >= 0) "+" else "-", abs(p.unrealizedPnl)
                )
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, if (p.unrealizedPnl >= 0) R.color.accent_green else R.color.accent_red))
            }
            val closeBtn = Button(context).apply {
                text = "Close"
                textSize = 11f
                setOnClickListener {
                    executor.execute {
                        val res = BinanceFuturesApi.closePositionMarket(p, key, sec, mode)
                        mainHandler.post {
                            Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                            syncAccount()
                        }
                    }
                }
            }
            row.addView(info)
            row.addView(closeBtn)
            positionsContainer.addView(row)
        }
    }
}
