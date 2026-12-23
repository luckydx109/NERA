package com.adshield.app.vpn.tunnel

import com.adshield.app.filtering.engine.DnsFilterEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight DNS-Route packet loop supporting IPv4 + IPv6 UDP DNS (port 53).
 *
 * Used when the user selects "Lightweight DNS-Only Mode" (lower battery usage because
 * only virtual DNS routes 10.111.222.2/32 and fd00:111:222::2/128 enter the TUN interface,
 * letting the kernel TCP/IP stack handle all non-DNS traffic natively), and as a safe
 * automatic fallback if native hev-socks5-tunnel is unavailable.
 */
class DnsOnlyPacketLoop(
    private val dnsEngine: DnsFilterEngine,
    private val inputStream: FileInputStream,
    private val outputStream: FileOutputStream
) {
    private val running = AtomicBoolean(false)
    private val threadIdx = AtomicInteger(1)
    private val executor = Executors.newFixedThreadPool(8) { r ->
        Thread(r, "AdShield-DnsLoop-${threadIdx.getAndIncrement()}").apply { isDaemon = true }
    }
    private val scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())
    private val writeLock = Any()

    val txPackets = AtomicLong(0)
    val txBytes = AtomicLong(0)
    val rxPackets = AtomicLong(0)
    val rxBytes = AtomicLong(0)

    fun start() {
        if (!running.compareAndSet(false, true)) return
        scope.launch {
            val buffer = ByteArray(32_767)
            while (running.get() && isActive) {
                val len = try {
                    inputStream.read(buffer)
                } catch (_: IOException) {
                    break
                }
                if (len <= 0) continue
                rxPackets.incrementAndGet()
                rxBytes.addAndGet(len.toLong())

                val packet = buffer.copyOf(len)
                val version = (packet[0].toInt() ushr 4) and 0x0F
                when (version) {
                    4 -> handleIpv4UdpDns(packet)
                    6 -> handleIpv6UdpDns(packet)
                }
            }
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        scope.cancel()
        runCatching { executor.shutdownNow() }
    }

    private fun handleIpv4UdpDns(pkt: ByteArray) {
        if (pkt.size < 28) return
        val ihl = (pkt[0].toInt() and 0x0F) * 4
        if (ihl < 20 || pkt.size < ihl + 8) return
        val proto = pkt[9].toInt() and 0xFF
        if (proto != 17) return // UDP only
        val srcPort = readU16(pkt, ihl)
        val dstPort = readU16(pkt, ihl + 2)
        if (dstPort != 53) return
        val udpLen = readU16(pkt, ihl + 4)
        val payloadOffset = ihl + 8
        val payloadLen = (udpLen - 8).coerceAtMost(pkt.size - payloadOffset)
        if (payloadLen < 12) return

        val srcIp = pkt.copyOfRange(12, 16)
        val dstIp = pkt.copyOfRange(16, 20)
        val query = pkt.copyOfRange(payloadOffset, payloadOffset + payloadLen)

        scope.launch {
            val resp = dnsEngine.processQuery(query, query.size, isTcp = false).responseBytes
            if (resp.isEmpty()) return@launch
            val reply = buildIpv4UdpPacket(dstIp, srcIp, dstPort, srcPort, resp)
            writePacket(reply)
        }
    }

    private fun handleIpv6UdpDns(pkt: ByteArray) {
        if (pkt.size < 48) return
        val nextHeader = pkt[6].toInt() and 0xFF
        if (nextHeader != 17) return // UDP only
        val udpOffset = 40
        val srcPort = readU16(pkt, udpOffset)
        val dstPort = readU16(pkt, udpOffset + 2)
        if (dstPort != 53) return
        val udpLen = readU16(pkt, udpOffset + 4)
        val payloadOffset = udpOffset + 8
        val payloadLen = (udpLen - 8).coerceAtMost(pkt.size - payloadOffset)
        if (payloadLen < 12) return

        val srcIp = pkt.copyOfRange(8, 24)
        val dstIp = pkt.copyOfRange(24, 40)
        val query = pkt.copyOfRange(payloadOffset, payloadOffset + payloadLen)

        scope.launch {
            val resp = dnsEngine.processQuery(query, query.size, isTcp = false).responseBytes
            if (resp.isEmpty()) return@launch
            val reply = buildIpv6UdpPacket(dstIp, srcIp, dstPort, srcPort, resp)
            writePacket(reply)
        }
    }

    private fun writePacket(packet: ByteArray) {
        if (!running.get()) return
        synchronized(writeLock) {
            try {
                outputStream.write(packet)
                txPackets.incrementAndGet()
                txBytes.addAndGet(packet.size.toLong())
            } catch (_: IOException) {
                // TUN closed
            }
        }
    }

    companion object {
        fun buildIpv4UdpPacket(
            srcIp: ByteArray,
            dstIp: ByteArray,
            srcPort: Int,
            dstPort: Int,
            payload: ByteArray
        ): ByteArray {
            val udpLen = 8 + payload.size
            val totalLen = 20 + udpLen
            val out = ByteArray(totalLen)
            out[0] = 0x45.toByte() // IPv4, IHL=5
            putU16(out, 2, totalLen)
            out[8] = 64.toByte() // TTL
            out[9] = 17.toByte() // UDP
            System.arraycopy(srcIp, 0, out, 12, 4)
            System.arraycopy(dstIp, 0, out, 16, 4)
            putU16(out, 10, ipv4HeaderChecksum(out))

            putU16(out, 20, srcPort)
            putU16(out, 22, dstPort)
            putU16(out, 24, udpLen)
            System.arraycopy(payload, 0, out, 28, payload.size)
            val udpCsum = udpIpv4Checksum(srcIp, dstIp, out, 20, udpLen)
            putU16(out, 26, if (udpCsum == 0) 0xFFFF else udpCsum)
            return out
        }

        fun buildIpv6UdpPacket(
            srcIp: ByteArray,
            dstIp: ByteArray,
            srcPort: Int,
            dstPort: Int,
            payload: ByteArray
        ): ByteArray {
            val udpLen = 8 + payload.size
            val out = ByteArray(40 + udpLen)
            out[0] = 0x60.toByte() // IPv6
            putU16(out, 4, udpLen) // Payload length
            out[6] = 17.toByte()   // Next header = UDP
            out[7] = 64.toByte()   // Hop limit
            System.arraycopy(srcIp, 0, out, 8, 16)
            System.arraycopy(dstIp, 0, out, 24, 16)

            putU16(out, 40, srcPort)
            putU16(out, 42, dstPort)
            putU16(out, 44, udpLen)
            System.arraycopy(payload, 0, out, 48, payload.size)
            val udpCsum = udpIpv6Checksum(srcIp, dstIp, out, 40, udpLen)
            putU16(out, 46, if (udpCsum == 0) 0xFFFF else udpCsum)
            return out
        }

        fun ipv4HeaderChecksum(hdr: ByteArray): Int {
            var sum = 0
            var i = 0
            while (i < 20) {
                if (i != 10) sum += readU16(hdr, i)
                i += 2
            }
            return foldChecksum(sum)
        }

        private fun udpIpv4Checksum(src: ByteArray, dst: ByteArray, pkt: ByteArray, udpOff: Int, udpLen: Int): Int {
            var sum = 0
            sum += readU16(src, 0) + readU16(src, 2)
            sum += readU16(dst, 0) + readU16(dst, 2)
            sum += 17 + udpLen
            sum += sumBytes(pkt, udpOff, udpLen)
            return foldChecksum(sum)
        }

        private fun udpIpv6Checksum(src: ByteArray, dst: ByteArray, pkt: ByteArray, udpOff: Int, udpLen: Int): Int {
            var sum = 0
            var i = 0
            while (i < 16) {
                sum += readU16(src, i) + readU16(dst, i)
                i += 2
            }
            sum += 17 + udpLen
            sum += sumBytes(pkt, udpOff, udpLen)
            return foldChecksum(sum)
        }

        private fun sumBytes(buf: ByteArray, off: Int, len: Int): Int {
            var sum = 0
            var i = 0
            while (i + 1 < len) {
                sum += readU16(buf, off + i)
                i += 2
            }
            if (len and 1 != 0) {
                sum += (buf[off + len - 1].toInt() and 0xFF) shl 8
            }
            return sum
        }

        private fun foldChecksum(initial: Int): Int {
            var sum = initial
            while ((sum ushr 16) != 0) {
                sum = (sum and 0xFFFF) + (sum ushr 16)
            }
            return sum.inv() and 0xFFFF
        }

        private fun readU16(b: ByteArray, off: Int): Int =
            ((b[off].toInt() and 0xFF) shl 8) or (b[off + 1].toInt() and 0xFF)

        private fun putU16(b: ByteArray, off: Int, v: Int) {
            b[off] = ((v ushr 8) and 0xFF).toByte()
            b[off + 1] = (v and 0xFF).toByte()
        }
    }
}
