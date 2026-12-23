# Contributing to NERA

Thank you for helping make NERA better.

## Ways to Contribute
- **Report bugs:** Open an issue with your Android version, phone model, steps to reproduce, and screenshots (please blur or crop personal info).
- **Suggest improvements:** Share ideas for filtering accuracy, UI polish, battery life, or accessibility.
- **Submit pull requests:** Keep changes focused, preserve privacy-first defaults (no analytics, no telemetry, no cloud backend), and make sure unit tests pass.

## Before Opening a Pull Request
```powershell
# Run JVM unit tests
.\gradlew.bat testDebugUnitTest

# Build debug APK
.\gradlew.bat assembleDebug
```

## Guidelines
- Never commit keystores (`*.jks`, `*.keystore`), passwords, or `local.properties`.
- Keep all optional helpers (such as Accessibility or Notification access features) **opt-in and off by default**.
- Respect third-party licenses and trademarks.
- Be honest about technical limitations — DNS-level filtering cannot block every first-party ad.
