# AdShield Architecture

## High-Level Data Flow

```text
Android Apps (IPv4/IPv6, TCP/UDP)
        │
        ▼
Android VpnService TUN Interface (AdShieldVpnService)
        │
        ├── Full-Device Tunnel Mode (Default)
        │     │
        │     ▼
        │   libhev-socks5-tunnel.so (MIT, lwIP userspace TCP/IP stack)
        │     │  (RFC 1929 random per-session auth over 127.0.0.1:<port>)
        │     ▼
        │   LocalSocks5Server (Kotlin)
        │     ├── Port 53 (UDP & TCP) ──► DnsFilterEngine
        │     ├── Port 853 (optional block) ──► Reject (forces DNS fallback)
        │     └── All other TCP/UDP ──► VpnService.protect() ──► Underlying Network
        │
        └── Lightweight DNS-Route Mode (Optional / Fallback)
              │
              ▼
            DnsOnlyPacketLoop (IPv4/IPv6 UDP port 53)
              │
              ▼
            DnsFilterEngine
              ├── 1. FilterMatcher (lock-free AtomicReference<Snapshot>, O(label))
              │      Precedence: Custom Allow > Custom Block > $important > List Allow > List Block
              ├── 2. DnsCache (bounded 4096-entry LRU with monotonic TTL expiry)
              └── 3. MultiProtocolUpstreamClient (DoH / DoT / UDP fallback)
                     (protected sockets + static bootstrap IPs to avoid loops)
```

## Module Layout

| Package | Responsibility |
| --- | --- |
| `hev.htproxy` | JNI bridge to `heiher/hev-socks5-tunnel` v2.21.0 |
| `vpn/service` | `AdShieldVpnService`, TUN builder, foreground service, lifecycle |
| `vpn/tunnel` | `LocalSocks5Server` and `DnsOnlyPacketLoop` |
| `vpn/routing` | Runtime state models (`ProtectionState`, `VpnEngineMode`, `AppRoutingMode`) |
| `vpn/lifecycle` | `BootCompletedReceiver` (opt-in only) |
| `filtering/rules` | Domain normalization, rule models, categories |
| `filtering/parser` | Streaming hosts, plain domain, Adblock, and wildcard parser |
| `filtering/matcher` | Lock-free O(label) HashMap/HashSet suffix & ReDoS-safe glob matcher |
| `filtering/dns` | Safe RFC 1035/6891 parser, response builder, TTL-aware LRU cache |
| `filtering/engine` | Filtering pipeline & Fail-Open / Fail-Closed handling |
| `network/upstream` | Built-in DoH/DoT/UDP resolver catalog & URL validator |
| `network/doh` | `MultiProtocolUpstreamClient` with static bootstrap & `protect()` |
| `network/connectivity` | `NetworkMonitor` for Wi-Fi ↔ cellular transitions |
| `database` | Room DB (`filter_lists`, `custom_rules`, `daily_stats`) + migration hook |
| `filters` | Official sources, HTTPS validator, atomic file updater |
| `security/storage` | `KeystoreCrypto` (Android Keystore AES-256-GCM) |
| `settings` | DataStore preferences repository |
| `statistics` | Aggregate-only live & persisted counters |
| `notifications` | Ongoing VPN status & update notifications |
| `workers` | WorkManager periodic filter update worker |
| `ui` | Material 3 theme, reusable components, and 9 Compose screens |

## Why `hev-socks5-tunnel`?

- **Actively maintained**: v2.21.0 released December 2026.
- **Permissive license**: MIT (with BSD-3-Clause lwIP and MIT libyaml/hev-task-system).
- **Android NDK ready**: Compiles cleanly with CMake + NDK 28 and 16 KB page alignment (`-Wl,-z,max-page-size=16384`).
- **Dual-stack & UDP**: Full IPv4, IPv6, TCP, and RFC 1928 UDP relay support with low memory overhead.
- **Security hardening**: Local SOCKS5 endpoint binds strictly to `127.0.0.1` and enforces a freshly generated cryptographically random RFC 1929 username/password per VPN session, stored in an owner-only YAML file deleted on stop.

## Thread Safety & Memory Efficiency

- `FilterMatcher` swaps immutable `Snapshot` instances via `AtomicReference`, eliminating lock contention on DNS threads.
- Filter files are streamed directly during parsing and validation rather than stored as hundreds of thousands of SQLite rows.
- Aggregate statistics accumulate in `AtomicLong` counters and flush to Room every 5 seconds.
- Socket counts in `LocalSocks5Server` are bounded by a semaphore (`512` concurrent TCP sessions) with idle timeouts.
