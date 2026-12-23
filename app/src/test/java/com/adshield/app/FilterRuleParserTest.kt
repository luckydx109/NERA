package com.adshield.app

import com.adshield.app.filtering.parser.FilterRuleParser
import com.adshield.app.filtering.rules.RuleAction
import com.adshield.app.filtering.rules.RuleCategory
import com.adshield.app.filtering.rules.RuleMatchKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class FilterRuleParserTest {

    @Test
    fun parsesHostsFormatAndIgnoresLocalhost() {
        val r1 = FilterRuleParser.parseLine("0.0.0.0 ads.example.com")
        assertTrue(r1 is FilterRuleParser.LineOutcome.Rule)
        val rule = (r1 as FilterRuleParser.LineOutcome.Rule).rule
        assertEquals("ads.example.com", rule.pattern)
        assertEquals(RuleAction.BLOCK, rule.action)
        assertEquals(RuleMatchKind.EXACT, rule.matchKind)

        val rLocal = FilterRuleParser.parseLine("127.0.0.1 localhost")
        assertTrue(rLocal is FilterRuleParser.LineOutcome.Comment)

        val multi = FilterRuleParser.parseLine("0.0.0.0 a.example.com b.example.com # inline comment")
        assertTrue(multi is FilterRuleParser.LineOutcome.MultiRules)
        assertEquals(2, (multi as FilterRuleParser.LineOutcome.MultiRules).rules.size)
    }

    @Test
    fun parsesAdblockBlockAndExceptionRules() {
        val block = FilterRuleParser.parseLine("||doubleclick.net^")
        assertTrue(block is FilterRuleParser.LineOutcome.Rule)
        val br = (block as FilterRuleParser.LineOutcome.Rule).rule
        assertEquals("doubleclick.net", br.pattern)
        assertEquals(RuleAction.BLOCK, br.action)
        assertEquals(RuleMatchKind.SUFFIX, br.matchKind)

        val allow = FilterRuleParser.parseLine("@@||safe.example.com^")
        assertTrue(allow is FilterRuleParser.LineOutcome.Rule)
        val ar = (allow as FilterRuleParser.LineOutcome.Rule).rule
        assertEquals("safe.example.com", ar.pattern)
        assertEquals(RuleAction.ALLOW, ar.action)
        assertEquals(RuleMatchKind.SUFFIX, ar.matchKind)

        val imp = FilterRuleParser.parseLine("||track.example.com^\$important")
        assertTrue(imp is FilterRuleParser.LineOutcome.Rule)
        assertTrue((imp as FilterRuleParser.LineOutcome.Rule).rule.important)
        assertEquals(RuleCategory.TRACKER, imp.rule.category)
    }

    @Test
    fun parsesWildcardRules() {
        val prefix = FilterRuleParser.parseLine("*.ads.example.com")
        assertTrue(prefix is FilterRuleParser.LineOutcome.Rule)
        assertEquals(RuleMatchKind.SUFFIX, (prefix as FilterRuleParser.LineOutcome.Rule).rule.matchKind)
        assertEquals("ads.example.com", prefix.rule.pattern)

        val mid = FilterRuleParser.parseLine("||ads.*.example.com^")
        assertTrue(mid is FilterRuleParser.LineOutcome.Rule)
        assertEquals(RuleMatchKind.WILDCARD, (mid as FilterRuleParser.LineOutcome.Rule).rule.matchKind)
        assertEquals("ads.*.example.com", mid.rule.pattern)
    }

    @Test
    fun reportsUnsupportedAndInvalidRulesExplicitly() {
        val text = """
            ! Comment line
            # Hash comment
            [Adblock Plus 2.0]
            
            ||good.example.com^
            @@||allow.example.com^
            example.com##.banner-ad
            /ads\d+\.example\.com/
            ||example.com/ads/banner.js
            ||example.com^${'$'}script,third-party
            not a domain
        """.trimIndent()

        var imported = 0
        val stats = FilterRuleParser.parseStream(StringReader(text)) { imported++ }
        assertEquals(2, imported)
        assertEquals(2, stats.importedCount)
        assertEquals(1, stats.allowRuleCount)
        assertEquals(1, stats.blockRuleCount)
        assertEquals(3, stats.commentLines)
        assertEquals(1, stats.emptyLines)
        assertEquals(4, stats.unsupportedLines)
        assertEquals(1, stats.invalidLines)
        assertTrue(stats.sampleUnsupported.isNotEmpty())
    }
}
