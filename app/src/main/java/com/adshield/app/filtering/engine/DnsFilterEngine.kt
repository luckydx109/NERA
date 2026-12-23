package com.adshield.app.filtering.engine

import com.adshield.app.filtering.dns.BlockResponseMode
import com.adshield.app.filtering.dns.DnsCache
import com.adshield.app.filtering.dns.DnsPacket
import com.adshield.app.filtering.dns.DnsQueryPacket
import com.adshield.app.filtering.matcher.FilterMatcher
import com.adshield.app.filtering.rules.RuleCategory

enum class FailMode {
    FAIL_OPEN,   // Default: preserve connectivity if upstream fails
    FAIL_CLOSED  // Strict: return SERVFAIL if upstream fails
}

interface UpstreamDnsClient {
    suspend fun resolve(queryBytes: ByteArray, isTcp: Boolean = false): ByteArray?
    suspend fun resolveFallback(queryBytes: ByteArray): ByteArray? = null
}

interface DnsStatsSink {
    fun onBlocked(category: RuleCategory)
    fun onAllowed(fromCache: Boolean)
    fun onUpstreamError()
}

data class DnsProcessResult(
    val responseBytes: ByteArray,
    val blocked: Boolean,
    val category: RuleCategory? = null,
    val fromCache: Boolean = false,
    val upstreamFailed: Boolean = false
)

/**
 * Local DNS filtering pipeline.
 * Privacy invariant: individual queried domains are evaluated purely in memory
 * and are never logged or persisted.
 *
 * Accuracy notes:
 *  - One real lookup usually produces several queries (A + AAAA + HTTPS). Stats count the
 *    lookup once: only A/AAAA/HTTPS/SVCB queries count, and the same name is counted at
 *    most once per [DEDUPE_WINDOW_MS].
 *  - CNAME cloaking: if an upstream answer points at a blocked tracker domain, the whole
 *    lookup is blocked, even though the visible name looked first-party.
 *  - If the upstream resolver itself sinkholes a name (0.0.0.0 / ::), it is counted as blocked.
 */
class DnsFilterEngine(
    private val matcher: FilterMatcher,
    private val cache: DnsCache,
    private val upstreamProvider: () -> UpstreamDnsClient,
    private val statsSink: DnsStatsSink,
    private val blockModeProvider: () -> BlockResponseMode = { BlockResponseMode.ZERO_IP },
    private val failModeProvider: () -> FailMode = { FailMode.FAIL_OPEN },
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {

    private class CloakEntry(val expiresAtMs: Long, val category: RuleCategory)

    private val recentLookups = object : LinkedHashMap<String, Long>(256, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>): Boolean {
            return size > MAX_TRACKED_NAMES
        }
    }

    private val cloakedNames = object : LinkedHashMap<String, CloakEntry>(64, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CloakEntry>): Boolean {
            return size > MAX_CLOAKED_NAMES
        }
    }

    /** True when this query should be counted in statistics. */
    private fun isCountableLookup(name: String, qType: Int): Boolean {
        if (qType != DnsPacket.TYPE_A && qType != DnsPacket.TYPE_AAAA &&
            qType != DnsPacket.TYPE_HTTPS && qType != DnsPacket.TYPE_SVCB
        ) {
            return false
        }
        val now = clockMs()
        synchronized(recentLookups) {
            val last = recentLookups[name]
            if (last != null && now - last in 0..DEDUPE_WINDOW_MS) return false
            recentLookups[name] = now
            return true
        }
    }

    private fun cloakedCategory(name: String): RuleCategory? {
        val now = clockMs()
        synchronized(cloakedNames) {
            val entry = cloakedNames[name] ?: return null
            if (now >= entry.expiresAtMs) {
                cloakedNames.remove(name)
                return null
            }
            return entry.category
        }
    }

    private fun rememberCloaked(name: String, category: RuleCategory) {
        synchronized(cloakedNames) {
            cloakedNames[name] = CloakEntry(clockMs() + CLOAK_MEMORY_MS, category)
        }
    }

    /** Returns the category of the first blocked CNAME target in [response], if any. */
    private fun findCloakedTracker(response: ByteArray): RuleCategory? {
        val targets = DnsPacket.extractCnameTargets(response)
        for (target in targets) {
            val decision = matcher.evaluate(target)
            if (decision.blocked) return decision.category ?: RuleCategory.TRACKER
        }
        return null
    }

    private fun blockedResult(
        query: DnsQueryPacket,
        category: RuleCategory,
        countIt: Boolean
    ): DnsProcessResult {
        if (countIt) statsSink.onBlocked(category)
        return DnsProcessResult(
            responseBytes = DnsPacket.buildBlockedResponse(query, blockModeProvider()),
            blocked = true,
            category = category
        )
    }

    suspend fun processQuery(rawQuery: ByteArray, length: Int = rawQuery.size, isTcp: Boolean = false): DnsProcessResult {
        val query = DnsPacket.parseQuery(rawQuery, length)
            ?: return DnsProcessResult(
                responseBytes = if (length >= 2) {
                    DnsPacket.buildMinimalError(DnsPacket.readU16(rawQuery, 0), DnsPacket.RCODE_FORMERR)
                } else {
                    ByteArray(0)
                },
                blocked = false
            )

        if (query.opcode != DnsPacket.OPCODE_QUERY) {
            return DnsProcessResult(
                responseBytes = DnsPacket.buildErrorResponse(query, DnsPacket.RCODE_NOTIMP),
                blocked = false
            )
        }

        val name = query.question.name
        val countIt = isCountableLookup(name, query.question.type)

        // 1. Deterministic local rule matching (checked before cache so rule edits take effect instantly)
        val decision = matcher.evaluate(name)
        if (decision.blocked) {
            return blockedResult(query, decision.category ?: RuleCategory.AD, countIt)
        }
        val userTrusted = decision.isException && decision.isCustomRule

        // 2. Names previously uncloaked as trackers stay blocked without another upstream trip
        if (!userTrusted) {
            val cloaked = cloakedCategory(name)
            if (cloaked != null) return blockedResult(query, cloaked, countIt)
        }

        // 3. Local DNS cache
        val cached = cache.get(name, query.question.type, query.question.qclass, query.transactionId)
        if (cached != null) {
            if (DnsPacket.isSinkholeResponse(cached)) {
                if (countIt) statsSink.onBlocked(RuleCategory.AD)
            } else if (countIt) {
                statsSink.onAllowed(fromCache = true)
            }
            return DnsProcessResult(
                responseBytes = cached,
                blocked = false,
                fromCache = true
            )
        }

        // 4. Forward to configured upstream resolver (DoH / DoT / UDP)
        val client = upstreamProvider()
        val upstreamResp = client.resolve(query.rawBytes, isTcp)
        if (upstreamResp != null && DnsPacket.validateResponse(query, upstreamResp)) {
            return acceptUpstream(query, upstreamResp, countIt, userTrusted, upstreamFailed = false)
        }

        // 5. Upstream failed: record error and apply Fail-Open or Fail-Closed policy
        statsSink.onUpstreamError()
        if (failModeProvider() == FailMode.FAIL_OPEN) {
            val fallbackResp = client.resolveFallback(query.rawBytes)
            if (fallbackResp != null && DnsPacket.validateResponse(query, fallbackResp)) {
                return acceptUpstream(query, fallbackResp, countIt, userTrusted, upstreamFailed = true)
            }
        }

        return DnsProcessResult(
            responseBytes = DnsPacket.buildErrorResponse(query, DnsPacket.RCODE_SERVFAIL),
            blocked = false,
            upstreamFailed = true
        )
    }

    private fun acceptUpstream(
        query: DnsQueryPacket,
        response: ByteArray,
        countIt: Boolean,
        userTrusted: Boolean,
        upstreamFailed: Boolean
    ): DnsProcessResult {
        val name = query.question.name

        // CNAME uncloaking: block first-party looking names that resolve into a blocked tracker.
        if (!userTrusted) {
            val cloakCategory = findCloakedTracker(response)
            if (cloakCategory != null) {
                rememberCloaked(name, cloakCategory)
                return blockedResult(query, cloakCategory, countIt)
            }
        }

        val ttl = DnsPacket.extractCacheTtlSeconds(response)
        if (ttl > 0) {
            cache.put(name, query.question.type, query.question.qclass, response, ttl)
        }

        if (DnsPacket.isSinkholeResponse(response)) {
            // The upstream resolver blocked it for us, so it still counts as a blocked ad/tracker.
            if (countIt) statsSink.onBlocked(RuleCategory.AD)
        } else if (countIt) {
            statsSink.onAllowed(fromCache = false)
        }
        return DnsProcessResult(responseBytes = response, blocked = false, upstreamFailed = upstreamFailed)
    }

    companion object {
        /** Same name seen again inside this window is the same lookup (A + AAAA + HTTPS, quick retries). */
        const val DEDUPE_WINDOW_MS = 2_500L
        private const val MAX_TRACKED_NAMES = 2_048
        private const val MAX_CLOAKED_NAMES = 1_024
        private const val CLOAK_MEMORY_MS = 5 * 60 * 1000L
    }
}
