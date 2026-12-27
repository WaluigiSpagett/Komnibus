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

data class ParsedWifiSyncQr(
    val endpointUrl: String,
    val sessionKey: ByteArray?,
)

data class ActiveWifiSyncSession(
    val qrPayload: String,
    val endpointUrl: String,
    val stop: () -> Unit,
    val sessionKey: ByteArray = ByteArray(0),
)

/**
 * Lightweight zero-account local Wi-Fi bidirectional sync server.
 * Accepts a peer's [KomnibusSyncSnapshot] via `POST /sync?t=<token>`, merges it with the host snapshot,
 * invokes [onMerged] on the host, and returns the merged snapshot to the peer.
 * Payloads sent with a QR-embedded AES-256-GCM session key (`&k=...`) are encrypted end-to-end
 * and may carry Notes Party tokens & cross-device sync settings directly device-to-device;
 * legacy unencrypted requests are always stripped via [KomnibusSyncSnapshot.sanitizedForRemoteSync].
 */
object LocalWifiSyncServer {
    const val QR_PREFIX = "komnibus://sync?url="
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodeQrPayload(endpointUrl: String, sessionKey: ByteArray? = null): String {
        val base = QR_PREFIX + URLEncoder.encode(endpointUrl, Charsets.UTF_8.name())
        return if (sessionKey != null && sessionKey.isNotEmpty()) {
            "$base&k=${SyncSecretCrypto.encodeKeyUrlSafe(sessionKey)}"
        } else {
            base
        }
    }

    fun parseQr(rawQr: String): ParsedWifiSyncQr? {
        val trimmed = rawQr.trim()
        if (trimmed.startsWith(QR_PREFIX)) {
            val rest = trimmed.removePrefix(QR_PREFIX)
            val keyMarker = "&k="
            val keyIdx = rest.indexOf(keyMarker)
            val encodedUrl = if (keyIdx >= 0) rest.substring(0, keyIdx) else rest
            val rawKey = if (keyIdx >= 0) rest.substring(keyIdx + keyMarker.length).substringBefore('&') else null
            val endpoint = runCatching {
                URLDecoder.decode(encodedUrl, Charsets.UTF_8.name())
            }.getOrNull()?.takeIf { it.startsWith("http://") || it.startsWith("https://") } ?: return null
            val sessionKey = rawKey?.let { SyncSecretCrypto.decodeKeyUrlSafe(it) }
            return ParsedWifiSyncQr(endpointUrl = endpoint, sessionKey = sessionKey)
        }
        return trimmed
            .takeIf { (it.startsWith("http://") || it.startsWith("https://")) && it.contains("/sync?") }
            ?.let { ParsedWifiSyncQr(endpointUrl = it, sessionKey = null) }
    }

    fun parseQrEndpoint(rawQr: String): String? = parseQr(rawQr)?.endpointUrl

    fun startOneShot(
        hostSnapshotProvider: () -> KomnibusSyncSnapshot,
        onMerged: (KomnibusSyncSnapshot) -> Unit,
        bindAddressOverride: String? = null,
    ): Result<ActiveWifiSyncSession> = runCatching {
        val token = UUID.randomUUID().toString().replace("-", "").take(16)
        val sessionKey = SyncSecretCrypto.generateSessionKey()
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
                        val isEncrypted = SyncSecretCrypto.isEncryptedPayload(bodyBytes)
                        val respBytes: ByteArray
                        val contentType: String
                        if (isEncrypted) {
                            val plainBytes = SyncSecretCrypto.decryptBytes(bodyBytes, sessionKey)
                            if (plainBytes == null) {
                                out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".toByteArray())
                                out.flush()
                                return@use
                            }
                            val peerSnapshot = json.decodeFromString<KomnibusSyncSnapshot>(
                                String(plainBytes, Charsets.UTF_8),
                            )
                            val hostSnapshot = hostSnapshotProvider()
                            val merged = SyncMergeEngine.merge(hostSnapshot, peerSnapshot)
                            onMerged(merged)
                            val mergedBytes = json.encodeToString(merged).toByteArray(Charsets.UTF_8)
                            respBytes = SyncSecretCrypto.encryptBytes(mergedBytes, sessionKey)
                            contentType = "application/octet-stream"
                        } else {
                            val peerSnapshot = json.decodeFromString<KomnibusSyncSnapshot>(
                                String(bodyBytes, Charsets.UTF_8),
                            ).sanitizedForRemoteSync()
                            val hostSnapshot = hostSnapshotProvider().sanitizedForRemoteSync()
                            val merged = SyncMergeEngine.merge(hostSnapshot, peerSnapshot)
                            onMerged(merged)
                            respBytes = json.encodeToString(merged).toByteArray(Charsets.UTF_8)
                            contentType = "application/json"
                        }
                        val headers = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: $contentType\r\n")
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
            qrPayload = encodeQrPayload(endpointUrl, sessionKey),
            endpointUrl = endpointUrl,
            stop = {
                running.set(false)
                runCatching { server.close() }
                worker.interrupt()
            },
            sessionKey = sessionKey,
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
