# CryptoGrid Browser (Android)

A native multi-window Android web browser built for **crypto traders** who need live charts, exchanges, DEX trackers, and order-flow data **side by side on one screen**.

Unlike regular web apps that are blocked by `X-Frame-Options`, CryptoGrid Browser uses **4 persistent native Android WebViews**, so you can load **real sites with live WebSocket data and persistent logins** (TradingView, Binance, Bybit, OKX, DexScreener, CoinGlass, CoinGecko, Hyperliquid, etc.).

## Features

- **5 Multi-Window Layouts (instant switch, zero reloads)**
  - `1 Full` — single full-screen browser
  - `2 Split (Top / Bottom)` — ideal for portrait trading
  - `2 Split (Side / Side)` — ideal for landscape & tablets
  - `3 Split` — 1 large top pane + 2 bottom panes
  - `4 Grid (2×2)` — watch 4 live screens simultaneously
- **Resizable Dividers**
  - Drag any divider bar smoothly to resize panes
  - Drag the center dot in `2×2` mode to resize both axes at once
  - **Double-tap** any divider to reset to `50/50`
- **Per-Window Controls**
  - Window badge (`W1`–`W4`) with green active border
  - URL / search bar, Back, Forward, Reload/Stop
  - **Desktop / Mobile mode** toggle per window
  - **Maximize / Restore** any window temporarily without reloading the others
  - Quick crypto site launcher + custom bookmark manager
- **Built-in Ad & Tracker Blocker**
  - Blocks major ad, popup, crypto ad-network (Coinzilla, Cointraffic, A-Ads, PopAds, etc.), and tracker domains
  - Live blocked-request badge on the shield icon
  - Allowlists major exchanges, TradingView, and Cloudflare assets so live charts & WebSockets keep working smoothly
  - One-tap ON/OFF toggle + lightweight cosmetic banner hiding
- **Dark Trading Theme & Focus Mode**
  - Deep OLED dark UI (`#0B0E14`) with emerald accent (`#00E5A0`)
  - Algorithmic darkening enabled inside WebViews
  - **Zen / Focus Mode** hides toolbars for maximum chart space (tap `Controls` pill to restore)
  - **Keep Screen On** toggle in menu (enabled by default)
  - Remembers all 4 URLs, layout mode, divider sizes, desktop mode, and cookies across restarts
  - Orientation-safe (rotating phone does **not** reload charts or drop WebSockets)

## Default Windows on First Launch

- **W1**: TradingView (`BTCUSDT`)
- **W2**: DexScreener
- **W3**: CoinGlass
- **W4**: Binance Spot (`BTC/USDT`)

## How to Build & Download the APK (No Heavy SDK Needed on Phone)

This project includes a ready-to-run GitHub Actions workflow: [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml).

1. Create a new repository on [GitHub](https://github.com/new) (public or private).
2. Push this `CryptoGridBrowser` folder to the `main` branch:
   ```bash
   cd CryptoGridBrowser
   git init
   git add .
   git commit -m "Initial commit: CryptoGrid Browser"
   git branch -M main
   git remote add origin https://github.com/<YOUR_USERNAME>/<YOUR_REPO>.git
   git push -u origin main
   ```
3. Open your repository on GitHub → go to the **Actions** tab.
4. Click the **Build Android APK** workflow run and wait ~2–4 minutes.
5. Under **Artifacts**, download **`CryptoGridBrowser-debug-apk`**, unzip it, and install `CryptoGridBrowser-debug.apk` on your Android phone (allow *Install unknown apps* if prompted).

> You can also re-run the build anytime via **Actions → Build Android APK → Run workflow**.

## Building Locally (Optional, Android Studio / Gradle)

- Open `CryptoGridBrowser/` in Android Studio (JDK 17, Android SDK 34).
- Or run `gradle assembleDebug` — APK output is at `app/build/outputs/apk/debug/app-debug.apk`.

## Project Structure

```
CryptoGridBrowser/
├── .github/workflows/build-apk.yml   # Automated cloud APK build
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
└── app/
    ├── build.gradle.kts
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/cryptogrid/browser/
        │   ├── MainActivity.kt           # Toolbar, menus, bookmarks, lifecycle
        │   ├── MultiWindowContainer.kt   # Resizable 1/2/3/4 pane layout engine
        │   ├── BrowserPaneView.kt        # Persistent WebView + compact chrome
        │   ├── AdBlocker.kt              # Domain/path blocker + safe allowlist
        │   ├── PreferencesManager.kt     # Persistent state & custom bookmarks
        │   ├── CryptoSitePresets.kt      # Pre-configured trading sites
        │   └── LayoutMode.kt             # Layout enum
        └── res/                          # Dark trading layouts, drawables & theme
```

## Notes

- Minimum Android version: **Android 8.0 (API 26)**, Target: **Android 14 (API 34)**.
- Running 4 heavy chart tabs simultaneously uses more RAM than a single tab. On lower-RAM phones, use `2 Split` or `3 Split` for smoothest performance.
