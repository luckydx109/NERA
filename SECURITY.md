# Security Policy

## Reporting a Vulnerability

If you find a security or privacy issue in NERA (for example, loopback SOCKS5 handling, DNS parsing, filter validation, or Keystore storage), please **do not** post exploit details publicly.

Instead, open a **private Security Advisory** under this repository's **Security → Advisories** tab, or report minimal details in an issue requesting a private channel.

## Security Design Summary
- Local loopback SOCKS5 server binds strictly to `127.0.0.1` and enforces fresh per-session random RFC 1929 credentials.
- No HTTPS MITM interception, no user CA certificates, and no root access.
- Android Keystore AES-256-GCM encryption for custom DoH URLs.
- Cloud backup and device-to-device transfer disabled (`allowBackup="false"`).
- Default **Fail Open** mode avoids silently breaking connectivity.
