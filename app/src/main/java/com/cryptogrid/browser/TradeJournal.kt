package com.cryptogrid.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class JournalEntry(
    val id: Long,
    val timestamp: Long,
    val symbol: String,
    val side: String,       // LONG / SHORT
    val mode: String,       // PAPER / TESTNET / LIVE
    val entryPrice: Double,
    val slPrice: Double,
    val tpPrice: Double,
    val marginUsd: Double,
    val leverage: Int,
    val status: String,     // OPEN / TP_HIT / SL_HIT / CLOSED
    val pnlUsd: Double,
    val source: String      // MANUAL / AUTO
)

data class JournalStats(
    val totalClosed: Int,
    val wins: Int,
    val losses: Int,
    val winRatePct: Double,
    val netPnlUsd: Double,
    val openCount: Int
)

class TradeJournal(context: Context) {

    private val prefs = context.getSharedPreferences("cryptogrid_journal", Context.MODE_PRIVATE)

    fun getEntries(): List<JournalEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        JournalEntry(
                            id = o.optLong("id"),
                            timestamp = o.optLong("ts"),
                            symbol = o.optString("sym"),
                            side = o.optString("side"),
                            mode = o.optString("mode"),
                            entryPrice = o.optDouble("entry"),
                            slPrice = o.optDouble("sl"),
                            tpPrice = o.optDouble("tp"),
                            marginUsd = o.optDouble("margin"),
                            leverage = o.optInt("lev", 1),
                            status = o.optString("status", "OPEN"),
                            pnlUsd = o.optDouble("pnl", 0.0),
                            source = o.optString("src", "MANUAL")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun addEntry(entry: JournalEntry) {
        val list = getEntries().toMutableList()
        list.add(0, entry)
        if (list.size > 100) {
            save(list.take(100))
        } else {
            save(list)
        }
    }

    fun updateStatus(id: Long, newStatus: String, pnlUsd: Double) {
        val updated = getEntries().map {
            if (it.id == id) it.copy(status = newStatus, pnlUsd = pnlUsd) else it
        }
        save(updated)
    }

    fun clearAll() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    fun computeStats(): JournalStats {
        val list = getEntries()
        val closed = list.filter { it.status != "OPEN" }
        val wins = closed.count { it.pnlUsd > 0.0 || it.status == "TP_HIT" }
        val losses = closed.count { it.pnlUsd < 0.0 || it.status == "SL_HIT" }
        val total = closed.size
        val wr = if (total > 0) (wins.toDouble() / total) * 100.0 else 0.0
        val net = closed.sumOf { it.pnlUsd }
        val openCount = list.count { it.status == "OPEN" }
        return JournalStats(total, wins, losses, wr, net, openCount)
    }

    private fun save(list: List<JournalEntry>) {
        val arr = JSONArray()
        for (e in list) {
            arr.put(
                JSONObject().apply {
                    put("id", e.id)
                    put("ts", e.timestamp)
                    put("sym", e.symbol)
                    put("side", e.side)
                    put("mode", e.mode)
                    put("entry", e.entryPrice)
                    put("sl", e.slPrice)
                    put("tp", e.tpPrice)
                    put("margin", e.marginUsd)
                    put("lev", e.leverage)
                    put("status", e.status)
                    put("pnl", e.pnlUsd)
                    put("src", e.source)
                }
            )
        }
        prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }

    companion object {
        private const val KEY_ENTRIES = "journal_entries"
    }
}
