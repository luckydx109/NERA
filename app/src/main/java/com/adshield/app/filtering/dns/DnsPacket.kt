package com.adshield.app.filtering.dns

import java.io.ByteArrayOutputStream

enum class BlockResponseMode {
    ZERO_IP,   // 0.0.0.0 for A, :: for AAAA, NODATA for others (AdGuard/Pi-hole style)
    NXDOMAIN   // RCODE=3 NXDOMAIN for all blocked queries
}

data class DnsQuestion(
    val name: String,
    val type: Int,
    val qclass: Int,
    val endOffset: Int
)

data class DnsQueryPacket(
    val transactionId: Int,
    val flags: Int,
    val opcode: Int,
    val rd: Boolean,
    val qdCount: Int,
    val question: DnsQuestion,
    val rawBytes: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DnsQueryPacket) return false
        return transactionId == other.transactionId && rawBytes.contentEquals(other.rawBytes)
    }

    override fun hashCode(): Int = 31 * transactionId + rawBytes.contentHashCode()
}

/**
 * Safe RFC 1035 / RFC 6891 DNS packet parser, validator, and response builder.
 * Includes strict bounds checking and compression-pointer loop guards to prevent
 * crashes or DoS from malformed packets.
 */
object DnsPacket {
    const val HEADER_SIZE = 12
    const val MAX_UDP_SIZE = 4096
    const val MAX_TCP_SIZE = 65535
    const val MAX_NAME_LENGTH = 253
    private const val MAX_COMPRESSION_JUMPS = 16

    const val TYPE_A = 1
    const val TYPE_NS = 2
    const val TYPE_CNAME = 5
    const val TYPE_SOA = 6
    const val TYPE_PTR = 12
    const val TYPE_MX = 15
    const val TYPE_TXT = 16
    const val TYPE_AAAA = 28
    const val TYPE_SRV = 33
    const val TYPE_OPT = 41
    const val TYPE_SVCB = 64
    const val TYPE_HTTPS = 65
    const val CLASS_IN = 1

    const val OPCODE_QUERY = 0
    const val RCODE_NOERROR = 0
    const val RCODE_FORMERR = 1
    const val RCODE_SERVFAIL = 2
    const val RCODE_NXDOMAIN = 3
    const val RCODE_NOTIMP = 4
    const val RCODE_REFUSED = 5

    // Short TTL so repeated ad attempts keep reaching NERA (accurate stats) instead of being
    // served from the phone's own DNS cache for a full minute. Blocking is local, so this is cheap.
    const val DEFAULT_BLOCK_TTL = 10

    fun parseQuery(bytes: ByteArray, length: Int = bytes.size): DnsQueryPacket? {
        if (length < HEADER_SIZE || length > MAX_TCP_SIZE || length > bytes.size) return null
        val txId = readU16(bytes, 0)
        val flags = readU16(bytes, 2)
        val isResponse = (flags and 0x8000) != 0
        if (isResponse) return null
        val opcode = (flags ushr 11) and 0x0F
        val rd = (flags and 0x0100) != 0
        val qdCount = readU16(bytes, 4)
        if (qdCount < 1 || qdCount > 8) return null

        val question = parseQuestion(bytes, length, HEADER_SIZE) ?: return null
        val copy = if (length == bytes.size) bytes else bytes.copyOf(length)
        return DnsQueryPacket(
            transactionId = txId,
            flags = flags,
            opcode = opcode,
            rd = rd,
            qdCount = qdCount,
            question = question,
            rawBytes = copy
        )
    }

    fun parseQuestion(bytes: ByteArray, length: Int, startOffset: Int): DnsQuestion? {
        val (name, nextOffset) = readDomainName(bytes, length, startOffset) ?: return null
        if (nextOffset + 4 > length) return null
        val qType = readU16(bytes, nextOffset)
        val qClass = readU16(bytes, nextOffset + 2)
        return DnsQuestion(name = name, type = qType, qclass = qClass, endOffset = nextOffset + 4)
    }

    /**
     * Reads an RFC 1035 domain name safely with compression-pointer cycle protection.
     */
    fun readDomainName(bytes: ByteArray, length: Int, startOffset: Int): Pair<String, Int>? {
        val sb = StringBuilder(64)
        var pos = startOffset
        var endOffset = -1
        var jumps = 0
        val visited = HashSet<Int>(4)

        while (true) {
            if (pos < 0 || pos >= length) return null
            val len = bytes[pos].toInt() and 0xFF
            if (len == 0) {
                if (endOffset == -1) endOffset = pos + 1
                break
            }
            val typeBits = len and 0xC0
            if (typeBits == 0xC0) {
                if (pos + 1 >= length) return null
                val ptr = ((len and 0x3F) shl 8) or (bytes[pos + 1].toInt() and 0xFF)
                if (ptr >= length || ptr == pos || !visited.add(ptr)) return null
                if (++jumps > MAX_COMPRESSION_JUMPS) return null
                if (endOffset == -1) endOffset = pos + 2
                pos = ptr
            } else if (typeBits == 0x00) {
                if (len > 63 || pos + 1 + len > length) return null
                if (sb.isNotEmpty()) sb.append('.')
                if (sb.length + len > MAX_NAME_LENGTH) return null
                for (i in 0 until len) {
                    val ch = (bytes[pos + 1 + i].toInt() and 0xFF)
                    if (ch < 0x21 || ch > 0x7E) return null
                    sb.append(ch.toChar().lowercaseChar())
                }
                pos += 1 + len
            } else {
                // Invalid label type bits (01 or 10)
                return null
            }
        }
        return sb.toString() to endOffset
    }

    fun buildBlockedResponse(
        query: DnsQueryPacket,
        mode: BlockResponseMode,
        ttlSeconds: Int = DEFAULT_BLOCK_TTL
    ): ByteArray {
        if (mode == BlockResponseMode.NXDOMAIN) {
            return buildErrorResponse(query, RCODE_NXDOMAIN)
        }
        return when (query.question.type) {
            TYPE_A -> buildAddressResponse(query, ByteArray(4), ttlSeconds)
            TYPE_AAAA -> buildAddressResponse(query, ByteArray(16), ttlSeconds)
            else -> buildErrorResponse(query, RCODE_NOERROR) // NODATA
        }
    }

    private fun buildAddressResponse(
        query: DnsQueryPacket,
        addressBytes: ByteArray,
        ttlSeconds: Int
    ): ByteArray {
        val questionBytes = query.rawBytes.copyOfRange(HEADER_SIZE, query.question.endOffset)
        val out = ByteArrayOutputStream(HEADER_SIZE + questionBytes.size + 12 + addressBytes.size)
        // Header
        writeU16(out, query.transactionId)
        val flags = 0x8180 or (if (query.rd) 0x0100 else 0) // QR=1, RA=1, NOERROR
        writeU16(out, flags)
        writeU16(out, 1) // QDCOUNT
        writeU16(out, 1) // ANCOUNT
        writeU16(out, 0) // NSCOUNT
        writeU16(out, 0) // ARCOUNT
        // Question
        out.write(questionBytes)
        // Answer pointing to offset 12 (0xC00C)
        writeU16(out, 0xC00C)
        writeU16(out, query.question.type)
        writeU16(out, query.question.qclass)
        writeU32(out, ttlSeconds.coerceAtLeast(1).toLong())
        writeU16(out, addressBytes.size)
        out.write(addressBytes)
        return out.toByteArray()
    }

    fun buildErrorResponse(query: DnsQueryPacket, rcode: Int): ByteArray {
        val questionBytes = query.rawBytes.copyOfRange(HEADER_SIZE, query.question.endOffset)
        val out = ByteArrayOutputStream(HEADER_SIZE + questionBytes.size)
        writeU16(out, query.transactionId)
        val flags = 0x8080 or (if (query.rd) 0x0100 else 0) or (rcode and 0x0F)
        writeU16(out, flags)
        writeU16(out, 1) // QDCOUNT
        writeU16(out, 0) // ANCOUNT
        writeU16(out, 0) // NSCOUNT
        writeU16(out, 0) // ARCOUNT
        out.write(questionBytes)
        return out.toByteArray()
    }

    fun buildMinimalError(txId: Int, rcode: Int): ByteArray {
        val out = ByteArray(HEADER_SIZE)
        putU16(out, 0, txId)
        putU16(out, 2, 0x8080 or (rcode and 0x0F))
        return out
    }

    /**
     * Validates that an upstream DNS response matches the original query ID and question,
     * and is structurally well-formed.
     */
    fun validateResponse(query: DnsQueryPacket, response: ByteArray, length: Int = response.size): Boolean {
        if (length < HEADER_SIZE || length > response.size || length > MAX_TCP_SIZE) return false
        val respTxId = readU16(response, 0)
        if (respTxId != query.transactionId) return false
        val flags = readU16(response, 2)
        if ((flags and 0x8000) == 0) return false // Must be a response (QR=1)
        val qdCount = readU16(response, 4)
        if (qdCount >= 1) {
            val respQ = parseQuestion(response, length, HEADER_SIZE) ?: return false
            if (respQ.name != query.question.name || respQ.type != query.question.type) {
                return false
            }
        }
        return true
    }

    fun getRcode(response: ByteArray): Int {
        if (response.size < HEADER_SIZE) return RCODE_FORMERR
        return readU16(response, 2) and 0x0F
    }

    /**
     * Rewrites the 2-byte transaction ID of a DNS packet copy safely.
     */
    fun withTransactionId(packet: ByteArray, txId: Int): ByteArray {
        if (packet.size < 2) return packet
        val copy = packet.copyOf()
        putU16(copy, 0, txId)
        return copy
    }

    /**
     * Extracts the minimum sensible TTL across answer records for caching.
     */
    fun extractCacheTtlSeconds(response: ByteArray, defaultTtl: Int = 300): Int {
        if (response.size < HEADER_SIZE) return 0
        val rcode = getRcode(response)
        if (rcode == RCODE_NXDOMAIN) return 60
        if (rcode != RCODE_NOERROR) return 0

        val qdCount = readU16(response, 4)
        val anCount = readU16(response, 6)
        if (anCount == 0) return 60

        var offset = HEADER_SIZE
        for (i in 0 until qdCount) {
            val q = parseQuestion(response, response.size, offset) ?: return defaultTtl
            offset = q.endOffset
        }

        var minTtl = Int.MAX_VALUE
        for (i in 0 until anCount.coerceAtMost(32)) {
            val (_, next) = readDomainName(response, response.size, offset) ?: break
            if (next + 10 > response.size) break
            val rrType = readU16(response, next)
            val ttl = readU32(response, next + 4)
            val rdLen = readU16(response, next + 8)
            offset = next + 10 + rdLen
            if (offset > response.size) break
            if (rrType != TYPE_OPT && ttl in 1..86400) {
                minTtl = minOf(minTtl, ttl.toInt())
            }
        }
        return if (minTtl == Int.MAX_VALUE) defaultTtl else minTtl.coerceIn(30, 3600)
    }

    /**
     * Walks the answer section and reports each record as (type, rdataOffset, rdataLength).
     * Bounds-checked; silently stops on malformed data.
     */
    private fun forEachAnswer(response: ByteArray, block: (Int, Int, Int) -> Unit) {
        if (response.size < HEADER_SIZE) return
        val qdCount = readU16(response, 4)
        val anCount = readU16(response, 6)
        var offset = HEADER_SIZE
        for (i in 0 until qdCount) {
            val q = parseQuestion(response, response.size, offset) ?: return
            offset = q.endOffset
        }
        for (i in 0 until anCount.coerceAtMost(32)) {
            val (_, next) = readDomainName(response, response.size, offset) ?: return
            if (next + 10 > response.size) return
            val rrType = readU16(response, next)
            val rdLen = readU16(response, next + 8)
            val rdStart = next + 10
            if (rdStart + rdLen > response.size) return
            block(rrType, rdStart, rdLen)
            offset = rdStart + rdLen
        }
    }

    /**
     * Returns CNAME targets found in an upstream response. Used to uncloak trackers that hide
     * behind a first-party looking subdomain (CNAME cloaking).
     */
    fun extractCnameTargets(response: ByteArray, maxTargets: Int = 8): List<String> {
        val targets = ArrayList<String>(2)
        forEachAnswer(response) { type, rdStart, _ ->
            if (type == TYPE_CNAME && targets.size < maxTargets) {
                val parsed = readDomainName(response, response.size, rdStart)
                if (parsed != null) targets.add(parsed.first)
            }
        }
        return targets
    }

    /**
     * True when the upstream resolver itself blocked the name by answering with only
     * unspecified addresses (0.0.0.0 / ::). Lets stats count server-side blocks correctly.
     */
    fun isSinkholeResponse(response: ByteArray): Boolean {
        if (response.size < HEADER_SIZE || getRcode(response) != RCODE_NOERROR) return false
        var sawAddress = false
        var allZero = true
        forEachAnswer(response) { type, rdStart, rdLen ->
            if ((type == TYPE_A && rdLen == 4) || (type == TYPE_AAAA && rdLen == 16)) {
                sawAddress = true
                for (i in 0 until rdLen) {
                    if (response[rdStart + i].toInt() != 0) allZero = false
                }
            }
        }
        return sawAddress && allZero
    }

    fun readU16(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    fun readU32(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)

    fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeU16(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeU32(out: ByteArrayOutputStream, value: Long) {
        out.write(((value ushr 24) and 0xFF).toInt())
        out.write(((value ushr 16) and 0xFF).toInt())
        out.write(((value ushr 8) and 0xFF).toInt())
        out.write((value and 0xFF).toInt())
    }
}
