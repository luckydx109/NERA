package com.adshield.app.filtering.matcher

import com.adshield.app.filtering.rules.DomainNormalizer
import com.adshield.app.filtering.rules.FilterDecision
import com.adshield.app.filtering.rules.ParsedRule
import com.adshield.app.filtering.rules.RuleAction
import com.adshield.app.filtering.rules.RuleCategory
import com.adshield.app.filtering.rules.RuleMatchKind
import java.util.concurrent.atomic.AtomicReference

/**
 * High-performance, lock-free domain matcher using O(label count) HashMap/HashSet suffix
 * lookups and non-backtracking wildcard matching.
 *
 * Precedence order (highest to lowest):
 * 1. Custom user allowlist rules (always unbreak a domain the user explicitly trusts)
 * 2. Custom user blocklist rules
 * 3. Filter-list $important block rules
 * 4. Filter-list exception/allow rules (@@||example.com^)
 * 5. Filter-list block rules (hosts exact, ||example.com^ suffix, wildcards)
 */
class FilterMatcher {

    data class Snapshot(
        val customAllowExact: Set<String> = emptySet(),
        val customAllowSuffix: Set<String> = emptySet(),
        val customAllowWildcards: List<WildcardEntry> = emptyList(),
        val customBlockExact: Map<String, Int> = emptyMap(),
        val customBlockSuffix: Map<String, Int> = emptyMap(),
        val customBlockWildcards: List<WildcardEntry> = emptyList(),
        val importantBlockSuffix: Map<String, Int> = emptyMap(),
        val listAllowExact: Set<String> = emptySet(),
        val listAllowSuffix: Set<String> = emptySet(),
        val listAllowWildcards: List<WildcardEntry> = emptyList(),
        val listBlockExact: Map<String, Int> = emptyMap(),
        val listBlockSuffix: Map<String, Int> = emptyMap(),
        val listBlockWildcards: List<WildcardEntry> = emptyList(),
        val totalRules: Int = 0
    )

    class WildcardEntry(
        val pattern: String,
        val categoryMask: Int
    ) {
        fun matches(domain: String): Boolean = matchGlob(pattern, domain)
    }

    class Builder {
        private val customAllowExact = HashSet<String>()
        private val customAllowSuffix = HashSet<String>()
        private val customAllowWildcards = ArrayList<WildcardEntry>()
        private val customBlockExact = HashMap<String, Int>()
        private val customBlockSuffix = HashMap<String, Int>()
        private val customBlockWildcards = ArrayList<WildcardEntry>()
        private val importantBlockSuffix = HashMap<String, Int>()
        private val listAllowExact = HashSet<String>()
        private val listAllowSuffix = HashSet<String>()
        private val listAllowWildcards = ArrayList<WildcardEntry>()
        private val listBlockExact = HashMap<String, Int>(32_768)
        private val listBlockSuffix = HashMap<String, Int>(65_536)
        private val listBlockWildcards = ArrayList<WildcardEntry>()
        private var count = 0

        fun addRule(rule: ParsedRule, isCustom: Boolean = false) {
            val mask = rule.category.flag
            if (isCustom) {
                when (rule.action) {
                    RuleAction.ALLOW -> when (rule.matchKind) {
                        RuleMatchKind.EXACT -> customAllowExact.add(rule.pattern)
                        RuleMatchKind.SUFFIX -> customAllowSuffix.add(rule.pattern)
                        RuleMatchKind.WILDCARD -> customAllowWildcards.add(WildcardEntry(rule.pattern, mask))
                    }
                    RuleAction.BLOCK -> when (rule.matchKind) {
                        RuleMatchKind.EXACT -> mergeMask(customBlockExact, rule.pattern, mask)
                        RuleMatchKind.SUFFIX -> mergeMask(customBlockSuffix, rule.pattern, mask)
                        RuleMatchKind.WILDCARD -> customBlockWildcards.add(WildcardEntry(rule.pattern, mask))
                    }
                }
            } else {
                when (rule.action) {
                    RuleAction.ALLOW -> when (rule.matchKind) {
                        RuleMatchKind.EXACT -> listAllowExact.add(rule.pattern)
                        RuleMatchKind.SUFFIX -> listAllowSuffix.add(rule.pattern)
                        RuleMatchKind.WILDCARD -> listAllowWildcards.add(WildcardEntry(rule.pattern, mask))
                    }
                    RuleAction.BLOCK -> {
                        if (rule.important && rule.matchKind == RuleMatchKind.SUFFIX) {
                            mergeMask(importantBlockSuffix, rule.pattern, mask)
                        } else when (rule.matchKind) {
                            RuleMatchKind.EXACT -> mergeMask(listBlockExact, rule.pattern, mask)
                            RuleMatchKind.SUFFIX -> mergeMask(listBlockSuffix, rule.pattern, mask)
                            RuleMatchKind.WILDCARD -> listBlockWildcards.add(WildcardEntry(rule.pattern, mask))
                        }
                    }
                }
            }
            count++
        }

        fun build(): Snapshot = Snapshot(
            customAllowExact = customAllowExact,
            customAllowSuffix = customAllowSuffix,
            customAllowWildcards = customAllowWildcards,
            customBlockExact = customBlockExact,
            customBlockSuffix = customBlockSuffix,
            customBlockWildcards = customBlockWildcards,
            importantBlockSuffix = importantBlockSuffix,
            listAllowExact = listAllowExact,
            listAllowSuffix = listAllowSuffix,
            listAllowWildcards = listAllowWildcards,
            listBlockExact = listBlockExact,
            listBlockSuffix = listBlockSuffix,
            listBlockWildcards = listBlockWildcards,
            totalRules = count
        )

        private fun mergeMask(map: HashMap<String, Int>, key: String, mask: Int) {
            val prev = map[key] ?: 0
            map[key] = prev or mask
        }
    }

    private val snapshotRef = AtomicReference(Snapshot())

    fun replaceSnapshot(snapshot: Snapshot) {
        snapshotRef.set(snapshot)
    }

    fun activeRuleCount(): Int = snapshotRef.get().totalRules

    fun evaluate(rawDomain: String): FilterDecision {
        val domain = DomainNormalizer.normalize(rawDomain) ?: return FilterDecision(blocked = false)
        val snap = snapshotRef.get()

        // 1. Custom user allowlist (highest priority)
        if (matchesSet(domain, snap.customAllowExact, snap.customAllowSuffix, snap.customAllowWildcards)) {
            return FilterDecision(blocked = false, isException = true, isCustomRule = true)
        }

        // 2. Custom user blocklist
        val customBlockMask = findMask(domain, snap.customBlockExact, snap.customBlockSuffix, snap.customBlockWildcards)
        if (customBlockMask != 0) {
            return FilterDecision(
                blocked = true,
                category = RuleCategory.primaryFromMask(customBlockMask),
                isCustomRule = true
            )
        }

        // 3. Filter-list $important rules
        val importantMask = findSuffixMask(domain, snap.importantBlockSuffix)
        if (importantMask != 0) {
            return FilterDecision(
                blocked = true,
                category = RuleCategory.primaryFromMask(importantMask)
            )
        }

        // 4. Filter-list exception/allow rules
        if (matchesSet(domain, snap.listAllowExact, snap.listAllowSuffix, snap.listAllowWildcards)) {
            return FilterDecision(blocked = false, isException = true)
        }

        // 5. Filter-list block rules
        val listBlockMask = findMask(domain, snap.listBlockExact, snap.listBlockSuffix, snap.listBlockWildcards)
        if (listBlockMask != 0) {
            return FilterDecision(
                blocked = true,
                category = RuleCategory.primaryFromMask(listBlockMask)
            )
        }

        return FilterDecision(blocked = false)
    }

    private fun matchesSet(
        domain: String,
        exact: Set<String>,
        suffix: Set<String>,
        wildcards: List<WildcardEntry>
    ): Boolean {
        if (exact.isNotEmpty() && domain in exact) return true
        if (suffix.isNotEmpty()) {
            var idx = 0
            while (true) {
                val candidate = if (idx == 0) domain else domain.substring(idx)
                if (candidate in suffix) return true
                val dot = domain.indexOf('.', idx)
                if (dot < 0 || dot + 1 >= domain.length) break
                idx = dot + 1
            }
        }
        if (wildcards.isNotEmpty()) {
            for (i in wildcards.indices) {
                if (wildcards[i].matches(domain)) return true
            }
        }
        return false
    }

    private fun findMask(
        domain: String,
        exact: Map<String, Int>,
        suffix: Map<String, Int>,
        wildcards: List<WildcardEntry>
    ): Int {
        if (exact.isNotEmpty()) {
            val m = exact[domain]
            if (m != null && m != 0) return m
        }
        val sm = findSuffixMask(domain, suffix)
        if (sm != 0) return sm
        if (wildcards.isNotEmpty()) {
            for (i in wildcards.indices) {
                if (wildcards[i].matches(domain)) return wildcards[i].categoryMask
            }
        }
        return 0
    }

    private fun findSuffixMask(domain: String, suffix: Map<String, Int>): Int {
        if (suffix.isEmpty()) return 0
        var idx = 0
        while (true) {
            val candidate = if (idx == 0) domain else domain.substring(idx)
            val m = suffix[candidate]
            if (m != null && m != 0) return m
            val dot = domain.indexOf('.', idx)
            if (dot < 0 || dot + 1 >= domain.length) break
            idx = dot + 1
        }
        return 0
    }

    companion object {
        /**
         * Iterative O(n*m) worst-case, zero-allocation glob matcher supporting '*' wildcard.
         * Immune to ReDoS / exponential backtracking.
         */
        fun matchGlob(pattern: String, text: String): Boolean {
            var pIdx = 0
            var tIdx = 0
            var starIdx = -1
            var matchIdx = 0

            while (tIdx < text.length) {
                when {
                    pIdx < pattern.length && pattern[pIdx] == text[tIdx] -> {
                        pIdx++
                        tIdx++
                    }
                    pIdx < pattern.length && pattern[pIdx] == '*' -> {
                        starIdx = pIdx
                        matchIdx = tIdx
                        pIdx++
                    }
                    starIdx != -1 -> {
                        pIdx = starIdx + 1
                        matchIdx++
                        tIdx = matchIdx
                    }
                    else -> return false
                }
            }
            while (pIdx < pattern.length && pattern[pIdx] == '*') {
                pIdx++
            }
            return pIdx == pattern.length
        }
    }
}
