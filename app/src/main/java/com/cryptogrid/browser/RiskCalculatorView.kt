package com.cryptogrid.browser

import android.annotation.SuppressLint
import android.content.Context
import android.view.LayoutInflater
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs

@SuppressLint("ViewConstructor")
class RiskCalculatorView(context: Context) : FrameLayout(context) {

    private val etAccount: EditText
    private val etRiskPct: EditText
    private val etEntry: EditText
    private val etLeverage: EditText
    private val etSl: EditText
    private val etTp: EditText
    private val tvOutput: TextView

    init {
        LayoutInflater.from(context).inflate(R.layout.view_risk_calculator, this, true)
        etAccount = findViewById(R.id.calcAccount)
        etRiskPct = findViewById(R.id.calcRiskPct)
        etEntry = findViewById(R.id.calcEntry)
        etLeverage = findViewById(R.id.calcLeverage)
        etSl = findViewById(R.id.calcSl)
        etTp = findViewById(R.id.calcTp)
        tvOutput = findViewById(R.id.tvCalcOutput)

        findViewById<Button>(R.id.btnCalcCompute).setOnClickListener { compute() }
        compute()
    }

    private fun compute() {
        val acc = etAccount.text.toString().toDoubleOrNull() ?: 0.0
        val riskPct = etRiskPct.text.toString().toDoubleOrNull() ?: 0.0
        val entry = etEntry.text.toString().toDoubleOrNull() ?: 0.0
        val lev = (etLeverage.text.toString().toIntOrNull() ?: 1).coerceIn(1, 125)
        val sl = etSl.text.toString().toDoubleOrNull() ?: 0.0
        val tp = etTp.text.toString().toDoubleOrNull() ?: 0.0

        val slDist = abs(entry - sl)
        if (acc <= 0 || entry <= 0 || sl <= 0 || slDist <= 0) {
            tvOutput.text = "Enter valid Account, Entry, and Stop-Loss prices."
            return
        }

        val isLong = sl < entry
        val riskUsd = acc * (riskPct / 100.0)
        val qty = riskUsd / slDist
        val notionalUsd = qty * entry
        val requiredMargin = notionalUsd / lev
        val tpDist = if (tp > 0) abs(tp - entry) else 0.0
        val rr = if (tpDist > 0) tpDist / slDist else 0.0
        val profitUsd = qty * tpDist
        val estLiq = if (isLong) entry * (1.0 - 0.9 / lev) else entry * (1.0 + 0.9 / lev)

        val warn = if (requiredMargin > acc) "\n⚠️ Margin exceeds account! Lower leverage or risk." else ""

        tvOutput.text = String.format(
            Locale.US,
            "Direction: %s (%d×)\n" +
                "Max Loss at SL: $%.2f (%.1f%% of account)\n" +
                "Exact Position Qty: %.4f units\n" +
                "Position Value (Notional): $%.2f\n" +
                "Required Margin: $%.2f\n" +
                "Est. Liquidation Price: %.6f\n" +
                "Reward-to-Risk: 1 : %.2f\n" +
                "Target Profit at TP: +$%.2f%s",
            if (isLong) "LONG" else "SHORT",
            lev,
            riskUsd,
            riskPct,
            qty,
            notionalUsd,
            requiredMargin,
            estLiq,
            rr,
            profitUsd,
            warn
        )
    }
}
