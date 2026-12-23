package com.adshield.app.filtering.rules

enum class RuleCategory(val flag: Int) {
    AD(1 shl 0),
    TRACKER(1 shl 1),
    MALWARE(1 shl 2),
    CUSTOM(1 shl 3);

    companion object {
        fun primaryFromMask(mask: Int): RuleCategory = when {
            (mask and MALWARE.flag) != 0 -> MALWARE
            (mask and TRACKER.flag) != 0 -> TRACKER
            (mask and AD.flag) != 0 -> AD
            else -> CUSTOM
        }
    }
}

enum class RuleMatchKind {
    EXACT,
    SUFFIX,
    WILDCARD
}

enum class RuleAction {
    BLOCK,
    ALLOW
}

data class ParsedRule(
    val pattern: String,
    val action: RuleAction,
    val matchKind: RuleMatchKind,
    val category: RuleCategory,
    val important: Boolean = false
)

data class FilterParseStats(
    val importedCount: Int = 0,
    val allowRuleCount: Int = 0,
    val blockRuleCount: Int = 0,
    val commentLines: Int = 0,
    val emptyLines: Int = 0,
    val unsupportedLines: Int = 0,
    val invalidLines: Int = 0,
    val sampleUnsupported: List<String> = emptyList()
) {
    val totalLines: Int
        get() = importedCount + commentLines + emptyLines + unsupportedLines + invalidLines
}

data class FilterDecision(
    val blocked: Boolean,
    val category: RuleCategory? = null,
    val isException: Boolean = false,
    val isCustomRule: Boolean = false
)

object DomainNormalizer {
    private val IP_LITERAL_REGEX = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

    /**
     * Normalizes a domain name to lowercase ASCII without a trailing dot.
     * Returns null if the input is not a syntactically valid domain name.
     */
    fun normalize(raw: String): String? {
        var d = raw.trim().lowercase()
        if (d.isEmpty()) return null
        while (d.endsWith('.')) {
            d = d.dropLast(1)
        }
        if (d.startsWith('.')) return null
        if (d.length > 253) return null
        if (d.contains(':') || d.contains('/') || d.contains(' ') || d.contains('\t')) return null
        if (IP_LITERAL_REGEX.matches(d)) return null
        if (d == "localhost" || d == "localhost.localdomain" || d == "local" ||
            d == "broadcasthost" || d == "ip6-localhost" || d == "ip6-loopback"
        ) {
            return null
        }

        val labels = d.split('.')
        if (labels.size < 2) return null
        for (label in labels) {
            if (label.isEmpty() || label.length > 63) return null
            if (label.first() == '-' || label.last() == '-') return null
            for (ch in label) {
                val ok = (ch in 'a'..'z') || (ch in '0'..'9') || ch == '-' || ch == '_'
                if (!ok) return null
            }
        }
        return d
    }

    /**
     * Validates a domain wildcard pattern containing '*' characters.
     */
    fun normalizeWildcard(raw: String): String? {
        var p = raw.trim().lowercase()
        if (p.isEmpty() || p.length > 253) return null
        while (p.endsWith('.')) p = p.dropLast(1)
        if (p.isEmpty() || p.contains('/') || p.contains(':') || p.contains(' ')) return null
        if (!p.contains('*')) return normalize(p)
        // Collapse consecutive stars to prevent redundant matching work.
        val collapsed = p.replace(Regex("\\*+"), "*")
        if (collapsed == "*" || collapsed == "*.*") return null
        for (ch in collapsed) {
            val ok = (ch in 'a'..'z') || (ch in '0'..'9') || ch == '-' || ch == '_' || ch == '.' || ch == '*'
            if (!ok) return null
        }
        return collapsed
    }
}
