package com.adshield.app.filters.updater

import com.adshield.app.database.entities.FilterListEntity

/**
 * One simple choice instead of a wall of list toggles.
 *  - STANDARD: gentle, almost never breaks anything.
 *  - STRONG (default): best everyday balance for browsers, games and apps, plus popup blocking.
 *  - MAX: the most thorough list plus scam / malware domains. Uses more memory.
 */
enum class ProtectionLevel(val listIds: Set<String>) {
    STANDARD(setOf("adguard_dns", "hagezi_light")),
    STRONG(setOf("adguard_dns", "hagezi_pro", "hagezi_popup")),
    MAX(setOf("adguard_dns", "hagezi_pro_plus", "hagezi_popup", "hagezi_tif"));

    companion object {
        /** Every list id that a level controls; lists outside this set are never touched. */
        val MANAGED_IDS: Set<String> = entries.flatMap { it.listIds }.toSet()

        fun fromLists(lists: List<FilterListEntity>): ProtectionLevel {
            val on = lists.filter { it.enabled }.map { it.id }.toSet()
            val strong = "hagezi_pro" in on || "hagezi_pro_plus" in on
            return when {
                "hagezi_tif" in on && strong -> MAX
                strong -> STRONG
                else -> STANDARD
            }
        }
    }
}
