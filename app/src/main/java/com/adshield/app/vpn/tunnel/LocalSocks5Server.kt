package com.adshield.app.vpn.tunnel

import android.util.Log
import com.adshield.app.filtering.engine.DnsFilterEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Hardened, non-starving local loopback SOCKS5 server (RFC 1928 + RFC 1929 auth)
 * used by hev-socks5-tunnel in Full-Device VPN mode.
 *
 * Key reliability fixes:
 * - Uses a dedicated cached thread pool for blocking TCP/UDP relays (bounded by
 *   Semaphore) instead of Dispatchers.IO so heavy browsing cannot deadlock the pool.
 * - Uses a dedicated DNS dispatcher so DNS queries are never starved by TCP streams.
 * - Immediately rejects non-53 traffic aimed at virtual TUN DNS IPs (so Android
 *   Private DNS probes fall back to port 53 in <1ms instead of hanging 8 seconds).
 * - Synchronizes DatagramSocket.send() on UDP relay sockets.
 * - Calls VpnService.protect() on every outbound socket before connecting.
 */
class LocalSocks5Server(
    private val dnsEngine: DnsFilterEngine,
    private val protectSocket: (Socket) -> Boolean,
    private val protectDatagram: (DatagramSocket) -> Boolean,
    private val blockDotPort853Provider: () -> Boolean = { false },
    private val blockQuicUdp443Provider: () -> Boolean = { false },
    private val maxTcpSessions: Int = 512,
    private val connectTimeoutMs: Int = 6_000,
    private val ioTimeoutMs: Int = 180_000
) {
    val username: String
    val password: String

    private val running = AtomicBoolean(false)
    private val threadCounter = AtomicInteger(1)
    private val relayExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "AdShield-Relay-${threadCounter.getAndIncrement()}").apply {
            isDaemon = true
        }
    }
    private val dnsExecutor = Executors.newFixedThreadPool(12) { runnable ->
        Thread(runnable, "AdShield-DNS-${threadCounter.getAndIncrement()}").apply {
            isDaemon = true
        }
    }
    private val dnsScope = CoroutineScope(SupervisorJob() + dnsExecutor.asCoroutineDispatcher())

    private val tcpSemaphore = Semaphore(maxTcpSessions)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    private val activeDatagrams = ConcurrentHashMap.newKeySet<DatagramSocket>()

    @Volatile
    private var serverSocket: ServerSocket? = null

    val port: Int
        get() = serverSocket?.localPort ?: -1

    init {
        val rng = SecureRandom()
        val uBytes = ByteArray(12)
        val pBytes = ByteArray(18)
        rng.nextBytes(uBytes)
        rng.nextBytes(pBytes)
        val enc = Base64.getUrlEncoder().withoutPadding()
        username = enc.encodeToString(uBytes)
        password = enc.encodeToString(pBytes)
    }

    fun start(): Int {
        if (!running.compareAndSet(false, true)) return port
        val server = ServerSocket()
        server.reuseAddress = true
        server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 256)
        serverSocket = server

        relayExecutor.execute {
            while (running.get()) {
                val client = try {
                    server.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: IOException) {
                    continue
                }
                if (!tcpSemaphore.tryAcquire()) {
                    runCatching { client.close() }
                    continue
                }
                activeSockets.add(client)
                relayExecutor.execute {
                    try {
                        handleClient(client)
                    } finally {
                        activeSockets.remove(client)
                        runCatching { client.close() }
                        tcpSemaphore.release()
                    }
                }
            }
        }
        return server.localPort
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { runCatching { it.close() } }
        activeSockets.clear()
        activeDatagrams.forEach { runCatching { it.close() } }
        activeDatagrams.clear()
        dnsScope.cancel()
        runCatching { relayExecutor.shutdownNow() }
        runCatching { dnsExecutor.shutdownNow() }
    }

    private fun handleClient(client: Socket) {
        try {
            client.tcpNoDelay = true
            client.soTimeout = 15_000
            val rawIn = client.getInputStream()
            val rawOut = client.getOutputStream()
            val input = DataInputStream(rawIn)
            val output = DataOutputStream(rawOut)

            // 1. Greeting & auth negotiation (RFC 1928)
            val version = input.readUnsignedByte()
            if (version != 0x05) return
            val nMethods = input.readUnsignedByte()
            val methods = ByteArray(nMethods)
            input.readFully(methods)
            if (!methods.contains(0x02)) {
                output.write(byteArrayOf(0x05, 0xFF.toByte()))
                output.flush()
                return
            }
            output.write(byteArrayOf(0x05, 0x02))
            output.flush()

            // 2. RFC 1929 username/password verification
            if (!authenticate(input, output)) return

            // 3. Request header
            val reqVer = input.readUnsignedByte()
            val cmd = input.readUnsignedByte()
            input.readUnsignedByte() // RSV
            val atyp = input.readUnsignedByte()
            if (reqVer != 0x05) return

            val target = readAddress(input, atyp) ?: run {
                sendReply(output, 0x08)
                return
            }
            val destPort = input.readUnsignedShort()

            when (cmd) {
                0x01 -> handleTcpConnect(client, rawIn, rawOut, input, output, target, destPort)
                0x03 -> handleUdpAssociate(client, rawIn, output)
                else -> sendReply(output, 0x07)
            }
        } catch (_: EOFException) {
            // Normal disconnect
        } catch (_: IOException) {
            // Closed during shutdown or reset
        } catch (e: Exception) {
            Log.w(TAG, "SOCKS5 client error: ${e.javaClass.simpleName}")
        }
    }

    private fun authenticate(input: DataInputStream, output: DataOutputStream): Boolean {
        val authVer = input.readUnsignedByte()
        if (authVer != 0x01) {
            output.write(byteArrayOf(0x01, 0x01))
            output.flush()
            return false
        }
        val uLen = input.readUnsignedByte()
        val uBytes = ByteArray(uLen)
        input.readFully(uBytes)
        val pLen = input.readUnsignedByte()
        val pBytes = ByteArray(pLen)
        input.readFully(pBytes)

        val ok = constantTimeEquals(uBytes, username.toByteArray(Charsets.US_ASCII)) &&
            constantTimeEquals(pBytes, password.toByteArray(Charsets.US_ASCII))
        output.write(byteArrayOf(0x01, if (ok) 0x00 else 0x01))
        output.flush()
        return ok
    }

    private fun handleTcpConnect(
        client: Socket,
        rawIn: InputStream,
        rawOut: OutputStream,
        clientIn: DataInputStream,
        clientOut: DataOutputStream,
        target: SocksAddress,
        destPort: Int
    ) {
        // Intercept ALL TCP DNS (port 53), including hardcoded resolvers.
        if (destPort == 53) {
            sendReply(clientOut, 0x00)
            client.soTimeout = 10_000
            handleTcpDnsSession(clientIn, clientOut)
            return
        }

        // Optional DoT (port 853) blocking so Android/apps fall back to filtered port 53 DNS.
        if (destPort == 853 && blockDotPort853Provider()) {
            sendReply(clientOut, 0x02)
            return
        }

        val destInet = target.resolve() ?: run {
            sendReply(clientOut, 0x04)
            return
        }

        // Immediately refuse non-53 connections to virtual TUN DNS IPs so Android's
        // Private DNS probe (port 853) falls back in <1ms instead of timing out!
        if (isVirtualTunnelIp(destInet)) {
            sendReply(clientOut, 0x05)
            return
        }

        // Prevent loopback routing loops back to our own SOCKS5 port.
        if (destInet.isLoopbackAddress && destPort == port) {
            sendReply(clientOut, 0x02)
            return
        }

        val upstream = Socket()
        activeSockets.add(upstream)
        try {
            if (!protectSocket(upstream)) {
                sendReply(clientOut, 0x01)
                return
            }
            upstream.tcpNoDelay = true
            upstream.soTimeout = ioTimeoutMs
            upstream.connect(InetSocketAddress(destInet, destPort), connectTimeoutMs)
            sendReply(clientOut, 0x00, upstream.localAddress, upstream.localPort)

            client.soTimeout = ioTimeoutMs
            val upIn = upstream.getInputStream()
            val upOut = upstream.getOutputStream()

            val done = CountDownLatch(2)
            relayExecutor.execute {
                try {
                    copyStream(rawIn, upOut, upstream)
                } finally {
                    done.countDown()
                }
            }
            relayExecutor.execute {
                try {
                    copyStream(upIn, rawOut, client)
                } finally {
                    done.countDown()
                }
            }
            done.await()
        } catch (_: NoRouteToHostException) {
            runCatching { sendReply(clientOut, 0x03) }
        } catch (_: IOException) {
            runCatching { sendReply(clientOut, 0x05) }
        } finally {
            activeSockets.remove(upstream)
            runCatching { upstream.close() }
        }
    }

    private fun handleTcpDnsSession(clientIn: DataInputStream, clientOut: DataOutputStream) {
        try {
            while (running.get()) {
                val queryLen = clientIn.readUnsignedShort()
                if (queryLen < 12 || queryLen > 65535) break
                val query = ByteArray(queryLen)
                clientIn.readFully(query)
                val result = kotlinx.coroutines.runBlocking(dnsExecutor.asCoroutineDispatcher()) {
                    dnsEngine.processQuery(query, queryLen, isTcp = true)
                }
                val resp = result.responseBytes
                if (resp.isEmpty()) break
                clientOut.writeShort(resp.size)
                clientOut.write(resp)
                clientOut.flush()
            }
        } catch (_: Exception) {
            // Session closed or timed out
        }
    }

    private fun handleUdpAssociate(client: Socket, ctrlIn: InputStream, clientOut: DataOutputStream) {
        val relay = DatagramSocket(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
        val relaySendLock = Any()
        activeDatagrams.add(relay)
        val outboundMap = ConcurrentHashMap<Boolean, OutboundUdpChannel>()

        try {
            relay.soTimeout = 30_000
            sendReply(clientOut, 0x00, InetAddress.getByName("127.0.0.1"), relay.localPort)

            // Watch TCP control socket on relay executor; closing it terminates UDP association.
            relayExecutor.execute {
                try {
                    val buf = ByteArray(16)
                    while (running.get() && ctrlIn.read(buf) >= 0) { /* keep alive */ }
                } catch (_: Exception) {
                } finally {
                    runCatching { relay.close() }
                }
            }

            val clientAddrRef = java.util.concurrent.atomic.AtomicReference<InetSocketAddress?>(null)
            val recvBuf = ByteArray(65507)

            while (running.get() && !relay.isClosed) {
                val pkt = DatagramPacket(recvBuf, recvBuf.size)
                try {
                    relay.receive(pkt)
                } catch (_: java.net.SocketTimeoutException) {
                    if (client.isClosed) break
                    continue
                } catch (_: SocketException) {
                    break
                }

                if (!pkt.address.isLoopbackAddress) continue
                val clientSockAddr = InetSocketAddress(pkt.address, pkt.port)
                clientAddrRef.set(clientSockAddr)

                val parsed = parseUdpHeader(pkt.data, pkt.length) ?: continue
                if (parsed.frag != 0) continue

                // Intercept ALL UDP DNS (port 53), regardless of destination IP!
                if (parsed.destPort == 53) {
                    val payload = pkt.data.copyOfRange(parsed.payloadOffset, pkt.length)
                    val srcAddr = parsed.destAddr
                    dnsScope.launch {
                        val result = dnsEngine.processQuery(payload, payload.size, isTcp = false)
                        val resp = result.responseBytes
                        if (resp.isNotEmpty() && !relay.isClosed) {
                            val framed = buildUdpHeader(srcAddr, 53, resp)
                            if (framed != null) {
                                synchronized(relaySendLock) {
                                    runCatching {
                                        relay.send(DatagramPacket(framed, framed.size, clientSockAddr))
                                    }
                                }
                            }
                        }
                    }
                    continue
                }

                // Optional DoQ / UDP 853 blocking when enabled
                if (parsed.destPort == 853 && blockDotPort853Provider()) {
                    continue
                }

                // Optional QUIC (UDP 443) fallback so browsers use fast TCP HTTPS cleanly
                if (parsed.destPort == 443 && blockQuicUdp443Provider()) {
                    continue
                }

                val destInet = parsed.destAddr.resolve() ?: continue
                if (isVirtualTunnelIp(destInet)) continue

                val isIpv6 = destInet is Inet6Address
                val channel = outboundMap.getOrPut(isIpv6) {
                    createOutboundUdpChannel(relay, relaySendLock) { clientAddrRef.get() }
                }

                channel.lastUsed.set(System.nanoTime())
                val outPayloadLen = pkt.length - parsed.payloadOffset
                synchronized(channel.sendLock) {
                    runCatching {
                        channel.socket.send(
                            DatagramPacket(pkt.data, parsed.payloadOffset, outPayloadLen, destInet, parsed.destPort)
                        )
                    }
                }
            }
        } catch (_: Exception) {
            // Association ended
        } finally {
            outboundMap.values.forEach {
                activeDatagrams.remove(it.socket)
                runCatching { it.socket.close() }
            }
            outboundMap.clear()
            activeDatagrams.remove(relay)
            runCatching { relay.close() }
        }
    }

    private fun createOutboundUdpChannel(
        relay: DatagramSocket,
        relaySendLock: Any,
        clientProvider: () -> InetSocketAddress?
    ): OutboundUdpChannel {
        val sock = DatagramSocket()
        protectDatagram(sock)
        sock.soTimeout = 45_000
        activeDatagrams.add(sock)
        val channel = OutboundUdpChannel(sock)

        relayExecutor.execute {
            val buf = ByteArray(65507)
            try {
                while (running.get() && !sock.isClosed && !relay.isClosed) {
                    val pkt = DatagramPacket(buf, buf.size)
                    try {
                        sock.receive(pkt)
                    } catch (_: java.net.SocketTimeoutException) {
                        val idleMs = (System.nanoTime() - channel.lastUsed.get()) / 1_000_000L
                        if (idleMs > 90_000L) break else continue
                    }
                    channel.lastUsed.set(System.nanoTime())
                    val target = clientProvider() ?: continue
                    val framed = buildUdpHeader(
                        SocksAddress.Ip(pkt.address),
                        pkt.port,
                        pkt.data,
                        pkt.length
                    ) ?: continue
                    synchronized(relaySendLock) {
                        runCatching {
                            relay.send(DatagramPacket(framed, framed.size, target))
                        }
                    }
                }
            } catch (_: Exception) {
                // Socket closed
            } finally {
                activeDatagrams.remove(sock)
                runCatching { sock.close() }
            }
        }
        return channel
    }

    private fun copyStream(input: InputStream, output: OutputStream, destSocket: Socket) {
        val buf = ByteArray(32 * 1024)
        try {
            while (running.get()) {
                val n = input.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: IOException) {
            // Normal close / reset / timeout
        } finally {
            runCatching {
                if (!destSocket.isClosed && !destSocket.isOutputShutdown) {
                    destSocket.shutdownOutput()
                }
            }
        }
    }

    private fun sendReply(
        out: DataOutputStream,
        replyCode: Int,
        bindAddr: InetAddress = InetAddress.getByName("0.0.0.0"),
        bindPort: Int = 0
    ) {
        out.write(0x05)
        out.write(replyCode)
        out.write(0x00)
        if (bindAddr is Inet6Address) {
            out.write(0x04)
            out.write(bindAddr.address)
        } else {
            out.write(0x01)
            val bytes = bindAddr.address
            if (bytes.size == 4) out.write(bytes) else out.write(byteArrayOf(0, 0, 0, 0))
        }
        out.writeShort(bindPort)
        out.flush()
    }

    private fun readAddress(input: DataInputStream, atyp: Int): SocksAddress? = when (atyp) {
        0x01 -> {
            val b = ByteArray(4)
            input.readFully(b)
            SocksAddress.Ip(InetAddress.getByAddress(b))
        }
        0x04 -> {
            val b = ByteArray(16)
            input.readFully(b)
            SocksAddress.Ip(InetAddress.getByAddress(b))
        }
        0x03 -> {
            val len = input.readUnsignedByte()
            val b = ByteArray(len)
            input.readFully(b)
            SocksAddress.Domain(String(b, Charsets.US_ASCII))
        }
        else -> null
    }

    private class OutboundUdpChannel(
        val socket: DatagramSocket,
        val sendLock: Any = Any(),
        val lastUsed: AtomicLong = AtomicLong(System.nanoTime())
    )

    private data class UdpPacketHeader(
        val frag: Int,
        val destAddr: SocksAddress,
        val destPort: Int,
        val payloadOffset: Int
    )

    private fun parseUdpHeader(data: ByteArray, length: Int): UdpPacketHeader? {
        if (length < 10) return null
        val frag = data[2].toInt() and 0xFF
        val atyp = data[3].toInt() and 0xFF
        var off = 4
        val addr: SocksAddress = when (atyp) {
            0x01 -> {
                if (off + 4 + 2 > length) return null
                val b = data.copyOfRange(off, off + 4)
                off += 4
                SocksAddress.Ip(InetAddress.getByAddress(b))
            }
            0x04 -> {
                if (off + 16 + 2 > length) return null
                val b = data.copyOfRange(off, off + 16)
                off += 16
                SocksAddress.Ip(InetAddress.getByAddress(b))
            }
            0x03 -> {
                if (off + 1 > length) return null
                val len = data[off].toInt() and 0xFF
                off += 1
                if (off + len + 2 > length) return null
                val d = String(data, off, len, Charsets.US_ASCII)
                off += len
                SocksAddress.Domain(d)
            }
            else -> return null
        }
        val port = ((data[off].toInt() and 0xFF) shl 8) or (data[off + 1].toInt() and 0xFF)
        off += 2
        return UdpPacketHeader(frag, addr, port, off)
    }

    private fun buildUdpHeader(
        src: SocksAddress,
        srcPort: Int,
        payload: ByteArray,
        payloadLen: Int = payload.size
    ): ByteArray? {
        val out = ByteArrayOutputStream(22 + payloadLen)
        out.write(0); out.write(0); out.write(0)
        when (src) {
            is SocksAddress.Ip -> {
                val raw = src.address.address
                if (src.address is Inet4Address && raw.size == 4) {
                    out.write(0x01)
                    out.write(raw)
                } else if (src.address is Inet6Address && raw.size == 16) {
                    out.write(0x04)
                    out.write(raw)
                } else {
                    return null
                }
            }
            is SocksAddress.Domain -> {
                val b = src.host.toByteArray(Charsets.US_ASCII)
                if (b.size > 255) return null
                out.write(0x03)
                out.write(b.size)
                out.write(b)
            }
        }
        out.write((srcPort ushr 8) and 0xFF)
        out.write(srcPort and 0xFF)
        out.write(payload, 0, payloadLen)
        return out.toByteArray()
    }

    private sealed interface SocksAddress {
        fun resolve(): InetAddress?

        data class Ip(val address: InetAddress) : SocksAddress {
            override fun resolve(): InetAddress = address
        }

        data class Domain(val host: String) : SocksAddress {
            override fun resolve(): InetAddress? = runCatching { InetAddress.getByName(host) }.getOrNull()
        }
    }

    private fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
        if (a.size != b.size) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].toInt() xor b[i].toInt())
        }
        return diff == 0
    }

    private fun isVirtualTunnelIp(addr: InetAddress): Boolean {
        val b = addr.address
        if (b.size == 4) {
            // 198.18.0.0/30 or 10.111.222.0/30
            val b0 = b[0].toInt() and 0xFF
            val b1 = b[1].toInt() and 0xFF
            val b2 = b[2].toInt() and 0xFF
            val b3 = b[3].toInt() and 0xFF
            if (b0 == 198 && b1 == 18 && b2 == 0 && b3 <= 3) return true
            if (b0 == 10 && b1 == 111 && b2 == 222 && b3 <= 3) return true
        } else if (b.size == 16) {
            // fc00::/126
            val isFc00 = (b[0].toInt() and 0xFF) == 0xFC && (b[1].toInt() and 0xFF) == 0x00 &&
                (2..14).all { b[it].toInt() == 0 } && (b[15].toInt() and 0xFF) <= 3
            if (isFc00) return true
            // fd00:111:222::/126
            val isFd00 = (b[0].toInt() and 0xFF) == 0xFD && (b[1].toInt() and 0xFF) == 0x00 &&
                (b[2].toInt() and 0xFF) == 0x01 && (b[3].toInt() and 0xFF) == 0x11 &&
                (b[4].toInt() and 0xFF) == 0x02 && (b[5].toInt() and 0xFF) == 0x22 &&
                (6..14).all { b[it].toInt() == 0 } && (b[15].toInt() and 0xFF) <= 3
            if (isFd00) return true
        }
        return false
    }

    companion object {
        private const val TAG = "AdShieldSocks5"
    }
}
