package app.komnibus.engine.sync

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class ActiveWifiSyncSession(
    val qrPayload: String,
    val endpointUrl: String,
    val stop: () -> Unit,
)

/**
 * Lightweight zero-account local Wi-Fi bidirectional sync server.
 * Accepts a peer's [KomnibusSyncSnapshot] via `POST /sync?t=<token>`, merges it with the host snapshot,
 * invokes [onMerged] on the host, and returns the merged snapshot JSON to the peer.
 */
object LocalWifiSyncServer {
    const val QR_PREFIX = "komnibus://sync?url="
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodeQrPayload(endpointUrl: String): String =
        QR_PREFIX + URLEncoder.encode(endpointUrl, Charsets.UTF_8.name())

    fun parseQrEndpoint(rawQr: String): String? {
        val trimmed = rawQr.trim()
        if (trimmed.startsWith(QR_PREFIX)) {
            return URLDecoder.decode(trimmed.removePrefix(QR_PREFIX), Charsets.UTF_8.name())
                .takeIf { it.startsWith("http://") || it.startsWith("https://") }
        }
        return trimmed.takeIf { (it.startsWith("http://") || it.startsWith("https://")) && it.contains("/sync?") }
    }

    fun startOneShot(
        hostSnapshotProvider: () -> KomnibusSyncSnapshot,
        onMerged: (KomnibusSyncSnapshot) -> Unit,
        bindAddressOverride: String? = null,
    ): Result<ActiveWifiSyncSession> = runCatching {
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        val server = ServerSocket(0)
        val port = server.localPort
        val host = bindAddressOverride ?: findLocalIpv4() ?: error("Connect to a Wi-Fi network first.")
        val endpointUrl = "http://$host:$port/sync?t=$token"

        val running = AtomicBoolean(true)
        val worker = thread(isDaemon = true, name = "komnibus-wifi-sync") {
            try {
                server.soTimeout = 120_000
                while (running.get()) {
                    val socket = server.accept()
                    socket.use { client ->
                        val input = client.getInputStream().buffered(32 * 1024)
                        val out = BufferedOutputStream(client.getOutputStream())
                        val headerText = readHttpHeaders(input)
                        val requestLine = headerText.lineSequence().firstOrNull().orEmpty()
                        if (!requestLine.startsWith("POST ") || !requestLine.contains("t=$token")) {
                            out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".toByteArray())
                            out.flush()
                            return@use
                        }
                        val contentLength = headerText.lineSequence()
                            .firstOrNull { it.lowercase().startsWith("content-length:") }
                            ?.substringAfter(':')
                            ?.trim()
                            ?.toIntOrNull() ?: 0
                        val bodyBytes = input.readNBytes(contentLength.coerceIn(0, 20 * 1024 * 1024))
                        val peerSnapshot = json.decodeFromString<KomnibusSyncSnapshot>(
                            String(bodyBytes, Charsets.UTF_8),
                        ).sanitizedForRemoteSync()
                        val hostSnapshot = hostSnapshotProvider().sanitizedForRemoteSync()
                        val merged = SyncMergeEngine.merge(hostSnapshot, peerSnapshot)
                        onMerged(merged)
                        val respBytes = json.encodeToString(merged).toByteArray(Charsets.UTF_8)
                        val headers = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: application/json\r\n")
                            append("Content-Length: ${respBytes.size}\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        out.write(headers.toByteArray(Charsets.US_ASCII))
                        out.write(respBytes)
                        out.flush()
                        running.set(false)
                    }
                }
            } catch (_: Exception) {
                // Socket closed or timed out
            } finally {
                runCatching { server.close() }
            }
        }

        ActiveWifiSyncSession(
            qrPayload = encodeQrPayload(endpointUrl),
            endpointUrl = endpointUrl,
            stop = {
                running.set(false)
                runCatching { server.close() }
                worker.interrupt()
            },
        )
    }

    private fun readHttpHeaders(input: java.io.InputStream): String {
        val sb = StringBuilder()
        var prev = 0
        while (true) {
            val b = input.read()
            if (b < 0) break
            sb.append(b.toChar())
            if (sb.length >= 4 &&
                sb[sb.length - 4] == '\r' &&
                sb[sb.length - 3] == '\n' &&
                sb[sb.length - 2] == '\r' &&
                sb[sb.length - 1] == '\n'
            ) {
                break
            }
            if (sb.length > 16_384) break
            prev = b
        }
        return sb.toString()
    }

    private fun findLocalIpv4(): String? = runCatching {
        val candidates = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { iface ->
                val name = iface.name.lowercase()
                val score = when {
                    name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("ap") -> 3
                    name.startsWith("eth") -> 2
                    name.startsWith("tun") || name.startsWith("ppp") || name.startsWith("rmnet") -> 0
                    else -> 1
                }
                iface.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .filter { !it.isLoopbackAddress }
                    .map { addr -> (score * 2 + if (addr.isSiteLocalAddress) 1 else 0) to addr.hostAddress }
            }
        candidates.maxByOrNull { it.first }?.second
    }.getOrNull()
}
