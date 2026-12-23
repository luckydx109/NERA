package com.adshield.app

import com.adshield.app.filtering.rules.RuleCategory
import com.adshield.app.filters.validator.FilterListValidator
import com.adshield.app.network.upstream.DnsProviders
import com.adshield.app.vpn.tunnel.DnsOnlyPacketLoop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PacketBuilderAndValidatorTest {

    @Test
    fun buildsValidIpv4AndIpv6UdpPackets() {
        val payload = ByteArray(16) { it.toByte() }
        val ipv4Pkt = DnsOnlyPacketLoop.buildIpv4UdpPacket(
            srcIp = byteArrayOf(10, 111, 222.toByte(), 2),
            dstIp = byteArrayOf(10, 111, 222.toByte(), 1),
            srcPort = 53,
            dstPort = 51234,
            payload = payload
        )
        assertEquals(20 + 8 + 16, ipv4Pkt.size)
        assertEquals(0x45, ipv4Pkt[0].toInt() and 0xFF)
        assertEquals(17, ipv4Pkt[9].toInt() and 0xFF) // UDP

        val ipv6Pkt = DnsOnlyPacketLoop.buildIpv6UdpPacket(
            srcIp = ByteArray(16).also { it[15] = 2 },
            dstIp = ByteArray(16).also { it[15] = 1 },
            srcPort = 53,
            dstPort = 51234,
            payload = payload
        )
        assertEquals(40 + 8 + 16, ipv6Pkt.size)
        assertEquals(0x60, ipv6Pkt[0].toInt() and 0xFF)
        assertEquals(17, ipv6Pkt[6].toInt() and 0xFF) // UDP
    }

    @Test
    fun validatesHttpsOnlyUrlsForDohAndFilterLists() {
        assertTrue(DnsProviders.isValidCustomDohUrl("https://dns.quad9.net/dns-query"))
        assertFalse(DnsProviders.isValidCustomDohUrl("http://dns.quad9.net/dns-query"))
        assertFalse(DnsProviders.isValidCustomDohUrl("https://localhost/dns-query"))
        assertFalse(DnsProviders.isValidCustomDohUrl("https://127.0.0.1/dns-query"))
        assertFalse(DnsProviders.isValidCustomDohUrl("https://user:pass@dns.example.com/dns-query"))

        assertTrue(FilterListValidator.isValidFilterUrl("https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts"))
        assertFalse(FilterListValidator.isValidFilterUrl("http://example.com/hosts.txt"))
        assertFalse(FilterListValidator.isValidFilterUrl("https://127.0.0.1/hosts.txt"))
    }

    @Test
    fun validatorRejectsHtmlErrorPagesAndAcceptsValidFilterFile() {
        val htmlFile = File.createTempFile("adshield_bad", ".txt")
        val okFile = File.createTempFile("adshield_ok", ".txt")
        try {
            htmlFile.writeText("<!DOCTYPE html><html><body>404 Not Found</body></html>")
            assertTrue(FilterListValidator.validateFile(htmlFile, RuleCategory.AD).isFailure)

            okFile.writeText("! header\n||ads.example.com^\n0.0.0.0 tracker.example.org\n")
            val res = FilterListValidator.validateFile(okFile, RuleCategory.AD)
            assertTrue(res.isSuccess)
            assertEquals(2, res.getOrThrow().importedCount)
        } finally {
            htmlFile.delete()
            okFile.delete()
        }
    }
}
