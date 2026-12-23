# Dependencies & License Report

## Native Networking Components (Embedded Source)

| Component | Version | License | Purpose |
| --- | --- | --- | --- |
| `heiher/hev-socks5-tunnel` | `2.21.0` | MIT | TUN-to-SOCKS5 userspace tunnel engine |
| `lwIP` (submodule) | pinned by v2.21.0 | BSD-3-Clause | Userspace TCP/IP stack (IPv4/IPv6/TCP/UDP) |
| `libyaml` (submodule) | `0.2.5` | MIT | YAML tunnel configuration parsing |
| `hev-task-system` (submodule) | pinned by v2.21.0 | MIT | Lightweight coroutine/task scheduler |
| `hev-socks5-core` (submodule) | pinned by v2.21.0 | MIT | SOCKS5 protocol core |

## Android / JVM Dependencies

| Dependency | Version | License | Purpose |
| --- | --- | --- | --- |
| AndroidX Core KTX | `1.17.0` | Apache-2.0 | Android compatibility utilities |
| AndroidX Lifecycle / Runtime / ViewModel | `2.9.4` | Apache-2.0 | Lifecycle-aware Compose state |
| AndroidX Activity Compose | `1.11.0` | Apache-2.0 | Edge-to-edge & VPN consent launcher |
| Jetpack Compose BOM | `2025.12.01` | Apache-2.0 | Material 3 UI toolkit |
| Navigation Compose | `2.9.6` | Apache-2.0 | Multi-screen navigation |
| Room Runtime / KTX / Compiler | `2.8.4` | Apache-2.0 | Local SQLite database (filter metadata, custom rules, aggregate stats) |
| DataStore Preferences | `1.1.7` | Apache-2.0 | Typed local preferences |
| WorkManager Runtime KTX | `2.11.0` | Apache-2.0 | Optional 24-hour filter list updates |
| Kotlinx Coroutines Android | `1.10.2` | Apache-2.0 | Asynchronous I/O & packet handling |
| OkHttp | `4.12.0` | Apache-2.0 | RFC 8484 DoH & HTTPS filter downloads |
| JUnit (test only) | `4.13.2` | EPL-1.0 | Unit testing |
| AndroidX Test JUnit / Espresso (androidTest only) | `1.2.1` / `3.6.1` | Apache-2.0 | Instrumentation testing |

## Default / Optional Filter Lists (Downloaded at Runtime by User)

| List | Official Source | License | Default |
| --- | --- | --- | --- |
| AdGuard DNS Filter | `https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt` | GPL-3.0 | Enabled |
| HaGeZi Multi LIGHT | `https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/light.txt` | GPL-3.0 | Enabled |
| HaGeZi Multi PRO | `https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/pro.txt` | GPL-3.0 | Optional |
| HaGeZi Threat Intelligence Feeds | `https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/tif.txt` | GPL-3.0 | Optional |
| StevenBlack Unified Hosts | `https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts` | MIT | Optional |
| HaGeZi Native Tracker Lists (optional, OEM-specific) | `https://github.com/hagezi/dns-blocklists` | GPL-3.0 | Optional / auto by OEM |
| HaGeZi Pop-Up Ads / Pro++ / DoH Bypass | `https://github.com/hagezi/dns-blocklists` | GPL-3.0 | Optional |

## Explicitly Excluded

- No Google Play Services / Firebase Analytics / Crashlytics
- No advertising SDKs
- No paid APIs, cloud SDKs, or LLM/AI SDKs
- No telemetry or remote logging libraries
