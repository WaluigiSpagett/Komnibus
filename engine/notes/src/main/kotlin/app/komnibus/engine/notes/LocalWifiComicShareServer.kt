package app.komnibus.engine.notes

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

data class ActiveWifiComicShare(
    val shareUrl: String,
    val fileName: String,
    val stop: () -> Unit,
)

/**
 * Lightweight temporary one-shot local Wi-Fi server for handing a local `.cbz`/`.pdf`
 * directly phone-to-phone without uploading copyrighted files to any cloud server.
 */
object LocalWifiComicShareServer {

    fun startOneShot(file: File): Result<ActiveWifiComicShare> = runCatching {
        require(file.exists() && file.isFile) { "Comic file does not exist." }
        val token = UUID.randomUUID().toString().replace("-", "").take(12)
        val server = ServerSocket(0)
        val port = server.localPort
        val host = findLocalIpv4() ?: error("Connect to a Wi-Fi network first.")
        val url = "http://$host:$port/comic?t=$token"

        val running = AtomicBoolean(true)
        val worker = thread(isDaemon = true, name = "komnibus-wifi-share") {
            try {
                server.soTimeout = 120_000
                while (running.get()) {
                    val socket = server.accept()
                    socket.use { client ->
                        val reader = client.getInputStream().bufferedReader(Charsets.US_ASCII)
                        val requestLine = reader.readLine().orEmpty()
                        val out = BufferedOutputStream(client.getOutputStream())
                        if (!requestLine.contains("t=$token")) {
                            out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".toByteArray())
                            out.flush()
                            return@use
                        }
                        val safeName = file.name.replace("\"", "")
                        val headers = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: application/octet-stream\r\n")
                            append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                            append("Content-Length: ${file.length()}\r\n")
                            append("Connection: close\r\n\r\n")
                        }
                        out.write(headers.toByteArray(Charsets.US_ASCII))
                        FileInputStream(file).use { input ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val r = input.read(buf)
                                if (r < 0) break
                                out.write(buf, 0, r)
                            }
                        }
                        out.flush()
                        running.set(false)
                    }
                }
            } catch (_: Exception) {
                // Socket closed or timed out cleanly
            } finally {
                runCatching { server.close() }
            }
        }

        ActiveWifiComicShare(
            shareUrl = url,
            fileName = file.name,
            stop = {
                running.set(false)
                runCatching { server.close() }
                worker.interrupt()
            },
        )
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
