<div align="center">
  <img src="https://github.com/aydinAGF/Proxy-Scanner/blob/main/Screenshot.jpg?raw=true" alt="App UI" width="200" />
</div>

# Proxy Scanner

A lightweight Android app (Kotlin + Jetpack Compose) to discover, test latency, and launch **MTProto**, **SOCKS5**, and **HTTP** proxies for Telegram.

## Download & iPhone Web App (PWA)

- **Android:** Get the latest signed APK from [GitHub Releases](https://github.com/aydinAGF/Proxy-Scanner/releases).
- **iPhone / Any Browser (PWA):** Open **[https://aydinagf.github.io/Proxy-Scanner/](https://aydinagf.github.io/Proxy-Scanner/)** in Safari and tap **Share → Add to Home Screen** (no App Store required).
  - Pre-loaded with [`SoliSpirit/mtproto/verified.txt`](https://github.com/SoliSpirit/mtproto/blob/master/verified.txt), refreshed with remote GitHub Actions checks every 30 minutes.
  - Supports clipboard paste, local `.txt` import, custom URLs, and 1-tap `tg://` launch in Telegram.

## What It Does

- **Built-in Source:** Pre-loaded with **SoliSpirit Default** (`https://raw.githubusercontent.com/SoliSpirit/mtproto/master/all_proxies.txt`) so working proxies appear immediately on launch.
- **Flexible Sources:** Add custom HTTP/HTTPS proxy list URLs, import local `.txt` files, or scan directly from your clipboard.
- **Smart Parsing:** Supports `tg://proxy`, `t.me/proxy`, `tg://socks`, `t.me/socks`, `socks5://`, `http(s)://`, and bare `host:port` formats (including URL-encoded secrets and credentials).
- **Real-Time Latency Testing:** Tap a single proxy to ping it or run **Check All** (up to 24 concurrent checks) with protocol-aware probes:
  - **MTProto:** 64-byte Obfuscated2 handshake check
  - **SOCKS5:** SOCKS5 greeting handshake check
  - **HTTP:** TCP connect latency check
- **Auto-Sorted Results:** Displays valid count, average latency, and sorts reachable proxies by lowest ping first.
- **One-Tap Telegram Launch:** Copy any proxy link or open MTProto/SOCKS5 proxies directly in Telegram.

## Build from Source

Requires JDK 17+ and Android SDK (`compileSdk 36`, `minSdk 24`).

```bash
# Debug APK
./gradlew assembleDebug

# Signed Release APK (never commit your .jks keystore)
KEYSTORE_PATH=my-upload-key.jks STORE_PASSWORD=... KEY_PASSWORD=... ./gradlew assembleRelease
```

Releases are built and signed automatically via GitHub Actions on `v*` tags (or manual workflow dispatch) using repository secrets `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD`.
