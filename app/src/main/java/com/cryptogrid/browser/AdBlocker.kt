package com.cryptogrid.browser

import android.net.Uri
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fast, lightweight ad/tracker/popup blocker tuned for crypto trading sites.
 * Explicitly avoids breaking exchange APIs, WebSocket streams, TradingView feeds,
 * or Cloudflare security assets.
 */
object AdBlocker {

    @Volatile
    var enabled: Boolean = true

    private val totalBlocked = AtomicInteger(0)

    fun getTotalBlocked(): Int = totalBlocked.get()

    fun resetCounter() {
        totalBlocked.set(0)
    }

    // Known ad, tracker, popup, and crypto ad-network domains
    private val blockedHosts = hashSetOf(
        // Major ad networks
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "google-analytics.com",
        "googletagmanager.com",
        "googletagservices.com",
        "adsense.google.com",
        "taboola.com",
        "outbrain.com",
        "criteo.com",
        "criteo.net",
        "adroll.com",
        "rubiconproject.com",
        "pubmatic.com",
        "openx.net",
        "casalemedia.com",
        "indexww.com",
        "adsrvr.org",
        "adnxs.com",
        "advertising.com",
        "quantserve.com",
        "scorecardresearch.com",
        "media.net",
        "amazon-adsystem.com",
        "bidswitch.net",
        "smartadserver.com",
        "yieldmo.com",
        "teads.tv",
        "mgid.com",
        "revcontent.com",
        "sharethrough.com",
        "33across.com",
        "moatads.com",
        "imrworldwide.com",
        "serving-sys.com",
        "zedo.com",

        // Crypto-specific ad & popup networks (often intrusive on charting/news sites)
        "coinzilla.com",
        "coinzilla.io",
        "cointraffic.io",
        "a-ads.com",
        "ad.a-ads.com",
        "bitmedia.io",
        "mellowads.com",
        "coinhive.com",
        "coin-hive.com",
        "cryptoloot.pro",
        "jsecoin.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "propellerclick.com",
        "onclickads.net",
        "exoclick.com",
        "juicyads.com",
        "trafficjunky.net",
        "adsterra.com",
        "highperformanceformat.com",
        "effectivegatecpm.com",
        "profitabledisplaynetwork.com",
        "hilltopads.net",
        "push.house",
        "evadav.com",

        // Trackers & behavioral analytics
        "hotjar.com",
        "mixpanel.com",
        "amplitude.com",
        "segment.io",
        "segment.com",
        "fullstory.com",
        "clarity.ms",
        "connect.facebook.net",
        "pixel.facebook.com",
        "ads-twitter.com",
        "analytics.twitter.com",
        "analytics.tiktok.com",
        "bat.bing.com",
        "mouseflow.com",
        "crazyegg.com",
        "branch.io",
        "appsflyer.com",
        "adjust.com",
        "newrelic.com",
        "nr-data.net",
        "bugsnag.com",
        "heapanalytics.com",
        "intercom.io",
        "onesignal.com",
        "braze.com"
    )

    // Domains that should never be blocked (charts, exchanges, CDNs, Cloudflare)
    private val allowlistSuffixes = arrayOf(
        "tradingview.com",
        "tradingview-widget.com",
        "binance.com",
        "binance.vision",
        "bnbstatic.com",
        "bybit.com",
        "okx.com",
        "coinbase.com",
        "coinglass.com",
        "dexscreener.com",
        "coingecko.com",
        "coinmarketcap.com",
        "hyperliquid.xyz",
        "cloudflare.com",
        "challenges.cloudflare.com",
        "gstatic.com",
        "googleapis.com"
    )

    // Suspicious path fragments (checked only on non-allowlisted hosts)
    private val blockedPathPatterns = arrayOf(
        "/pagead/",
        "/doubleclick/",
        "/adserver/",
        "/popunder",
        "/advert.js",
        "/prebid"
    )

    fun shouldBlock(uri: Uri?): Boolean {
        if (!enabled || uri == null) return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false

        val host = uri.host?.lowercase(Locale.ROOT) ?: return false

        // Never interfere with major trading / chart / security hosts
        for (allowed in allowlistSuffixes) {
            if (host == allowed || host.endsWith(".$allowed")) {
                return false
            }
        }

        // Check exact host or any parent domain against blocklist
        var domain = host
        while (true) {
            if (blockedHosts.contains(domain)) {
                return true
            }
            val dot = domain.indexOf('.')
            if (dot == -1 || dot == domain.lastIndex) break
            domain = domain.substring(dot + 1)
        }

        val path = uri.path?.lowercase(Locale.ROOT).orEmpty()
        for (pattern in blockedPathPatterns) {
            if (path.contains(pattern)) {
                return true
            }
        }

        return false
    }

    fun blockedResponse(): WebResourceResponse {
        totalBlocked.incrementAndGet()
        return WebResourceResponse(
            "text/plain",
            "utf-8",
            ByteArrayInputStream(ByteArray(0))
        )
    }

    // Lightweight CSS hiding for common third-party banner slots (safe for charts)
    const val COSMETIC_HIDE_JS: String = """
        (function() {
            if (window.__cgAdCssApplied) return;
            window.__cgAdCssApplied = true;
            var style = document.createElement('style');
            style.type = 'text/css';
            style.textContent = [
                'ins.adsbygoogle',
                'div[id^="google_ads_iframe"]',
                'iframe[src*="doubleclick.net"]',
                'iframe[src*="googlesyndication.com"]',
                'iframe[src*="coinzilla"]',
                'iframe[src*="cointraffic"]',
                'iframe[src*="a-ads.com"]',
                '.coinzilla',
                '.cointraffic',
                '.ad-banner',
                '.ad-container:not([class*="trade"]):not([class*="chart"])',
                '.sponsored-banner',
                '[data-ad-slot]'
            ].join(',') + '{ display: none !important; visibility: hidden !important; height: 0 !important; min-height: 0 !important; }';
            (document.head || document.documentElement).appendChild(style);
        })();
    """
}
