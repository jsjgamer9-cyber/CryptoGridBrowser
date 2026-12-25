package com.cryptogrid.browser

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@SuppressLint("ViewConstructor")
class TradeJournalView(
    context: Context,
    private val journal: TradeJournal
) : FrameLayout(context) {

    private val tvStats: TextView
    private val listContainer: LinearLayout
    private val dateFmt = SimpleDateFormat("MM-dd HH:mm", Locale.US)

    init {
        LayoutInflater.from(context).inflate(R.layout.view_trade_journal, this, true)
        tvStats = findViewById(R.id.tvJournalStats)
        listContainer = findViewById(R.id.journalListContainer)
        findViewById<Button>(R.id.btnJournalClear).setOnClickListener {
            journal.clearAll()
            refresh()
        }
        refresh()
    }

    fun refresh() {
        val st = journal.computeStats()
        tvStats.text = String.format(
            Locale.US,
            "Win Rate: %.1f%% · Closed: %d (%dW / %dL) · Open: %d · Net PnL: %s$%.2f",
            st.winRatePct,
            st.totalClosed,
            st.wins,
            st.losses,
            st.openCount,
            if (st.netPnlUsd >= 0) "+" else "-",
            kotlin.math.abs(st.netPnlUsd)
        )

        listContainer.removeAllViews()
        val entries = journal.getEntries()
        if (entries.isEmpty()) {
            val empty = TextView(context).apply {
                text = "No trades logged yet. Place a Paper/Testnet/Live trade from Terminal or Scanner."
                setTextColor(ContextCompat.getColor(context, R.color.text_muted))
                textSize = 12f
                setPadding(16, 32, 16, 32)
            }
            listContainer.addView(empty)
            return
        }

        for (e in entries) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_chip_button)
                setPadding(24, 18, 24, 18)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 12 }
            }

            val top = TextView(context).apply {
                text = String.format(
                    Locale.US,
                    "%s %s (%dx) · %s [%s] · %s",
                    e.symbol, e.side, e.leverage, e.mode, e.source, dateFmt.format(Date(e.timestamp))
                )
                textSize = 12f
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            }

            val pnlColor = when {
                e.status == "OPEN" -> R.color.text_muted
                e.pnlUsd >= 0 -> R.color.accent_green
                else -> R.color.accent_red
            }
            val detail = TextView(context).apply {
                text = String.format(
                    Locale.US,
                    "Entry: %.6f · SL: %.6f · TP: %.6f · Status: %s · PnL: %s$%.2f",
                    e.entryPrice, e.slPrice, e.tpPrice, e.status,
                    if (e.pnlUsd >= 0) "+" else "-", kotlin.math.abs(e.pnlUsd)
                )
                textSize = 11f
                setTextColor(ContextCompat.getColor(context, pnlColor))
            }
            card.addView(top)
            card.addView(detail)
            listContainer.addView(card)
        }
    }
}
