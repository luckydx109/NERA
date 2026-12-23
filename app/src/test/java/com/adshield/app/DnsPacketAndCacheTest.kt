package com.adshield.app

import com.adshield.app.filtering.dns.BlockResponseMode
import com.adshield.app.filtering.dns.DnsCache
import com.adshield.app.filtering.dns.DnsPacket
import com.adshield.app.filtering.engine.DnsFilterEngine
import com.adshield.app.filtering.engine.DnsStatsSink
import com.adshield.app.filtering.engine.FailMode
import com.adshield.app.filtering.engine.UpstreamDnsClient
import com.adshield.app.filtering.matcher.FilterMatcher
import com.adshield.app.filtering.rules.ParsedRule
import com.adshield.app.filtering.rules.RuleAction
import com.adshield.app.filtering.rules.RuleCategory
import com.adshield.app.filtering.rules.RuleMatchKind
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class DnsPacketAndCacheTest {

    private fun buildQuery(domain: String, qType: Int = DnsPacket.TYPE_A, txId: Int = 0x1234): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(txId ushr 8); out.write(txId and 0xFF)
        out.write(0x01); out.write(0x00) // RD=1
        out.write(0x00); out.write(0x01) // QDCOUNT=1
        repeat(6) { out.write(0x00) }
        for (label in domain.split('.')) {
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
        out.write(qType ushr 8); out.write(qType and 0xFF)
        out.write(0x00); out.write(0x01) // IN
        return out.toByteArray()
    }

    @Test
    fun parsesIpv4AndIpv6QueriesAndBuildsZeroIpAndNxdomainResponses() {
        val q4 = DnsPacket.parseQuery(buildQuery("ads.example.com", DnsPacket.TYPE_A, 0xABCD))
        assertNotNull(q4)
        assertEquals("ads.example.com", q4!!.question.name)
        assertEquals(DnsPacket.TYPE_A, q4.question.type)

        val blockedA = DnsPacket.buildBlockedResponse(q4, BlockResponseMode.ZERO_IP)
        assertTrue(DnsPacket.validateResponse(q4, blockedA))
        assertEquals(DnsPacket.RCODE_NOERROR, DnsPacket.getRcode(blockedA))
        assertEquals(1, DnsPacket.readU16(blockedA, 6)) // ANCOUNT=1
        val ipBytes = blockedA.copyOfRange(blockedA.size - 4, blockedA.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), ipBytes)

        val q6 = DnsPacket.parseQuery(buildQuery("ads.example.com", DnsPacket.TYPE_AAAA, 0x1111))!!
        val blockedAAAA = DnsPacket.buildBlockedResponse(q6, BlockResponseMode.ZERO_IP)
        assertTrue(DnsPacket.validateResponse(q6, blockedAAAA))
        assertArrayEquals(ByteArray(16), blockedAAAA.copyOfRange(blockedAAAA.size - 16, blockedAAAA.size))

        val nx = DnsPacket.buildBlockedResponse(q4, BlockResponseMode.NXDOMAIN)
        assertEquals(DnsPacket.RCODE_NXDOMAIN, DnsPacket.getRcode(nx))
    }

    @Test
    fun rejectsMalformedPacketsAndCompressionLoops() {
        assertNull(DnsPacket.parseQuery(byteArrayOf(1, 2, 3)))
        assertNull(DnsPacket.parseQuery(ByteArray(12))) // QDCOUNT=0

        // Compression pointer pointing to itself (loop at offset 12 -> 0xC00C)
        val loopPkt = byteArrayOf(
            0x01, 0x02, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0xC0.toByte(), 0x0C, 0x00, 0x01, 0x00, 0x01
        )
        assertNull(DnsPacket.parseQuery(loopPkt))

        // Invalid label type bits (0x40)
        val badLabel = byteArrayOf(
            0x01, 0x02, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x41, 'a'.code.toByte(), 0x00, 0x00, 0x01, 0x00, 0x01
        )
        assertNull(DnsPacket.parseQuery(badLabel))
    }

    @Test
    fun cacheRespectsTtlExpirationAndRewritesTransactionId() {
        var fakeNowNanos = 1_000_000_000L
        val cache = DnsCache(maxEntries = 2, clockNanos = { fakeNowNanos })

        val q = DnsPacket.parseQuery(buildQuery("example.com", txId = 0x1000))!!
        val resp = DnsPacket.buildBlockedResponse(q, BlockResponseMode.ZERO_IP)
        cache.put("example.com", DnsPacket.TYPE_A, DnsPacket.CLASS_IN, resp, ttlSeconds = 60)

        val hit = cache.get("example.com", DnsPacket.TYPE_A, DnsPacket.CLASS_IN, transactionId = 0x2222)
        assertNotNull(hit)
        assertEquals(0x2222, DnsPacket.readU16(hit!!, 0))

        // Advance clock past 60 seconds
        fakeNowNanos += 61L * 1_000_000_000L
        assertNull(cache.get("example.com", DnsPacket.TYPE_A, DnsPacket.CLASS_IN, transactionId = 0x3333))
    }

    @Test
    fun engineHandlesBlockingCachingAndFailModes() = runTest {
        val builder = FilterMatcher.Builder()
        builder.addRule(ParsedRule("ads.test.com", RuleAction.BLOCK, RuleMatchKind.SUFFIX, RuleCategory.AD))
        val matcher = FilterMatcher().apply { replaceSnapshot(builder.build()) }
        val cache = DnsCache()

        var blockedCount = 0
        var allowedCount = 0
        var cacheHits = 0
        var errors = 0
        val sink = object : DnsStatsSink {
            override fun onBlocked(category: RuleCategory) { blockedCount++ }
            override fun onAllowed(fromCache: Boolean) {
                allowedCount++
                if (fromCache) cacheHits++
            }
            override fun onUpstreamError() { errors++ }
        }

        var upstreamShouldFail = false
        var failMode = FailMode.FAIL_OPEN
        var nowMs = 1_000L

        // A real-looking (non-sinkhole) answer so the engine counts it as allowed.
        fun realAnswer(q: com.adshield.app.filtering.dns.DnsQueryPacket, ttl: Int): ByteArray {
            val r = DnsPacket.buildBlockedResponse(q, BlockResponseMode.ZERO_IP, ttlSeconds = ttl)
            r[r.size - 4] = 93.toByte(); r[r.size - 3] = 184.toByte()
            r[r.size - 2] = 216.toByte(); r[r.size - 1] = 34
            return r
        }

        val fakeUpstream = object : UpstreamDnsClient {
            override suspend fun resolve(queryBytes: ByteArray, isTcp: Boolean): ByteArray? {
                if (upstreamShouldFail) return null
                val q = DnsPacket.parseQuery(queryBytes)!!
                return realAnswer(q, 120)
            }

            override suspend fun resolveFallback(queryBytes: ByteArray): ByteArray? {
                val q = DnsPacket.parseQuery(queryBytes)!!
                return realAnswer(q, 60)
            }
        }

        val engine = DnsFilterEngine(
            matcher = matcher,
            cache = cache,
            upstreamProvider = { fakeUpstream },
            statsSink = sink,
            failModeProvider = { failMode },
            clockMs = { nowMs }
        )

        // Blocked query never hits upstream
        nowMs += 5_000L
        val blockedRes = engine.processQuery(buildQuery("banner.ads.test.com"))
        assertTrue(blockedRes.blocked)
        assertEquals(1, blockedCount)

        // First allowed query hits upstream and populates cache
        nowMs += 5_000L
        val ok1 = engine.processQuery(buildQuery("safe.example.com", txId = 0x0001))
        assertFalse(ok1.blocked)
        assertFalse(ok1.fromCache)

        // Second allowed query hits cache
        nowMs += 5_000L
        val ok2 = engine.processQuery(buildQuery("safe.example.com", txId = 0x0002))
        assertTrue(ok2.fromCache)
        assertEquals(0x0002, DnsPacket.readU16(ok2.responseBytes, 0))
        assertEquals(1, cacheHits)

        // Fail Open uses fallback when upstream fails
        upstreamShouldFail = true
        nowMs += 5_000L
        val fo = engine.processQuery(buildQuery("fallback.example.com"))
        assertTrue(fo.upstreamFailed)
        assertEquals(DnsPacket.RCODE_NOERROR, DnsPacket.getRcode(fo.responseBytes))

        // Fail Closed returns SERVFAIL
        failMode = FailMode.FAIL_CLOSED
        nowMs += 5_000L
        val fc = engine.processQuery(buildQuery("strict.example.com"))
        assertTrue(fc.upstreamFailed)
        assertEquals(DnsPacket.RCODE_SERVFAIL, DnsPacket.getRcode(fc.responseBytes))
        assertEquals(2, errors)
    }
}
