package com.cryptogrid.browser

data class CryptoSite(
    val name: String,
    val url: String,
    val category: String,
    val preferDesktop: Boolean = false
)

object CryptoSitePresets {
    val defaultPaneUrls = listOf(
        "https://www.tradingview.com/chart/?symbol=BINANCE:BTCUSDT",
        "https://dexscreener.com/",
        "https://www.coinglass.com/",
        "https://www.binance.com/en/trade/BTC_USDT"
    )

    val builtInSites = listOf(
        CryptoSite("TradingView BTC", "https://www.tradingview.com/chart/?symbol=BINANCE:BTCUSDT", "Charts", false),
        CryptoSite("TradingView ETH", "https://www.tradingview.com/chart/?symbol=BINANCE:ETHUSDT", "Charts", false),
        CryptoSite("TradingView SOL", "https://www.tradingview.com/chart/?symbol=BINANCE:SOLUSDT", "Charts", false),
        CryptoSite("DexScreener", "https://dexscreener.com/", "DEX", false),
        CryptoSite("Birdeye", "https://birdeye.so/", "DEX", false),
        CryptoSite("GMGN", "https://gmgn.ai/", "DEX", false),
        CryptoSite("CoinGlass", "https://www.coinglass.com/", "Futures & Data", false),
        CryptoSite("CoinGlass Liquidations", "https://www.coinglass.com/LiquidationData", "Futures & Data", false),
        CryptoSite("Binance Spot", "https://www.binance.com/en/trade/BTC_USDT", "Exchanges", false),
        CryptoSite("Binance Futures", "https://www.binance.com/en/futures/BTCUSDT", "Exchanges", true),
        CryptoSite("Bybit Trade", "https://www.bybit.com/trade/usdt/BTCUSDT", "Exchanges", true),
        CryptoSite("OKX Trade", "https://www.okx.com/trade-spot/btc-usdt", "Exchanges", false),
        CryptoSite("Coinbase Advanced", "https://www.coinbase.com/advanced-trade", "Exchanges", false),
        CryptoSite("Hyperliquid", "https://app.hyperliquid.xyz/trade", "DEX Perps", true),
        CryptoSite("CoinGecko", "https://www.coingecko.com/", "Markets", false),
        CryptoSite("CoinMarketCap", "https://coinmarketcap.com/", "Markets", false),
        CryptoSite("CryptoPanic News", "https://cryptopanic.com/", "News", false),
        CryptoSite("DefiLlama", "https://defillama.com/", "DeFi", false)
    )
}
