package app.komnibus.core.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Origin-scoped authentication header registry for self-hosted servers (Komga, OPDS/Kavita).
 * Allows Coil 3 thumbnail requests and shared OkHttp calls to authenticate against user-configured
 * servers while strictly restricting credentials to exact `(scheme, host, port)` matches.
 */
@Singleton
class HostAuthRegistry @Inject constructor() {

    private data class OriginKey(
        val scheme: String,
        val host: String,
        val port: Int,
    )

    private val headersByOrigin = ConcurrentHashMap<OriginKey, Map<String, String>>()

    fun replaceAll(entries: List<Pair<String, Map<String, String>>>) {
        val next = HashMap<OriginKey, Map<String, String>>(entries.size)
        for ((rawUrl, headers) in entries) {
            if (headers.isEmpty()) continue
            val origin = rawUrl.toOriginKey() ?: continue
            next[origin] = headers.toMap()
        }
        headersByOrigin.clear()
        headersByOrigin.putAll(next)
    }

    fun headersFor(url: HttpUrl): Map<String, String> {
        val key = OriginKey(
            scheme = url.scheme.lowercase(),
            host = url.host.lowercase(),
            port = url.port,
        )
        return headersByOrigin[key].orEmpty()
    }

    private fun String.toOriginKey(): OriginKey? {
        val parsed = trim().toHttpUrlOrNull() ?: return null
        return OriginKey(
            scheme = parsed.scheme.lowercase(),
            host = parsed.host.lowercase(),
            port = parsed.port,
        )
    }
}
