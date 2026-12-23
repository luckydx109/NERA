package com.adshield.app.network.doh

import com.adshield.app.filtering.dns.DnsPacket
import com.adshield.app.filtering.engine.UpstreamDnsClient
import com.adshield.app.network.upstream.DnsProtocol
import com.adshield.app.network.upstream.DnsProviderConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

enum class ResolverHealth {
    IDLE,
    HEALTHY,
    DEGRADED,
    ERROR
}

data class ResolverStatus(
    val health: ResolverHealth = ResolverHealth.IDLE,
    val lastLatencyMs: Long = 0L,
    val consecutiveFailures: Int = 0,
    val totalFailures: Long = 0L,
    val lastError: String? = null,
    val activeProviderName: String = "",
    val activeProtocol: DnsProtocol = DnsProtocol.DOH
)

/**
 * Upstream DNS client supporting:
 * - DNS-over-HTTPS (RFC 8484 POST application/dns-message)
 * - DNS-over-TLS (RFC 7858 TLS over TCP/853 with strict hostname verification & SNI)
 * - Standard UDP/TCP DNS (when explicitly chosen or for Fail-Open emergency fallback)
 *
 * Uses static bootstrap IPs for built-in providers and VpnService.protect() on all
 * sockets to guarantee zero routing loops.
 */
class MultiProtocolUpstreamClient(
    private val provider: DnsProviderConfig,
    private val protocol: DnsProtocol,
    private val socketProtector: ((Socket) -> Boolean)? = null,
    private val datagramProtector: ((DatagramSocket) -> Boolean)? = null,
    private val systemDnsServersProvider: () -> List<InetAddress> = { emptyList() },
    private val statusSink: MutableStateFlow<ResolverStatus>? = null
) : UpstreamDnsClient {

    private val dnsMessageMediaType = "application/dns-message".toMediaType()
    private val sslSocketFactory: SSLSocketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory

    private val okHttpClient: OkHttpClient by lazy {
        val dispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 16
        }
        val builder = OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(okhttp3.ConnectionPool(8, 60, TimeUnit.SECONDS))
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .callTimeout(4, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .dns(bootstrapDns())
        if (socketProtector != null) {
            builder.socketFactory(ProtectedSocketFactory(socketProtector))
        }
        builder.build()
    }

    override suspend fun resolve(queryBytes: ByteArray, isTcp: Boolean): ByteArray? =
        withContext(Dispatchers.IO) {
            val startNs = System.nanoTime()
            val result = when (protocol) {
                DnsProtocol.DOH -> resolveDoH(queryBytes)
                DnsProtocol.DOT -> resolveDoT(queryBytes)
                DnsProtocol.UDP -> resolvePlain(queryBytes, isTcp)
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            if (result != null) {
                reportSuccess(elapsedMs)
            } else {
                reportFailure("Upstream ${protocol.name} query failed for ${provider.name}")
            }
            result
        }

    override suspend fun resolveFallback(queryBytes: ByteArray): ByteArray? =
        withContext(Dispatchers.IO) {
            // Try provider's direct IPs first, then underlying system DNS servers (Fail-Open).
            val candidates = buildList {
                provider.ipv4Addresses.forEach { runCatching { add(InetAddress.getByName(it)) } }
                provider.ipv6Addresses.forEach { runCatching { add(InetAddress.getByName(it)) } }
                addAll(systemDnsServersProvider())
            }.distinct()

            for (addr in candidates.take(4)) {
                val resp = sendUdpQuery(addr, 53, queryBytes, timeoutMs = 2500)
                if (resp != null) return@withContext resp
            }
            null
        }

    private fun resolveDoH(queryBytes: ByteArray): ByteArray? {
        val request = Request.Builder()
            .url(provider.dohUrl)
            .header("Accept", "application/dns-message")
            .header("User-Agent", "NERA")
            .post(queryBytes.toRequestBody(dnsMessageMediaType))
            .build()

        repeat(2) { attempt ->
            try {
                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (attempt == 1) reportFailure("HTTP ${response.code} from ${provider.name}")
                        return@use
                    }
                    val body = response.body?.bytes()
                    if (body != null && body.size in DnsPacket.HEADER_SIZE..DnsPacket.MAX_TCP_SIZE) {
                        return body
                    }
                }
            } catch (e: Exception) {
                if (attempt == 1) reportFailure(e.message ?: "DoH connection error")
            }
        }
        return null
    }

    private fun resolveDoT(queryBytes: ByteArray): ByteArray? {
        val host = provider.dotHostname
        if (host.isBlank()) return null

        val addresses = bootstrapAddresses(host)
        if (addresses.isEmpty()) return null

        for (addr in addresses.take(3)) {
            var rawSocket: Socket? = null
            var tlsSocket: SSLSocket? = null
            try {
                rawSocket = Socket()
                socketProtector?.invoke(rawSocket)
                rawSocket.soTimeout = 3500
                rawSocket.connect(InetSocketAddress(addr, 853), 3500)

                tlsSocket = sslSocketFactory.createSocket(rawSocket, host, 853, true) as SSLSocket
                tlsSocket.soTimeout = 3500
                val params: SSLParameters = tlsSocket.sslParameters
                params.endpointIdentificationAlgorithm = "HTTPS" // Strict hostname verification
                params.serverNames = listOf(SNIHostName(host))
                tlsSocket.sslParameters = params
                tlsSocket.startHandshake()

                val out = DataOutputStream(tlsSocket.getOutputStream())
                out.writeShort(queryBytes.size)
                out.write(queryBytes)
                out.flush()

                val input = DataInputStream(tlsSocket.getInputStream())
                val respLen = input.readUnsignedShort()
                if (respLen < DnsPacket.HEADER_SIZE || respLen > DnsPacket.MAX_TCP_SIZE) {
                    continue
                }
                val resp = ByteArray(respLen)
                input.readFully(resp)
                return resp
            } catch (_: Exception) {
                // Try next bootstrap address
            } finally {
                runCatching { tlsSocket?.close() }
                runCatching { rawSocket?.close() }
            }
        }
        return null
    }

    private fun resolvePlain(queryBytes: ByteArray, isTcp: Boolean): ByteArray? {
        val candidates = buildList {
            provider.ipv4Addresses.forEach { runCatching { add(InetAddress.getByName(it)) } }
            provider.ipv6Addresses.forEach { runCatching { add(InetAddress.getByName(it)) } }
        }
        for (addr in candidates.take(4)) {
            val resp = if (isTcp) {
                sendTcpQuery(addr, 53, queryBytes, timeoutMs = 3000)
            } else {
                sendUdpQuery(addr, 53, queryBytes, timeoutMs = 2500)
            }
            if (resp != null) return resp
        }
        return null
    }

    private fun sendUdpQuery(address: InetAddress, port: Int, query: ByteArray, timeoutMs: Int): ByteArray? {
        return try {
            DatagramSocket().use { socket ->
                datagramProtector?.invoke(socket)
                socket.soTimeout = timeoutMs
                socket.send(DatagramPacket(query, query.size, address, port))
                val buf = ByteArray(DnsPacket.MAX_UDP_SIZE)
                val packet = DatagramPacket(buf, buf.size)
                socket.receive(packet)
                if (packet.length < DnsPacket.HEADER_SIZE) null else buf.copyOf(packet.length)
            }
        } catch (_: SocketTimeoutException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun sendTcpQuery(address: InetAddress, port: Int, query: ByteArray, timeoutMs: Int): ByteArray? {
        return try {
            Socket().use { socket ->
                socketProtector?.invoke(socket)
                socket.soTimeout = timeoutMs
                socket.connect(InetSocketAddress(address, port), timeoutMs)
                val out = DataOutputStream(socket.getOutputStream())
                out.writeShort(query.size)
                out.write(query)
                out.flush()
                val input = DataInputStream(socket.getInputStream())
                val len = input.readUnsignedShort()
                if (len < DnsPacket.HEADER_SIZE || len > DnsPacket.MAX_TCP_SIZE) return null
                val resp = ByteArray(len)
                input.readFully(resp)
                resp
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun bootstrapDns(): Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val resolved = bootstrapAddresses(hostname)
            return if (resolved.isNotEmpty()) resolved else Dns.SYSTEM.lookup(hostname)
        }
    }

    private fun bootstrapAddresses(hostname: String): List<InetAddress> {
        val staticAddrs = buildList {
            if (hostname.equals(provider.dotHostname, ignoreCase = true) ||
                provider.dohUrl.contains(hostname, ignoreCase = true)
            ) {
                // Always prefer IPv4 first so IPv4-only mobile/Wi-Fi networks never stall.
                provider.ipv4Addresses.forEach { runCatching { add(InetAddress.getByName(it)) } }
                provider.ipv6Addresses.forEach { runCatching { add(InetAddress.getByName(it)) } }
            }
        }
        if (staticAddrs.isNotEmpty()) return staticAddrs

        // Custom DoH hostname: resolve via protected UDP query to underlying system DNS (or Quad9 bootstrap)
        val resolvers = systemDnsServersProvider().ifEmpty {
            listOfNotNull(
                runCatching { InetAddress.getByName("9.9.9.9") }.getOrNull(),
                runCatching { InetAddress.getByName("1.1.1.1") }.getOrNull()
            )
        }
        for (resolver in resolvers.take(2)) {
            val aAddrs = queryARecordsViaUdp(resolver, hostname)
            if (aAddrs.isNotEmpty()) return aAddrs
        }
        return emptyList()
    }

    private fun queryARecordsViaUdp(resolver: InetAddress, hostname: String): List<InetAddress> {
        val query = buildMinimalAQuery(hostname) ?: return emptyList()
        val resp = sendUdpQuery(resolver, 53, query, timeoutMs = 2000) ?: return emptyList()
        return parseARecordIps(resp)
    }

    private fun buildMinimalAQuery(hostname: String): ByteArray? {
        val labels = hostname.trimEnd('.').split('.')
        if (labels.isEmpty()) return null
        val out = java.io.ByteArrayOutputStream(64)
        out.write(0x41)
        out.write(0x53)
        out.write(0x01)
        out.write(0x00) // RD=1
        out.write(0x00)
        out.write(0x01) // QDCOUNT=1
        repeat(6) { out.write(0x00) }
        for (label in labels) {
            val b = label.toByteArray(Charsets.US_ASCII)
            if (b.isEmpty() || b.size > 63) return null
            out.write(b.size)
            out.write(b)
        }
        out.write(0)
        out.write(0); out.write(DnsPacket.TYPE_A)
        out.write(0); out.write(DnsPacket.CLASS_IN)
        return out.toByteArray()
    }

    private fun parseARecordIps(response: ByteArray): List<InetAddress> {
        if (response.size < DnsPacket.HEADER_SIZE) return emptyList()
        if (DnsPacket.getRcode(response) != DnsPacket.RCODE_NOERROR) return emptyList()
        val qdCount = DnsPacket.readU16(response, 4)
        val anCount = DnsPacket.readU16(response, 6)
        var offset = DnsPacket.HEADER_SIZE
        repeat(qdCount) {
            val q = DnsPacket.parseQuestion(response, response.size, offset) ?: return emptyList()
            offset = q.endOffset
        }
        val result = ArrayList<InetAddress>()
        repeat(anCount.coerceAtMost(16)) {
            val (_, next) = DnsPacket.readDomainName(response, response.size, offset) ?: return result
            if (next + 10 > response.size) return result
            val rrType = DnsPacket.readU16(response, next)
            val rdLen = DnsPacket.readU16(response, next + 8)
            val dataStart = next + 10
            if (dataStart + rdLen > response.size) return result
            if (rrType == DnsPacket.TYPE_A && rdLen == 4) {
                runCatching {
                    result.add(InetAddress.getByAddress(response.copyOfRange(dataStart, dataStart + 4)))
                }
            }
            offset = dataStart + rdLen
        }
        return result
    }

    private fun reportSuccess(latencyMs: Long) {
        statusSink?.let { sink ->
            sink.value = sink.value.copy(
                health = ResolverHealth.HEALTHY,
                lastLatencyMs = latencyMs,
                consecutiveFailures = 0,
                lastError = null,
                activeProviderName = provider.name,
                activeProtocol = protocol
            )
        }
    }

    private fun reportFailure(error: String) {
        statusSink?.let { sink ->
            val prev = sink.value
            val streak = prev.consecutiveFailures + 1
            sink.value = prev.copy(
                health = if (streak >= 3) ResolverHealth.ERROR else ResolverHealth.DEGRADED,
                consecutiveFailures = streak,
                totalFailures = prev.totalFailures + 1,
                lastError = error.take(120),
                activeProviderName = provider.name,
                activeProtocol = protocol
            )
        }
    }

    fun close() {
        runCatching {
            okHttpClient.dispatcher.executorService.shutdown()
            okHttpClient.connectionPool.evictAll()
        }
    }

    /**
     * Wraps the default SocketFactory so every TCP/TLS socket opened by OkHttp calls
     * VpnService.protect() before connecting.
     */
    private class ProtectedSocketFactory(
        private val protector: (Socket) -> Boolean
    ) : SocketFactory() {
        private val delegate = getDefault()

        private fun protect(socket: Socket): Socket {
            protector(socket)
            return socket
        }

        override fun createSocket(): Socket = protect(delegate.createSocket())
        override fun createSocket(host: String, port: Int): Socket =
            protect(delegate.createSocket(host, port))
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            protect(delegate.createSocket(host, port, localHost, localPort))
        override fun createSocket(host: InetAddress, port: Int): Socket =
            protect(delegate.createSocket(host, port))
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
            protect(delegate.createSocket(address, port, localAddress, localPort))
    }

    companion object {
        private val _globalStatus = MutableStateFlow(ResolverStatus())
        val globalStatus: StateFlow<ResolverStatus> = _globalStatus.asStateFlow()

        fun mutableStatusFlow(): MutableStateFlow<ResolverStatus> = _globalStatus

        /**
         * Performs a quick connectivity probe to verify a configured resolver endpoint.
         */
        suspend fun testResolver(provider: DnsProviderConfig, protocol: DnsProtocol): Result<Long> {
            val query = byteArrayOf(
                0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
                0x07, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
                'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
                0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0x00,
                0x00, 0x01, 0x00, 0x01
            )
            val client = MultiProtocolUpstreamClient(provider = provider, protocol = protocol)
            return try {
                val start = System.nanoTime()
                val resp = client.resolve(query, isTcp = false)
                val ms = ((System.nanoTime() - start) / 1_000_000L).coerceAtLeast(1L)
                if (resp != null && resp.size >= DnsPacket.HEADER_SIZE) {
                    Result.success(ms)
                } else {
                    Result.failure(IllegalStateException("No valid DNS response from ${provider.name}"))
                }
            } finally {
                client.close()
            }
        }
    }
}
