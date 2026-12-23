package com.adshield.app

import com.adshield.app.filtering.matcher.FilterMatcher
import com.adshield.app.filtering.rules.ParsedRule
import com.adshield.app.filtering.rules.RuleAction
import com.adshield.app.filtering.rules.RuleCategory
import com.adshield.app.filtering.rules.RuleMatchKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterMatcherTest {

    @Test
    fun enforcesDomainAndSubdomainMatchingAndExactHostsSemantics() {
        val builder = FilterMatcher.Builder()
        builder.addRule(ParsedRule("exact-ad.example.com", RuleAction.BLOCK, RuleMatchKind.EXACT, RuleCategory.AD))
        builder.addRule(ParsedRule("doubleclick.net", RuleAction.BLOCK, RuleMatchKind.SUFFIX, RuleCategory.AD))
        builder.addRule(ParsedRule("ads.*.tracker.org", RuleAction.BLOCK, RuleMatchKind.WILDCARD, RuleCategory.TRACKER))

        val matcher = FilterMatcher().apply { replaceSnapshot(builder.build()) }

        assertTrue(matcher.evaluate("exact-ad.example.com").blocked)
        assertFalse(matcher.evaluate("sub.exact-ad.example.com").blocked)

        assertTrue(matcher.evaluate("doubleclick.net").blocked)
        assertTrue(matcher.evaluate("stats.g.doubleclick.net").blocked)
        assertTrue(matcher.evaluate("STATS.G.DOUBLECLICK.NET.").blocked)
        assertFalse(matcher.evaluate("notdoubleclick.net").blocked)

        val wc = matcher.evaluate("ads.eu.tracker.org")
        assertTrue(wc.blocked)
        assertEquals(RuleCategory.TRACKER, wc.category)
        assertFalse(matcher.evaluate("cdn.eu.tracker.org").blocked)
    }

    @Test
    fun enforcesAllowlistAndCustomRulePrecedence() {
        val builder = FilterMatcher.Builder()
        // Filter list blocks ads.example.com, except ok.ads.example.com
        builder.addRule(ParsedRule("ads.example.com", RuleAction.BLOCK, RuleMatchKind.SUFFIX, RuleCategory.AD))
        builder.addRule(ParsedRule("ok.ads.example.com", RuleAction.ALLOW, RuleMatchKind.SUFFIX, RuleCategory.AD))
        // Filter list $important beats normal filter exception
        builder.addRule(ParsedRule("forced.ok.ads.example.com", RuleAction.BLOCK, RuleMatchKind.SUFFIX, RuleCategory.MALWARE, important = true))
        // Custom user allowlist beats everything including $important
        builder.addRule(ParsedRule("forced.ok.ads.example.com", RuleAction.ALLOW, RuleMatchKind.SUFFIX, RuleCategory.CUSTOM), isCustom = true)
        // Custom user blocklist beats normal filter exceptions
        builder.addRule(ParsedRule("manual.example.org", RuleAction.BLOCK, RuleMatchKind.SUFFIX, RuleCategory.CUSTOM), isCustom = true)

        val matcher = FilterMatcher().apply { replaceSnapshot(builder.build()) }

        assertTrue(matcher.evaluate("banner.ads.example.com").blocked)
        assertFalse(matcher.evaluate("ok.ads.example.com").blocked)
        assertTrue(matcher.evaluate("ok.ads.example.com").isException)
        assertFalse(matcher.evaluate("forced.ok.ads.example.com").blocked)
        assertTrue(matcher.evaluate("forced.ok.ads.example.com").isCustomRule)
        assertTrue(matcher.evaluate("sub.manual.example.org").blocked)
        assertEquals(RuleCategory.CUSTOM, matcher.evaluate("sub.manual.example.org").category)
    }

    @Test
    fun handlesLargeRulesetQuicklyWithoutLinearScan() {
        val builder = FilterMatcher.Builder()
        for (i in 0 until 50_000) {
            builder.addRule(
                ParsedRule("ad$i.network$i.example", RuleAction.BLOCK, RuleMatchKind.SUFFIX, RuleCategory.AD)
            )
        }
        val matcher = FilterMatcher().apply { replaceSnapshot(builder.build()) }
        assertEquals(50_000, matcher.activeRuleCount())

        val startNs = System.nanoTime()
        repeat(10_000) { i ->
            assertTrue(matcher.evaluate("sub.ad${i % 50_000}.network${i % 50_000}.example").blocked)
        }
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertTrue("10k lookups should be very fast, took ${elapsedMs}ms", elapsedMs < 500L)
    }

    @Test
    fun globMatcherIsSafeAgainstBacktracking() {
        val pattern = "a*b*c*d*e"
        val longInput = "a" + "x".repeat(200) + "b" + "y".repeat(200) + "z"
        assertFalse(FilterMatcher.matchGlob(pattern, longInput))
    }
}
