package com.adshield.app

import com.adshield.app.filtering.dns.BlockResponseMode
import com.adshield.app.filtering.dns.DnsCache
import com.adshield.app.filtering.dns.DnsPacket
import com.adshield.app.filtering.engine.DnsFilterEngine
import com.adshield.app.filtering.engine.DnsStatsSink
import com.adshield.app.filtering.engine.UpstreamDnsClient
import com.adshield.app.filtering.matcher.FilterMatcher
import com.adshield.app.filtering.rules.ParsedRule
import com.adshield.app.filtering.rules.RuleAction
import com.adshield.app.filtering.rules.RuleCategory
import com.adshield.app.filtering.rules.RuleMatchKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class StatsAccuracyTest {

    private fun writeName(out: ByteArrayOutputStream, domain: String) {
        for (label in domain.split('.')) {
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
    }

    private fun query(domain: String, type: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(0x12); out.write(0x34); out.write(0x01); out.write(0x00)
        out.write(0x00); out.write(0x01)
        repeat(6) { out.write(0) }
        writeName(out, domain)
        out.write(type ushr 8); out.write(type and 0xFF)
        out.write(0x00); out.write(0x01)
        return out.toByteArray()
    }

    private fun response(q: ByteArray, answers: List<Pair<Int, ByteArray>>): ByteArray {
        val pq = DnsPacket.parseQuery(q)!!
        val out = ByteArrayOutputStream()
        out.write(q[0].toInt()); out.write(q[1].toInt()); out.write(0x81); out.write(0x80)
        out.write(0); out.write(1); out.write(0); out.write(answers.size)
        repeat(4) { out.write(0) }
        writeName(out, pq.question.name)
        out.write(pq.question.type ushr 8); out.write(pq.question.type and 0xFF)
        out.write(0); out.write(1)
        for ((type, rdata) in answers) {
            out.write(0xC0); out.write(0x0C)
            out.write(type ushr 8); out.write(type and 0xFF)
            out.write(0); out.write(1)
            out.write(0); out.write(0); out.write(0); out.write(120)
            out.write(rdata.size ushr 8); out.write(rdata.size and 0xFF)
            out.write(rdata)
        }
        return out.toByteArray()
    }

    private fun cname(domain: String): ByteArray {
        val out = ByteArrayOutputStream()
        writeName(out, domain)
        return out.toByteArray()
    }

    private val realIp = byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34)

    private class Counter : DnsStatsSink {
        var blocked = 0
        var allowed = 0
        var cacheHits = 0
        override fun onBlocked(category: RuleCategory) { blocked++ }
        override fun onAllowed(fromCache: Boolean) { allowed++; if (fromCache) cacheHits++ }
        override fun onUpstreamError() {}
    }

    private fun engine(counter: Counter, clock: () -> Long, extra: (FilterMatcher.Builder) -> Unit = {}): DnsFilterEngine {
        val builder = FilterMatcher.Builder()
        builder.addRule(ParsedRule("doubleclick.net", RuleAction.BLOCK, RuleMatchKind.SUFFIX, RuleCategory.AD))
        extra(builder)
        val matcher = FilterMatcher().apply { replaceSnapshot(builder.build()) }
        val upstream = object : UpstreamDnsClient {
            override suspend fun resolve(queryBytes: ByteArray, isTcp: Boolean): ByteArray? {
                val q = DnsPacket.parseQuery(queryBytes)!!
                return when (q.question.name) {
                    "metrics.news-site.com" ->
                        response(queryBytes, listOf(5 to cname("collector.doubleclick.net"), 1 to realIp))
                    "ads.upstream-blocked.com" -> response(queryBytes, listOf(1 to ByteArray(4)))
                    else -> response(queryBytes, listOf(1 to realIp))
                }
            }
        }
        return DnsFilterEngine(matcher, DnsCache(), { upstream }, counter, clockMs = clock)
    }

    @Test
    fun oneLookupWithAandAAAAandHttpsCountsOnce() = runTest {
        val counter = Counter()
        var now = 1_000L
        val e = engine(counter, { now })
        e.processQuery(query("pubads.g.doubleclick.net", DnsPacket.TYPE_A))
        e.processQuery(query("pubads.g.doubleclick.net", DnsPacket.TYPE_AAAA))
        e.processQuery(query("pubads.g.doubleclick.net", DnsPacket.TYPE_HTTPS))
        assertEquals(1, counter.blocked)
        now += DnsFilterEngine.DEDUPE_WINDOW_MS + 500
        e.processQuery(query("pubads.g.doubleclick.net", DnsPacket.TYPE_A))
        assertEquals(2, counter.blocked)
    }

    @Test
    fun cnameCloakedTrackerIsBlockedAndStaysBlocked() = runTest {
        val counter = Counter()
        var now = 1_000L
        val e = engine(counter, { now })
        val first = e.processQuery(query("metrics.news-site.com", DnsPacket.TYPE_A))
        assertTrue(first.blocked)
        assertEquals(1, counter.blocked)
        assertEquals(0, counter.allowed)
        now += 5_000
        assertTrue(e.processQuery(query("metrics.news-site.com", DnsPacket.TYPE_A)).blocked)
        assertEquals(2, counter.blocked)
    }

    @Test
    fun userAllowRuleBeatsCnameUncloaking() = runTest {
        val counter = Counter()
        val e = engine(counter, { 1_000L }) { builder ->
            builder.addRule(
                ParsedRule("metrics.news-site.com", RuleAction.ALLOW, RuleMatchKind.EXACT, RuleCategory.CUSTOM),
                isCustom = true
            )
        }
        assertFalse(e.processQuery(query("metrics.news-site.com", DnsPacket.TYPE_A)).blocked)
    }

    @Test
    fun upstreamSinkholeCountsAsBlockedNotAllowed() = runTest {
        val counter = Counter()
        val e = engine(counter, { 1_000L })
        val result = e.processQuery(query("ads.upstream-blocked.com", DnsPacket.TYPE_A))
        assertFalse(result.blocked)
        assertEquals(1, counter.blocked)
        assertEquals(0, counter.allowed)
    }

    @Test
    fun sinkholeAndCnameHelpers() {
        val q = query("x.example.com", DnsPacket.TYPE_A)
        val real = response(q, listOf(5 to cname("a.b.com"), 1 to realIp))
        assertEquals(listOf("a.b.com"), DnsPacket.extractCnameTargets(real))
        assertFalse(DnsPacket.isSinkholeResponse(real))
        val blocked = DnsPacket.buildBlockedResponse(DnsPacket.parseQuery(q)!!, BlockResponseMode.ZERO_IP)
        assertTrue(DnsPacket.isSinkholeResponse(blocked))
    }
}
