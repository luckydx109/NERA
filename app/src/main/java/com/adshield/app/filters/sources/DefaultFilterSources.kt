package com.adshield.app.filters.sources

import android.os.Build
import com.adshield.app.database.entities.FilterListEntity

object DefaultFilterSources {
    private const val HAGEZI = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock"

    val DEFAULT_LISTS: List<FilterListEntity> = listOf(
        FilterListEntity(
            id = "adguard_dns",
            name = "Core Shield",
            description = "Common ads, popups and trackers.",
            sourceUrl = "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
            category = "AD",
            license = "GPL-3.0",
            enabled = true,
            isDefault = true,
            fileName = "adguard_dns.txt"
        ),
        FilterListEntity(
            id = "hagezi_light",
            name = "Light Shield",
            description = "Gentle protection against banners and trackers.",
            sourceUrl = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/light.txt",
            category = "TRACKER",
            license = "GPL-3.0",
            enabled = false,
            isDefault = true,
            fileName = "hagezi_light.txt"
        ),
        FilterListEntity(
            id = "hagezi_pro",
            name = "Strong Shield",
            description = "Stronger blocking for browser, game and app ads.",
            sourceUrl = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/pro.txt",
            category = "AD",
            license = "GPL-3.0",
            enabled = true,
            isDefault = true,
            fileName = "hagezi_pro.txt"
        ),
        FilterListEntity(
            id = "hagezi_tif",
            name = "Scam Shield",
            description = "Phishing, malware and fake shops.",
            sourceUrl = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/tif.txt",
            category = "MALWARE",
            license = "GPL-3.0",
            enabled = false,
            isDefault = true,
            fileName = "hagezi_tif.txt"
        ),
        FilterListEntity(
            id = "stevenblack_hosts",
            name = "StevenBlack Classic List",
            description = "Popular community-maintained list for adware and unwanted sites.",
            sourceUrl = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
            category = "AD",
            license = "MIT",
            enabled = false,
            isDefault = true,
            fileName = "stevenblack_hosts.txt"
        ),
        FilterListEntity(
            id = "hagezi_native_amazon",
            name = "Amazon Tracker Blocker",
            description = "Stops background tracking from Amazon shopping and media services.",
            sourceUrl = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/adblock/native.amazon.txt",
            category = "TRACKER",
            license = "GPL-3.0",
            enabled = false,
            isDefault = true,
            fileName = "hagezi_native_amazon.txt"
        ),
        FilterListEntity(
            id = "hagezi_popup",
            name = "Popup Shield",
            description = "Pop-ups, pop-unders and forced redirects in browsers.",
            sourceUrl = "$HAGEZI/popupads.txt",
            category = "AD",
            license = "GPL-3.0",
            enabled = true,
            isDefault = true,
            fileName = "hagezi_popup.txt"
        ),
        FilterListEntity(
            id = "hagezi_pro_plus",
            name = "Max Shield",
            description = "The most thorough ad and tracker list. May break a few sites.",
            sourceUrl = "$HAGEZI/pro.plus.txt",
            category = "AD",
            license = "GPL-3.0",
            enabled = false,
            isDefault = true,
            fileName = "hagezi_pro_plus.txt"
        ),
        FilterListEntity(
            id = "hagezi_doh",
            name = "Stop DNS Bypass",
            description = "Stops apps and browsers using their own DNS. Turn off if you use Private DNS.",
            sourceUrl = "$HAGEZI/doh.txt",
            category = "TRACKER",
            license = "GPL-3.0",
            enabled = false,
            isDefault = true,
            fileName = "hagezi_doh.txt"
        ),
        phoneMakerList("xiaomi", "Xiaomi System Ads", "native.xiaomi", listOf("xiaomi", "redmi", "poco")),
        phoneMakerList("samsung", "Samsung System Ads", "native.samsung", listOf("samsung")),
        phoneMakerList("oppo", "OPPO, Realme and OnePlus Ads", "native.oppo-realme", listOf("oppo", "realme", "oneplus")),
        phoneMakerList("vivo", "Vivo and iQOO Ads", "native.vivo", listOf("vivo", "iqoo")),
        phoneMakerList("tiktok", "TikTok Tracking", "native.tiktok", emptyList())
    )

    /** Enabled automatically only on phones made by one of [makers]. */
    private fun phoneMakerList(key: String, name: String, file: String, makers: List<String>): FilterListEntity {
        val maker = Build.MANUFACTURER?.lowercase().orEmpty()
        return FilterListEntity(
            id = "hagezi_native_$key",
            name = name,
            description = "Built-in ads and telemetry from this maker.",
            sourceUrl = "$HAGEZI/$file.txt",
            category = "TRACKER",
            license = "GPL-3.0",
            enabled = maker in makers,
            isDefault = true,
            fileName = "hagezi_native_$key.txt"
        )
    }
}
