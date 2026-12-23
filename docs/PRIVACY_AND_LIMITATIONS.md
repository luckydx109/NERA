# Privacy Architecture & Technical Limitations

## What Stays on the Device

- All DNS inspection and domain filtering rules run locally on the Android device.
- Custom rules, filter lists, and preferences are stored strictly inside app-private storage.
- Cloud backup and device-to-device transfer are explicitly disabled (`allowBackup="false"`, `data_extraction_rules.xml`).
- Sensitive local configuration (such as custom DoH URLs) is encrypted with an AES-256-GCM key stored in the Android Keystore.
- Only aggregate daily statistics (`adsBlocked`, `trackersBlocked`, `malwareBlocked`, `customBlocked`, `allowedRequests`, `cacheHits`, `upstreamErrors`) are persisted. Individual DNS queries and browsing histories are **never** stored.

## What Leaves the Device

1. **Upstream DNS Queries**: To resolve non-blocked domain names to IP addresses, DNS queries necessarily leave the device and reach the upstream DNS resolver selected by the user (e.g., Quad9, Cloudflare, AdGuard DNS, or a user-configured custom DoH URL). NERA defaults to encrypted DNS-over-HTTPS (DoH) with AdGuard DNS as the default resolver.
2. **Filter List Updates**: When the user updates lists (or enables 24-hour scheduled updates), AdShield connects directly over HTTPS to the official public filter repositories. No device identifiers, account tokens, or browsing data are sent.
3. **Normal Application Traffic**: Forwarded directly to the destination server using Android's underlying network stack. No traffic passes through any AdShield-operated backend server.

## Permissions Justification

| Permission | Purpose |
| --- | --- |
| `INTERNET` | Upstream DNS resolution and HTTPS filter list downloads |
| `ACCESS_NETWORK_STATE` | Detecting Wi-Fi ↔ cellular transitions |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | User-initiated local VPN protection service |
| `POST_NOTIFICATIONS` | Ongoing VPN status notification with Pause/Stop actions (Android 13+) |
| `RECEIVE_BOOT_COMPLETED` | Opt-in auto-start after device reboot (disabled by default) |
| `<queries>` (launcher intent) | Listing user-launchable apps for per-app VPN controls without `QUERY_ALL_PACKAGES` |

## Honest Technical Limitations

AdShield deliberately does **not** perform HTTPS man-in-the-middle interception or modify installed applications. Consequently, the following limitations apply:

- **First-party ads**: Ads served from the exact same domain as app/site content cannot be blocked solely by DNS filtering without breaking the content itself.
- **In-stream video & audio ads**: Ads served from the same media domains as primary video/audio content cannot be removed by DNS filtering alone.
- **In-feed sponsored posts**: Sponsored entries embedded directly within first-party API feeds of social apps cannot be isolated at the domain level.
- **DoH / DoT / DoQ / ECH / QUIC bypass**: Apps or browsers that implement their own encrypted DNS resolver bypass port 53 interception. Enabling *Block DoT bypass (port 853)* helps force fallback for DoT, though Android Private DNS in Strict mode requires user adjustment.
- **Hardcoded DNS in DNS-Route Mode**: Full-Device Tunnel mode intercepts hardcoded port 53 DNS (e.g., `8.8.8.8`); Lightweight DNS-Route mode only intercepts the virtual VPN DNS addresses.
- **Certificate-pinned apps**: AdShield does not bypass certificate pinning or inspect TLS payloads.
- **Android battery & process management**: Aggressive vendor OEM battery savers may terminate foreground services despite ongoing notifications.

## Ad Skipper and Ad-free Web

- **Ad Skipper is off by default.** The optional video helper uses an Accessibility Service scoped strictly to supported video streaming player packages declared in `res/xml/ad_skipper_service.xml`. The optional music helper uses Notification access solely to read active media-session state for muting during ads and does not process general notifications.
- Neither helper stores or transmits anything. They skip or mute; they do not remove the advert from the stream. While muting, the phone's whole media volume is muted and then restored.
- **Ad-free Web** is a WebView with NERA's rule list applied to each request. It is excluded from the VPN along with the rest of NERA, so it relies on its own filter. It has no downloads and opens no other apps.
- App store policies may restrict ad blocking or this use of the Accessibility Service, so this build is meant for direct installation rather than store distribution.
- **Trademark note:** Any third-party names or package IDs referenced strictly for interoperability belong to their respective owners. NERA is not affiliated with or endorsed by any third-party platform or manufacturer.

