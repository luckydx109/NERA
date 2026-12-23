package com.adshield.app.filtering.dns

/**
 * Bounded, thread-safe LRU DNS response cache with TTL expiration.
 * Uses an injectable monotonic clock (nanoseconds) for deterministic testing.
 */
class DnsCache(
    private val maxEntries: Int = 4096,
    private val clockNanos: () -> Long = { System.nanoTime() }
) {
    private data class CacheKey(
        val domain: String,
        val qType: Int,
        val qClass: Int
    )

    private class CacheEntry(
        val responseBytes: ByteArray,
        val expiresAtNanos: Long
    )

    private val map = object : LinkedHashMap<CacheKey, CacheEntry>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, CacheEntry>): Boolean {
            return size > maxEntries
        }
    }

    @Synchronized
    fun get(domain: String, qType: Int, qClass: Int, transactionId: Int): ByteArray? {
        val key = CacheKey(domain, qType, qClass)
        val entry = map[key] ?: return null
        if (clockNanos() >= entry.expiresAtNanos) {
            map.remove(key)
            return null
        }
        return DnsPacket.withTransactionId(entry.responseBytes, transactionId)
    }

    @Synchronized
    fun put(domain: String, qType: Int, qClass: Int, responseBytes: ByteArray, ttlSeconds: Int) {
        if (ttlSeconds <= 0 || responseBytes.size > DnsPacket.MAX_UDP_SIZE) return
        val key = CacheKey(domain, qType, qClass)
        val expiresAt = clockNanos() + (ttlSeconds.toLong() * 1_000_000_000L)
        map[key] = CacheEntry(responseBytes.copyOf(), expiresAt)
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size

    @Synchronized
    fun evictExpired(): Int {
        val now = clockNanos()
        var removed = 0
        val it = map.entries.iterator()
        while (it.hasNext()) {
            if (now >= it.next().value.expiresAtNanos) {
                it.remove()
                removed++
            }
        }
        return removed
    }
}
