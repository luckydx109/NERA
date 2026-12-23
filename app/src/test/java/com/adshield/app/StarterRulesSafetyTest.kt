package com.adshield.app

import com.adshield.app.filtering.matcher.FilterMatcher
import com.adshield.app.filtering.parser.FilterRuleParser
import com.adshield.app.filtering.rules.RuleCategory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StarterRulesSafetyTest {

    @Test
    fun starterRulesBlockMajorAdsWithoutBreakingEssentialApps() {
        val file = File("src/main/assets/starter_rules.txt")
        assertTrue("starter_rules.txt must exist", file.exists())
        val builder = FilterMatcher.Builder()
        file.bufferedReader(Charsets.UTF_8).use { reader ->
            FilterRuleParser.parseStream(reader, RuleCategory.AD) { rule ->
                builder.addRule(rule, isCustom = false)
            }
        }
        val matcher = FilterMatcher().apply { replaceSnapshot(builder.build()) }

        // Known Chrome / mobile / Spotify / YouTube third-party ad & tracker domains MUST be blocked
        val mustBlock = listOf(
            "doubleclick.net",
            "pagead2.googlesyndication.com",
            "pubads.g.doubleclick.net",
            "popads.net",
            "adsterra.com",
            "applovin.com",
            "unityads.unity3d.com",
            "ads.youtube.com",
            "ads-fa.spotify.com",
            "adeventtracker.spotify.com",
            "google-analytics.com",
            "an.facebook.com"
        )
        for (domain in mustBlock) {
            assertTrue("Expected blocked: $domain", matcher.evaluate(domain).blocked)
        }

        // Essential Chrome / Android / YouTube / Spotify playback & login domains MUST remain allowed
        val mustAllow = listOf(
            "connectivitycheck.gstatic.com",
            "accounts.google.com",
            "www.gstatic.com",
            "i.ytimg.com",
            "s.ytimg.com",
            "open.spotify.com",
            "api.spotify.com",
            "apresolve.spotify.com",
            "spclient.wg.spotify.com"
        )
        for (domain in mustAllow) {
            assertFalse("Must NOT break essential domain: $domain", matcher.evaluate(domain).blocked)
        }
    }
}
