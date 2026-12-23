# NERA Test & Build Report

Date: 2026-12-23  
Environment: Windows / JDK 17.0.21.1 / Gradle 8.14.3 / AGP 8.13.2 / Android SDK 36 / NDK 28.2.13676358 / CMake 3.22.1  
Connected Android Devices / Emulators: None in the build environment.

## 1. Unit Tests (`.\gradlew.bat testDebugUnitTest`)

Result: **28 passed, 0 failed, 0 errors, 0 skipped**

| Test Suite | Tests | Failures | Errors |
| --- | --- | --- | --- |
| `com.adshield.app.AdRulesTest` | 3 | 0 | 0 |
| `com.adshield.app.BrowserRulesTest` | 3 | 0 | 0 |
| `com.adshield.app.DnsPacketAndCacheTest` | 4 | 0 | 0 |
| `com.adshield.app.FilterMatcherTest` | 4 | 0 | 0 |
| `com.adshield.app.FilterRuleParserTest` | 4 | 0 | 0 |
| `com.adshield.app.LocalSocks5ServerTest` | 1 | 0 | 0 |
| `com.adshield.app.PacketBuilderAndValidatorTest` | 3 | 0 | 0 |
| `com.adshield.app.StarterRulesSafetyTest` | 1 | 0 | 0 |
| `com.adshield.app.StatsAccuracyTest` | 5 | 0 | 0 |

## 2. Build & Binary Verification

| Check | Status |
| --- | --- |
| Native CMake/NDK build of `libhev-socks5-tunnel.so` (`arm64-v8a`, `armeabi-v7a`, `x86_64`) | PASSED |
| `assembleDebug` (`app-debug.apk`, 22,899,832 bytes) | PASSED |
| `assembleRelease` with R8 minification & resource shrinking + signing (`NERA-liquid-v1.0.0-release-signed.apk`, 3,286,352 bytes) | PASSED |
| `lintVitalRelease` | PASSED |
| `zipalign -c -P 16 4` (16 KB page alignment) | PASSED |
| `llvm-readelf` ELF `LOAD` alignment (`0x4000` / 16 KB across all 3 ABIs) | PASSED |
| `apksigner verify --verbose --print-certs` (APK Signature Scheme v2 & v3, RSA 2048) | PASSED |
| Contains `libhev-socks5-tunnel.so` (3 ABIs) & `assets/starter_rules.txt` (5,802 bytes) | PASSED |

## 3. Not Executed Automatically (Requires Physical Device / Emulator)

- `connectedDebugAndroidTest`
- End-to-end runtime verification of VPN consent dialog, live Wi-Fi ↔ cellular handover, online filter updates, and optional helper services on physical hardware.
