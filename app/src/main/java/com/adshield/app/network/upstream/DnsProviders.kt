package com.adshield.app.network.upstream

import java.net.URI

enum class DnsProtocol(val label: String) {
    DOH("DNS-over-HTTPS (DoH)"),
    DOT("DNS-over-TLS (DoT)"),
    UDP("Standard UDP (Unencrypted)")
}

data class DnsProviderConfig(
    val id: String,
    val name: String,
    val description: String,
    val dohUrl: String,
    val dotHostname: String,
    val ipv4Addresses: List<String>,
    val ipv6Addresses: List<String>,
    val privacyNote: String,
    val filtersOnServer: Boolean = false
)

object DnsProviders {
    const val CUSTOM_PROVIDER_ID = "custom_doh"

    val QUAD9 = DnsProviderConfig(
        id = "quad9",
        name = "Quad9",
        description = "Focuses on safety by blocking harmful sites and fake links",
        dohUrl = "https://dns.quad9.net/dns-query",
        dotHostname = "dns.quad9.net",
        ipv4Addresses = listOf("9.9.9.9", "149.112.112.112"),
        ipv6Addresses = listOf("2620:fe::fe", "2620:fe::9"),
        privacyNote = "Swiss nonprofit; does not log IP addresses for general resolution.",
        filtersOnServer = true
    )

    val CLOUDFLARE = DnsProviderConfig(
        id = "cloudflare",
        name = "Cloudflare",
        description = "Very fast everyday lookup (NERA handles ad blocking)",
        dohUrl = "https://cloudflare-dns.com/dns-query",
        dotHostname = "one.one.one.one",
        ipv4Addresses = listOf("1.1.1.1", "1.0.0.1"),
        ipv6Addresses = listOf("2606:4700:4700::1111", "2606:4700:4700::1001"),
        privacyNote = "Fast anycast DNS; commits to deleting transient logs within 24 hours.",
        filtersOnServer = false
    )

    val CLOUDFLARE_SECURITY = DnsProviderConfig(
        id = "cloudflare_security",
        name = "Cloudflare Security",
        description = "Blocks harmful and fake websites on top of NERA",
        dohUrl = "https://security.cloudflare-dns.com/dns-query",
        dotHostname = "security.cloudflare-dns.com",
        ipv4Addresses = listOf("1.1.1.2", "1.0.0.2"),
        ipv6Addresses = listOf("2606:4700:4700::1112", "2606:4700:4700::1002"),
        privacyNote = "Same privacy policy as Cloudflare 1.1.1.1 with malware filtering.",
        filtersOnServer = true
    )

    val ADGUARD_UNFILTERED = DnsProviderConfig(
        id = "adguard_unfiltered",
        name = "AdGuard Unfiltered",
        description = "Fast and private with no extra server blocking",
        dohUrl = "https://unfiltered.adguard-dns.com/dns-query",
        dotHostname = "unfiltered.adguard-dns.com",
        ipv4Addresses = listOf("94.140.14.140", "94.140.14.141"),
        ipv6Addresses = listOf("2a10:50c0::1:ff", "2a10:50c0::2:ff"),
        privacyNote = "No server-side filtering; useful if you want strict local-only control.",
        filtersOnServer = false
    )

    val ADGUARD_DEFAULT = DnsProviderConfig(
        id = "adguard_default",
        name = "AdGuard DNS",
        description = "Extra ad, tracker, and harmful-site protection",
        dohUrl = "https://dns.adguard-dns.com/dns-query",
        dotHostname = "dns.adguard-dns.com",
        ipv4Addresses = listOf("94.140.14.14", "94.140.15.15"),
        ipv6Addresses = listOf("2a10:50c0::ad1:ff", "2a10:50c0::ad2:ff"),
        privacyNote = "No activity logging by default; blocks ads/trackers upstream as well.",
        filtersOnServer = true
    )

    val ADGUARD_FAMILY = DnsProviderConfig(
        id = "adguard_family",
        name = "AdGuard Family",
        description = "Blocks ads, trackers, and adult content with SafeSearch",
        dohUrl = "https://family.adguard-dns.com/dns-query",
        dotHostname = "family.adguard-dns.com",
        ipv4Addresses = listOf("94.140.14.15", "94.140.15.16"),
        ipv6Addresses = listOf("2a10:50c0::bad1:ff", "2a10:50c0::bad2:ff"),
        privacyNote = "Blocks explicit content and enforces SafeSearch at the resolver.",
        filtersOnServer = true
    )

    val ALL: List<DnsProviderConfig> = listOf(
        QUAD9,
        CLOUDFLARE,
        CLOUDFLARE_SECURITY,
        ADGUARD_UNFILTERED,
        ADGUARD_DEFAULT,
        ADGUARD_FAMILY
    )

    fun byId(id: String, customDohUrl: String = ""): DnsProviderConfig {
        if (id == CUSTOM_PROVIDER_ID && isValidCustomDohUrl(customDohUrl)) {
            val host = runCatching { URI(customDohUrl).host }.getOrNull().orEmpty()
            return DnsProviderConfig(
                id = CUSTOM_PROVIDER_ID,
                name = "Custom DoH",
                description = host.ifBlank { "User-configured HTTPS resolver" },
                dohUrl = customDohUrl.trim(),
                dotHostname = host,
                ipv4Addresses = emptyList(),
                ipv6Addresses = emptyList(),
                privacyNote = "Custom resolver configured by you. Queries are sent directly to this URL.",
                filtersOnServer = false
            )
        }
        return ALL.firstOrNull { it.id == id } ?: ADGUARD_DEFAULT
    }

    /**
     * Validates a custom DNS-over-HTTPS URL strictly:
     * - HTTPS scheme only (never HTTP)
     * - Non-empty host
     * - No embedded userinfo (user:pass@host)
     * - Not pointing to localhost or loopback
     */
    fun isValidCustomDohUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed.length > 512) return false
        return try {
            val uri = URI(trimmed)
            if (uri.scheme?.lowercase() != "https") return false
            val host = uri.host?.lowercase() ?: return false
            if (host.isBlank() || host == "localhost" || host.startsWith("127.") || host == "::1") {
                return false
            }
            if (!uri.userInfo.isNullOrEmpty()) return false
            true
        } catch (_: Exception) {
            false
        }
    }
}
