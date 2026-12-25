package com.cryptogrid.browser

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

enum class TradingMode(val id: String, val label: String, val baseUrl: String) {
    PAPER("paper", "PAPER (Simulated)", "https://fapi.binance.com"),
    TESTNET("testnet", "TESTNET (Demo API)", "https://testnet.binancefuture.com"),
    LIVE("live", "LIVE (Real Money)", "https://fapi.binance.com");

    companion object {
        fun fromId(id: String?): TradingMode =
            entries.firstOrNull { it.id == id } ?: PAPER
    }
}

data class FuturesBalance(
    val walletBalance: Double,
    val availableBalance: Double,
    val unrealizedPnl: Double
)

data class FuturesPosition(
    val symbol: String,
    val positionAmt: Double,
    val entryPrice: Double,
    val markPrice: Double,
    val unrealizedPnl: Double,
    val leverage: Int
)

data class OrderResult(
    val success: Boolean,
    val message: String,
    val orderId: String = "",
    val executedPrice: Double = 0.0,
    val executedQty: Double = 0.0
)

/**
 * Native Binance USDT-M Futures REST API client with HMAC-SHA256 signing.
 * Runs cleanly inside Android with zero browser CORS restrictions.
 */
object BinanceFuturesApi {

    private fun sign(query: String, secret: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val bytes = mac.doFinal(query.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun request(
        baseUrl: String,
        path: String,
        method: String = "GET",
        params: LinkedHashMap<String, String> = linkedMapOf(),
        apiKey: String = "",
        apiSecret: String = "",
        signed: Boolean = false
    ): Pair<Int, String> {
        val queryBuilder = StringBuilder()
        if (signed) {
            params["timestamp"] = System.currentTimeMillis().toString()
            params["recvWindow"] = "10000"
        }
        var first = true
        for ((k, v) in params) {
            if (!first) queryBuilder.append("&")
            first = false
            queryBuilder.append(URLEncoder.encode(k, "UTF-8"))
                .append("=")
                .append(URLEncoder.encode(v, "UTF-8"))
        }
        var query = queryBuilder.toString()
        if (signed) {
            val sig = sign(query, apiSecret)
            query = if (query.isEmpty()) "signature=$sig" else "$query&signature=$sig"
        }

        val fullUrl = if (method == "GET" || method == "DELETE") {
            if (query.isEmpty()) "$baseUrl$path" else "$baseUrl$path?$query"
        } else {
            "$baseUrl$path"
        }

        val conn = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 12000
            setRequestProperty("User-Agent", "CryptoGridBrowser/1.1")
            if (apiKey.isNotBlank()) {
                setRequestProperty("X-MBX-APIKEY", apiKey)
            }
            if (method == "POST" || method == "PUT") {
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                outputStream.use { it.write(query.toByteArray(Charsets.UTF_8)) }
            }
        }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        val body = BufferedReader(InputStreamReader(stream)).use { it.readText() }
        conn.disconnect()
        return code to body
    }

    fun getMarkPrice(symbol: String, mode: TradingMode): Double {
        val (code, body) = request(
            baseUrl = mode.baseUrl,
            path = "/fapi/v1/premiumIndex",
            params = linkedMapOf("symbol" to symbol.uppercase())
        )
        if (code !in 200..299) throw IllegalStateException(parseError(body, code))
        return JSONObject(body).optDouble("markPrice", 0.0)
    }

    fun getSymbolStepPrecision(symbol: String, mode: TradingMode): Pair<Int, Int> {
        // Returns (quantityPrecision, pricePrecision)
        val (code, body) = request(baseUrl = mode.baseUrl, path = "/fapi/v1/exchangeInfo")
        if (code !in 200..299) return 1 to 4
        val arr = JSONObject(body).optJSONArray("symbols") ?: return 1 to 4
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            if (s.optString("symbol").equals(symbol, ignoreCase = true)) {
                return s.optInt("quantityPrecision", 1) to s.optInt("pricePrecision", 4)
            }
        }
        return 1 to 4
    }

    fun getBalance(apiKey: String, apiSecret: String, mode: TradingMode): FuturesBalance {
        val (code, body) = request(
            baseUrl = mode.baseUrl,
            path = "/fapi/v2/balance",
            apiKey = apiKey,
            apiSecret = apiSecret,
            signed = true
        )
        if (code !in 200..299) throw IllegalStateException(parseError(body, code))
        val arr = JSONArray(body)
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            if (item.optString("asset") == "USDT") {
                return FuturesBalance(
                    walletBalance = item.optDouble("balance", 0.0),
                    availableBalance = item.optDouble("availableBalance", 0.0),
                    unrealizedPnl = item.optDouble("crossUnPnl", 0.0)
                )
            }
        }
        return FuturesBalance(0.0, 0.0, 0.0)
    }

    fun getOpenPositions(apiKey: String, apiSecret: String, mode: TradingMode): List<FuturesPosition> {
        val (code, body) = request(
            baseUrl = mode.baseUrl,
            path = "/fapi/v2/positionRisk",
            apiKey = apiKey,
            apiSecret = apiSecret,
            signed = true
        )
        if (code !in 200..299) throw IllegalStateException(parseError(body, code))
        val arr = JSONArray(body)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val amt = obj.optDouble("positionAmt", 0.0)
                if (amt != 0.0) {
                    add(
                        FuturesPosition(
                            symbol = obj.optString("symbol"),
                            positionAmt = amt,
                            entryPrice = obj.optDouble("entryPrice", 0.0),
                            markPrice = obj.optDouble("markPrice", 0.0),
                            unrealizedPnl = obj.optDouble("unRealizedProfit", 0.0),
                            leverage = obj.optInt("leverage", 1)
                        )
                    )
                }
            }
        }
    }

    fun setLeverage(symbol: String, leverage: Int, apiKey: String, apiSecret: String, mode: TradingMode) {
        request(
            baseUrl = mode.baseUrl,
            path = "/fapi/v1/leverage",
            method = "POST",
            params = linkedMapOf(
                "symbol" to symbol.uppercase(),
                "leverage" to leverage.coerceIn(1, 50).toString()
            ),
            apiKey = apiKey,
            apiSecret = apiSecret,
            signed = true
        )
    }

    fun placeMarketBracketOrder(
        symbol: String,
        isLong: Boolean,
        usdtMargin: Double,
        leverage: Int,
        slPrice: Double?,
        tpPrice: Double?,
        apiKey: String,
        apiSecret: String,
        mode: TradingMode
    ): OrderResult {
        val cleanSym = symbol.uppercase().trim()
        val mark = getMarkPrice(cleanSym, mode)
        if (mark <= 0.0) return OrderResult(false, "Invalid mark price for $cleanSym")

        val (qtyPrec, pricePrec) = getSymbolStepPrecision(cleanSym, mode)
        val notional = usdtMargin * leverage
        val rawQty = notional / mark
        val qtyStr = "%.${qtyPrec}f".format(java.util.Locale.US, rawQty)
        val qtyVal = qtyStr.toDoubleOrNull() ?: 0.0
        if (qtyVal <= 0.0) return OrderResult(false, "Order size too small for $cleanSym precision")

        setLeverage(cleanSym, leverage, apiKey, apiSecret, mode)

        val side = if (isLong) "BUY" else "SELL"
        val closeSide = if (isLong) "SELL" else "BUY"

        val (code, body) = request(
            baseUrl = mode.baseUrl,
            path = "/fapi/v1/order",
            method = "POST",
            params = linkedMapOf(
                "symbol" to cleanSym,
                "side" to side,
                "type" to "MARKET",
                "quantity" to qtyStr
            ),
            apiKey = apiKey,
            apiSecret = apiSecret,
            signed = true
        )
        if (code !in 200..299) {
            return OrderResult(false, parseError(body, code))
        }
        val orderObj = JSONObject(body)
        val orderId = orderObj.optString("orderId")

        // Attach Stop-Loss & Take-Profit orders (closePosition=true)
        var bracketNote = ""
        if (slPrice != null && slPrice > 0.0) {
            val slStr = "%.${pricePrec}f".format(java.util.Locale.US, slPrice)
            val (slCode, slBody) = request(
                baseUrl = mode.baseUrl,
                path = "/fapi/v1/order",
                method = "POST",
                params = linkedMapOf(
                    "symbol" to cleanSym,
                    "side" to closeSide,
                    "type" to "STOP_MARKET",
                    "stopPrice" to slStr,
                    "closePosition" to "true"
                ),
                apiKey = apiKey,
                apiSecret = apiSecret,
                signed = true
            )
            bracketNote += if (slCode in 200..299) " · SL@$slStr" else " · SL err(${parseError(slBody, slCode)})"
        }

        if (tpPrice != null && tpPrice > 0.0) {
            val tpStr = "%.${pricePrec}f".format(java.util.Locale.US, tpPrice)
            val (tpCode, tpBody) = request(
                baseUrl = mode.baseUrl,
                path = "/fapi/v1/order",
                method = "POST",
                params = linkedMapOf(
                    "symbol" to cleanSym,
                    "side" to closeSide,
                    "type" to "TAKE_PROFIT_MARKET",
                    "stopPrice" to tpStr,
                    "closePosition" to "true"
                ),
                apiKey = apiKey,
                apiSecret = apiSecret,
                signed = true
            )
            bracketNote += if (tpCode in 200..299) " · TP@$tpStr" else " · TP err(${parseError(tpBody, tpCode)})"
        }

        return OrderResult(
            success = true,
            message = "$side $qtyStr $cleanSym @ ~$mark$bracketNote",
            orderId = orderId,
            executedPrice = mark,
            executedQty = qtyVal
        )
    }

    fun closePositionMarket(
        pos: FuturesPosition,
        apiKey: String,
        apiSecret: String,
        mode: TradingMode
    ): OrderResult {
        val side = if (pos.positionAmt > 0) "SELL" else "BUY"
        val qty = kotlin.math.abs(pos.positionAmt)
        val (code, body) = request(
            baseUrl = mode.baseUrl,
            path = "/fapi/v1/order",
            method = "POST",
            params = linkedMapOf(
                "symbol" to pos.symbol,
                "side" to side,
                "type" to "MARKET",
                "quantity" to qty.toString(),
                "reduceOnly" to "true"
            ),
            apiKey = apiKey,
            apiSecret = apiSecret,
            signed = true
        )
        if (code !in 200..299) return OrderResult(false, parseError(body, code))
        request(
            baseUrl = mode.baseUrl,
            path = "/fapi/v1/allOpenOrders",
            method = "DELETE",
            params = linkedMapOf("symbol" to pos.symbol),
            apiKey = apiKey,
            apiSecret = apiSecret,
            signed = true
        )
        return OrderResult(true, "Closed ${pos.symbol} (${pos.unrealizedPnl} USDT)")
    }

    private fun parseError(body: String, code: Int): String {
        return try {
            val msg = JSONObject(body).optString("msg")
            if (msg.isNotBlank()) "[$code] $msg" else "HTTP $code"
        } catch (_: Exception) {
            "HTTP $code"
        }
    }
}
