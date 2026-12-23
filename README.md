<p align="center">
  <img src="docs/assets/nera-logo.png" width="112" height="112" alt="NERA logo" />
</p>

<h1 align="center">NERA</h1>

<p align="center">
  Free, open-source, privacy-first system-wide ad &amp; tracker blocker for Android.<br />
  No accounts. No subscriptions. No analytics. No root required.
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache--2.0-blue.svg" alt="License: Apache 2.0" /></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B%20(API%2026--36)-3DDC84?logo=android&logoColor=white" alt="Android 8.0+" />
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin and Jetpack Compose" />
  <a href="https://github.com/luckydx109/NERA/releases"><img src="https://img.shields.io/badge/Download-APK%20v1.0.0-E0568F?style=flat" alt="Download APK" /></a>
</p>

---

## Download APK

<p align="center">
  <a href="https://github.com/luckydx109/NERA/releases/latest/download/NERA.apk">
    <img src="https://img.shields.io/badge/%E2%AC%87%EF%B8%8F%20Download%20NERA%20v1.0.0%20APK-3.1%20MB%20(Signed)-E0568F?style=for-the-badge" alt="Download NERA v1.0.0 APK" />
  </a>
</p>

- **Direct file:** [`NERA.apk`](https://github.com/luckydx109/NERA/releases/latest/download/NERA.apk) (`3.13 MB`, universal ABIs: `arm64-v8a`, `armeabi-v7a`, `x86_64`, 16 KB page-aligned)
- **All releases:** [GitHub Releases](https://github.com/luckydx109/NERA/releases)
- **SHA-256:** `5FF0E22BDB26A6D0C9A70E9C708D6BDC9072B447CAF05C9580767AB467CA0ECD`

### Quick Install
1. Download the APK above on your Android phone (Android 8.0 or newer).
2. Tap the downloaded file and allow **Install unknown apps** if prompted.
3. Open **NERA**, tap the power button, and approve the local VPN prompt.

> **Optional Ad Skipper (Android 13+):** For apps installed from an APK file, Android disables Accessibility and Notification access toggles by default. To enable those optional helpers: open **App info → NERA → ⋮ menu → Allow restricted settings**, then turn the switch on.

---

## Preview

<p align="center">
  <img src="docs/assets/nera-ui-preview.png" alt="NERA UI preview — Home, Stats, Settings (Light and Dark themes)" width="100%" />
</p>

<p align="center">
  <sub>Design render preview from the app code (Light &amp; Dark themes).</sub>
</p>

---

## Features

| Feature | What it does |
| --- | --- |
| **System-Wide Local Filtering** | Runs entirely on-device via Android `VpnService` — no external proxy or cloud server. |
| **Two VPN Modes** | **Standard (Full-Device Tunnel)** via [`heiher/hev-socks5-tunnel`](https://github.com/heiher/hev-socks5-tunnel) (MIT) intercepts hardcoded port 53 DNS, and **Battery Saver (DNS-Route Mode)** routes only DNS packets. |
| **Encrypted DNS** | DNS-over-HTTPS (DoH), DNS-over-TLS (DoT), and optional UDP across AdGuard DNS, Quad9, Cloudflare, or your own custom HTTPS DoH URL. |
| **Shield Presets & Rules** | Switch between **Light / Strong / Max** right on the Home screen. Supports hosts format, Adblock rules (`\|\|domain^`, `@@\|\|domain^`, `$important`), wildcards, CNAME uncloaking, and custom allow/block rules. |
| **Offline Starter Rules** | Includes built-in baseline rules so basic blocking works from first launch, plus optional 24-hour background blocklist updates. |
| **Per-App Controls** | Protect all apps, exclude selected apps (e.g., banking), or protect only chosen apps. |
| **Aggregate-Only Stats** | Today & 7-day blocked/checked charts with zero browsing history or domain logs stored. |
| **Ad-free Web** | Lightweight built-in WebView browser with request-level rule blocking and page-level ad cleanup. |
| **Optional Ad Skipper** | Off by default. Opt-in helper for skipping/muting ads in supported video and music streaming apps. |
| **Liquid Glass UI** | Material 3 with Light, Dark, and System themes and AGSL refraction shaders on Android 13+ (with smooth gradient fallback on Android 12 and older). |

---

## Privacy First

- **Zero cloud backend** — filtering runs locally on your phone.
- **Zero telemetry / analytics / accounts / ads inside NERA.**
- **Zero HTTPS MITM interception** — never installs user CA certificates or decrypts TLS traffic.
- **No browsing history stored** — only daily aggregate counts are saved locally.
- **Cloud backup disabled** (`allowBackup="false"`), custom DoH links encrypted with Android Keystore AES-256-GCM.
- **Fail Open by default** so resolver issues do not silently break internet access.

See [docs/PRIVACY_AND_LIMITATIONS.md](docs/PRIVACY_AND_LIMITATIONS.md) for the full breakdown and permission justifications.

---

## Honest Limitations

No rootless, non-MITM Android VPN blocker can stop 100% of ads. In particular:
- **First-party ads** served from the same domains as content (such as in-stream video/audio ads and sponsored social feed posts) cannot be separated safely at DNS level.
- **Encrypted DNS bypass** (apps or browsers using their own private/secure DNS) can bypass port 53 interception until adjusted in browser or Android Private DNS settings.
- **Optional helper features** (`Ad Skipper` and `Ad-free Web` media handling) are best-effort and depend on third-party app/page layouts.
- **OEM battery savers** may stop background services unless NERA is allowed unrestricted battery usage.

---

## Build from Source

**Requirements:**
- JDK 17
- Android SDK (API 36, Build-Tools 36.0.0)
- Android NDK `28.2.13676358` & CMake `3.22.1`

```powershell
# Run unit tests
.\gradlew.bat testDebugUnitTest

# Build debug APK
.\gradlew.bat assembleDebug

# Build unsigned release APK (sign with your own keystore before distributing)
.\gradlew.bat assembleRelease
```

---

## Documentation

- [Architecture](docs/ARCHITECTURE.md)
- [Privacy & Limitations](docs/PRIVACY_AND_LIMITATIONS.md)
- [Dependencies & Licenses](docs/DEPENDENCIES_AND_LICENSES.md)
- [Test Report](docs/TEST_REPORT.md)
- [Contributing](CONTRIBUTING.md)
- [Security Policy](SECURITY.md)

---

## License & Third-Party Credits

NERA is released under the **[Apache License 2.0](LICENSE)** (free and open source).

Embedded networking libraries keep their original permissive licenses — see **[NOTICE](NOTICE)** for full attributions:
- [`heiher/hev-socks5-tunnel`](https://github.com/heiher/hev-socks5-tunnel) v2.21.0, `hev-socks5-core`, `hev-task-system`, `libyaml` (**MIT**)
- `lwIP` (**BSD-3-Clause**)
- AndroidX / Jetpack Compose / Room / DataStore / WorkManager / OkHttp (**Apache-2.0**)
- Public filter lists (downloaded directly by the user at runtime, not bundled): AdGuard DNS Filter (**GPL-3.0**), HaGeZi DNS Blocklists (**GPL-3.0**), StevenBlack Hosts (**MIT**).

---

## Trademark & Non-Affiliation Disclaimer

NERA is an independent, community open-source project and is **not affiliated with, endorsed by, sponsored by, or connected to** any third-party video/music streaming service, social network, web browser, cloud provider, or device manufacturer. Any product names, service names, or package identifiers referenced in source code strictly for technical interoperability remain the property of their respective trademark owners.

This project is intended solely for personal privacy, network filtering, and educational use. Users are responsible for complying with applicable laws and third-party terms of service in their jurisdiction.
