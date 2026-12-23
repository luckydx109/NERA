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
import com.adshield.app.vpn.tunnel.LocalSocks5Server
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket

class LocalSocks5ServerTest {

    private fun buildDnsQuery(domain: String, txId: Int = 0x4242): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(txId ushr 8); out.write(txId and 0xFF)
        out.write(0x01); out.write(0x00)
        out.write(0x00); out.write(0x01)
        repeat(6) { out.write(0x00) }
        domain.split('.').forEach { label ->
            out.write(label.length)
            out.write(label.toByteArray(Charsets.US_ASCII))
        }
        out.write(0)
        out.write(0x00); out.write(0x01) // A
        out.write(0x00); out.write(0x01) // IN
        return out.toByteArray()
    }

    @Test
    fun interceptsDnsOverTcpAndUdpWithRfc1929Auth() {
        val builder = FilterMatcher.Builder()
        builder.addRule(ParsedRule("ads.doubleclick.net", RuleAction.BLOCK, RuleMatchKind.SUFFIX, RuleCategory.AD))
        val matcher = FilterMatcher().apply { replaceSnapshot(builder.build()) }

        var blockedCount = 0
        val engine = DnsFilterEngine(
            matcher = matcher,
            cache = DnsCache(),
            upstreamProvider = {
                object : UpstreamDnsClient {
                    override suspend fun resolve(queryBytes: ByteArray, isTcp: Boolean): ByteArray? = null
                }
            },
            statsSink = object : DnsStatsSink {
                override fun onBlocked(category: RuleCategory) { blockedCount++ }
                override fun onAllowed(fromCache: Boolean) {}
                override fun onUpstreamError() {}
            }
        )

        val server = LocalSocks5Server(
            dnsEngine = engine,
            protectSocket = { true },
            protectDatagram = { true }
        )
        val port = server.start()
        assertTrue(port > 0)

        try {
            // 1. Reject unauthenticated client (no username/password method offered)
            Socket("127.0.0.1", port).use { s ->
                val out = DataOutputStream(s.getOutputStream())
                val inp = DataInputStream(s.getInputStream())
                out.write(byteArrayOf(0x05, 0x01, 0x00)) // only NO_AUTH
                out.flush()
                assertEquals(0x05, inp.readUnsignedByte())
                assertEquals(0xFF, inp.readUnsignedByte())
            }

            // 2. Intercept TCP DNS to hardcoded 8.8.8.8:53
            Socket("127.0.0.1", port).use { s ->
                val out = DataOutputStream(s.getOutputStream())
                val inp = DataInputStream(s.getInputStream())
                out.write(byteArrayOf(0x05, 0x01, 0x02))
                out.flush()
                assertEquals(0x02, inp.readUnsignedByte().let { inp.readUnsignedByte() })

                val u = server.username.toByteArray(Charsets.US_ASCII)
                val p = server.password.toByteArray(Charsets.US_ASCII)
                out.write(0x01); out.write(u.size); out.write(u); out.write(p.size); out.write(p)
                out.flush()
                assertEquals(0x01, inp.readUnsignedByte())
                assertEquals(0x00, inp.readUnsignedByte())

                // CONNECT 8.8.8.8:53
                out.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 8, 8, 8, 8, 0x00, 53))
                out.flush()
                assertEquals(0x05, inp.readUnsignedByte())
                assertEquals(0x00, inp.readUnsignedByte())
                inp.readUnsignedByte() // RSV
                inp.readUnsignedByte() // ATYP
                inp.readFully(ByteArray(4))
                inp.readUnsignedShort()

                val q = buildDnsQuery("banner.ads.doubleclick.net", 0x5555)
                out.writeShort(q.size)
                out.write(q)
                out.flush()

                val respLen = inp.readUnsignedShort()
                val resp = ByteArray(respLen)
                inp.readFully(resp)
                assertEquals(0x5555, DnsPacket.readU16(resp, 0))
                assertArrayEquals(byteArrayOf(0, 0, 0, 0), resp.copyOfRange(resp.size - 4, resp.size))
            }

            // 3. Intercept UDP DNS via UDP ASSOCIATE to hardcoded 1.1.1.1:53
            Socket("127.0.0.1", port).use { ctrl ->
                val out = DataOutputStream(ctrl.getOutputStream())
                val inp = DataInputStream(ctrl.getInputStream())
                out.write(byteArrayOf(0x05, 0x01, 0x02)); out.flush()
                inp.readFully(ByteArray(2))
                val u = server.username.toByteArray(Charsets.US_ASCII)
                val p = server.password.toByteArray(Charsets.US_ASCII)
                out.write(0x01); out.write(u.size); out.write(u); out.write(p.size); out.write(p); out.flush()
                inp.readFully(ByteArray(2))

                // UDP ASSOCIATE 0.0.0.0:0
                out.write(byteArrayOf(0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0)); out.flush()
                assertEquals(0x05, inp.readUnsignedByte())
                assertEquals(0x00, inp.readUnsignedByte())
                inp.readUnsignedByte()
                inp.readUnsignedByte()
                inp.readFully(ByteArray(4))
                val relayPort = inp.readUnsignedShort()

                DatagramSocket().use { udp ->
                    udp.soTimeout = 3000
                    val q = buildDnsQuery("ads.doubleclick.net", 0x7777)
                    val pktBytes = ByteArrayOutputStream().apply {
                        write(0); write(0); write(0); write(0x01)
                        write(byteArrayOf(1, 1, 1, 1))
                        write(0); write(53)
                        write(q)
                    }.toByteArray()
                    udp.send(DatagramPacket(pktBytes, pktBytes.size, InetAddress.getByName("127.0.0.1"), relayPort))

                    val buf = ByteArray(4096)
                    val reply = DatagramPacket(buf, buf.size)
                    udp.receive(reply)
                    val dnsResp = buf.copyOfRange(10, reply.length)
                    assertEquals(0x7777, DnsPacket.readU16(dnsResp, 0))
                    assertArrayEquals(byteArrayOf(0, 0, 0, 0), dnsResp.copyOfRange(dnsResp.size - 4, dnsResp.size))
                }
            }

            assertEquals(2, blockedCount)
        } finally {
            server.stop()
        }
    }
}
