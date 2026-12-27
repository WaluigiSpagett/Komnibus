package app.komnibus.source.quickjs

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.EntryType
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.EntryStub
import app.komnibus.source.api.FilterList
import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
import app.komnibus.source.api.PagedResult
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.WorkDetails
import app.komnibus.source.api.WorkStub
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.function
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap

/**
 * Capability-sandboxed QuickJS execution wrapper for a single JS comic plugin.
 * Plugins have zero OS/filesystem access and communicate solely through host bridges
 * (`hostHttpGet`, `hostHtmlSelect`, `hostStorageGet`, `hostStorageSet`).
 */
class QuickJsComicSource(
    val manifest: QuickJsManifestDto,
    private val scriptSource: String,
    okHttpClient: OkHttpClient,
    httpFetcher: ((url: String, headers: Map<String, String>) -> JsHttpResponseDto)? = null,
) : ComicSource {

    private val isolatedHttpClient: OkHttpClient = sandboxedClient(okHttpClient)
    private val httpFetcher: (url: String, headers: Map<String, String>) -> JsHttpResponseDto =
        httpFetcher ?: { url, headers -> defaultHttpGet(isolatedHttpClient, url, headers) }
    private val json = Json { ignoreUnknownKeys = true }
    private val evalMutex = Mutex()
    private val pluginStorage = ConcurrentHashMap<String, String>()

    override val id: String = "${QuickJsSourceDriver.DRIVER_ID}:${manifest.id}"
    override val driverId: String = QuickJsSourceDriver.DRIVER_ID
    override val name: String = manifest.name
    override val language: String = manifest.language
    override val formatHints: Set<ComicFormat> = manifest.formats
        .mapNotNull { runCatching { ComicFormat.valueOf(it) }.getOrNull() }
        .toSet()
        .ifEmpty { setOf(ComicFormat.WESTERN_COMIC) }

    override val capabilities: Set<SourceCapability> = buildSet {
        add(SourceCapability.SEARCH)
        add(SourceCapability.POPULAR)
        if (manifest.supportsLatest) add(SourceCapability.LATEST)
        add(SourceCapability.SERIES_METADATA)
    }

    override suspend fun getPopular(page: Int): PagedResult<WorkStub> {
        val raw = invokePluginJson("getPopular", listOf(page.toString()))
        return parsePagedWorks(raw)
    }

    override suspend fun getLatest(page: Int): PagedResult<WorkStub> {
        val raw = invokePluginJson("getLatest", listOf(page.toString()))
        return parsePagedWorks(raw)
    }

    override suspend fun search(query: String, filters: FilterList, page: Int): PagedResult<WorkStub> {
        val raw = invokePluginJson("search", listOf(json.encodeToString(query), page.toString()))
        return parsePagedWorks(raw)
    }

    override suspend fun getWorkDetails(workKey: String): WorkDetails {
        val raw = invokePluginJson("getWorkDetails", listOf(json.encodeToString(workKey)))
        val dto = json.decodeFromString<JsWorkDetailsDto>(raw)
        return WorkDetails(
            sourceId = id,
            sourceKey = dto.sourceKey.ifBlank { workKey },
            title = dto.title,
            coverUrl = dto.coverUrl,
            summary = dto.summary,
            publisher = dto.publisher,
            startYear = dto.startYear,
            authors = dto.authors,
            artists = dto.artists,
            characters = dto.characters,
            genres = dto.genres,
            formatHint = dto.format?.let { runCatching { ComicFormat.valueOf(it) }.getOrNull() }
                ?: formatHints.first(),
        )
    }

    override suspend fun getEntries(workKey: String): List<EntryStub> {
        val raw = invokePluginJson("getEntries", listOf(json.encodeToString(workKey)))
        val list = json.decodeFromString<List<JsEntryStubDto>>(raw)
        return list.map { dto ->
            EntryStub(
                sourceKey = dto.sourceKey,
                title = dto.title,
                number = dto.number,
                type = dto.type?.let { runCatching { EntryType.valueOf(it) }.getOrNull() } ?: EntryType.ISSUE,
                scanlatorOrImprint = dto.scanlatorOrImprint,
                publishedAtEpochMs = dto.publishedAtEpochMs,
            )
        }
    }

    override suspend fun getPageList(entryKey: String): List<PageSource> {
        val raw = invokePluginJson("getPageList", listOf(json.encodeToString(entryKey)))
        val list = json.decodeFromString<List<JsPageSourceDto>>(raw)
        return list.map { dto ->
            PageSource(
                index = dto.index,
                imageUrl = dto.imageUrl,
                headers = dto.headers,
            )
        }
    }

    override suspend fun fetchPageStream(page: PageSource): ImageStream = withContext(Dispatchers.IO) {
        val url = page.imageUrl ?: throw IllegalArgumentException("QuickJS page missing imageUrl")
        require(url.startsWith("https://") || url.startsWith("http://")) {
            "Sandbox denied non-HTTP page URL"
        }
        val req = Request.Builder().url(url).apply {
            page.headers.forEach { (k, v) -> header(k, v) }
        }.build()
        isolatedHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "QuickJS page HTTP ${resp.code} for $url" }
            val bytes = readBoundedBytes(resp.body?.byteStream(), MAX_IMAGE_BYTES)
            ImageStream(
                stream = ByteArrayInputStream(bytes),
                mimeType = resp.header("Content-Type"),
                contentLength = bytes.size.toLong(),
            )
        }
    }

    private fun parsePagedWorks(rawJson: String): PagedResult<WorkStub> {
        val dto = json.decodeFromString<JsPagedWorksDto>(rawJson)
        return PagedResult(
            items = dto.items.map { item ->
                WorkStub(
                    sourceId = id,
                    sourceKey = item.sourceKey,
                    title = item.title,
                    coverUrl = item.coverUrl,
                    formatHint = item.format?.let { runCatching { ComicFormat.valueOf(it) }.getOrNull() }
                        ?: formatHints.first(),
                )
            },
            hasNextPage = dto.hasNextPage,
        )
    }

    private suspend fun invokePluginJson(methodName: String, jsArgLiterals: List<String>): String =
        evalMutex.withLock {
            withContext(Dispatchers.IO) {
                withTimeout(PLUGIN_EXECUTION_TIMEOUT_MS) {
                    QuickJs.create(Dispatchers.IO).use { qjs ->
                        qjs.memoryLimit = 32L * 1024L * 1024L
                        qjs.maxStackSize = 512L * 1024L
                        installHostBridge(qjs)

                        val safeIdLiteral = json.encodeToString(manifest.id)
                        qjs.evaluate<Any?>(scriptSource, "${manifest.id}.js")
                        val callExpr = """
                            (function() {
                                const plugin = globalThis.komnibusPlugin;
                                const fn = plugin && plugin.$methodName;
                                if (typeof fn !== "function") {
                                    throw new Error("Plugin " + $safeIdLiteral + " does not implement $methodName()");
                                }
                                const res = fn.call(plugin${if (jsArgLiterals.isEmpty()) "" else ", " + jsArgLiterals.joinToString(",")});
                                return typeof res === "string" ? res : JSON.stringify(res);
                            })();
                        """.trimIndent()
                        qjs.evaluate<String>(callExpr, "${manifest.id}_call_$methodName.js")
                    }
                }
            }
        }

    private fun installHostBridge(qjs: QuickJs) {
        qjs.function("hostHttpGet") { args ->
            val url = args.getOrNull(0)?.toString().orEmpty()
            require(url.startsWith("https://") || url.startsWith("http://")) {
                "Sandbox denied non-HTTP URL: $url"
            }
            val headersRaw = args.getOrNull(1)?.toString()
            val headers = if (!headersRaw.isNullOrBlank()) {
                runCatching { json.decodeFromString<Map<String, String>>(headersRaw) }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }
            json.encodeToString(httpFetcher(url, headers))
        }

        qjs.function("hostHtmlSelect") { args ->
            val html = args.getOrNull(0)?.toString().orEmpty()
            val selector = args.getOrNull(1)?.toString().orEmpty()
            val doc = Jsoup.parse(html)
            val nodes = doc.select(selector).map { el ->
                JsDomNodeDto(
                    text = el.text(),
                    html = el.html(),
                    attrs = el.attributes().asList().associate { it.key to it.value },
                )
            }
            json.encodeToString(nodes)
        }

        qjs.function("hostStorageGet") { args ->
            val key = args.getOrNull(0)?.toString().orEmpty()
            pluginStorage[key] ?: ""
        }

        qjs.function("hostStorageSet") { args ->
            val key = args.getOrNull(0)?.toString().orEmpty().take(128)
            val value = args.getOrNull(1)?.toString().orEmpty()
            if (key.isBlank() || value.length > MAX_STORAGE_VALUE_CHARS) return@function false
            if (!pluginStorage.containsKey(key) && pluginStorage.size >= MAX_STORAGE_ENTRIES) return@function false
            pluginStorage[key] = value
            true
        }
    }

    companion object {
        private const val PLUGIN_EXECUTION_TIMEOUT_MS = 15_000L
        private const val MANIFEST_TIMEOUT_MS = 5_000L
        private const val MAX_HTTP_RESPONSE_BYTES = 5 * 1024 * 1024
        private const val MAX_IMAGE_BYTES = 25 * 1024 * 1024
        private const val MAX_STORAGE_ENTRIES = 128
        private const val MAX_STORAGE_VALUE_CHARS = 8 * 1024

        suspend fun inspectManifest(scriptSource: String): QuickJsManifestDto = withContext(Dispatchers.IO) {
            withTimeout(MANIFEST_TIMEOUT_MS) {
                val json = Json { ignoreUnknownKeys = true }
                QuickJs.create(Dispatchers.IO).use { qjs ->
                    qjs.memoryLimit = 16L * 1024L * 1024L
                    qjs.maxStackSize = 256L * 1024L
                    qjs.evaluate<Any?>(scriptSource, "inspect_manifest.js")
                    val raw = qjs.evaluate<String>(
                        "JSON.stringify(globalThis.komnibusPlugin.manifest)",
                        "read_manifest.js",
                    )
                    json.decodeFromString<QuickJsManifestDto>(raw)
                }
            }
        }

        /**
         * Creates an isolated OkHttpClient for untrusted QuickJS plugins:
         * - Strips shared WebView cookies (`CookieJar.NO_COOKIES`) to prevent session hijacking
         * - Blocks loopback, link-local, and RFC1918 private LAN IPs (including after redirects) to prevent SSRF
         */
        internal fun sandboxedClient(base: OkHttpClient): OkHttpClient = base.newBuilder()
            .apply {
                interceptors().clear()
                networkInterceptors().clear()
            }
            .cache(null)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("User-Agent", "Komnibus/1.0 QuickJS")
                    .build()
                chain.proceed(req)
            }
            .cookieJar(CookieJar.NO_COOKIES)
            .dns(
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        val addresses = Dns.SYSTEM.lookup(hostname)
                        if (addresses.any { isDisallowedAddress(it) }) {
                            throw IOException("QuickJS sandbox blocked private/loopback host: $hostname")
                        }
                        return addresses
                    }
                },
            )
            .build()

        internal fun isDisallowedAddress(addr: InetAddress): Boolean =
            addr.isAnyLocalAddress ||
                addr.isLoopbackAddress ||
                addr.isLinkLocalAddress ||
                addr.isSiteLocalAddress ||
                addr.isMulticastAddress ||
                isBlockedIpv4Range(addr) ||
                isUniqueLocalIpv6(addr)

        private fun isBlockedIpv4Range(addr: InetAddress): Boolean {
            val raw = addr.address
            if (raw.size != 4) return false
            val b0 = raw[0].toInt() and 0xFF
            val b1 = raw[1].toInt() and 0xFF
            return b0 == 0 || // 0.0.0.0/8
                (b0 == 100 && b1 in 64..127) || // 100.64.0.0/10 (CGNAT / Tailscale)
                (b0 == 198 && b1 in 18..19) // 198.18.0.0/15 (benchmark/reserved)
        }

        private fun isUniqueLocalIpv6(addr: InetAddress): Boolean {
            val raw = addr.address
            return raw.size == 16 && (raw[0].toInt() and 0xFE) == 0xFC
        }

        private fun defaultHttpGet(
            client: OkHttpClient,
            url: String,
            headers: Map<String, String>,
        ): JsHttpResponseDto {
            val req = Request.Builder().url(url).apply {
                headers.forEach { (k, v) -> header(k, v) }
            }.build()
            client.newCall(req).execute().use { resp ->
                val bodyBytes = readBoundedBytes(resp.body?.byteStream(), MAX_HTTP_RESPONSE_BYTES)
                return JsHttpResponseDto(
                    status = resp.code,
                    body = bodyBytes.toString(Charsets.UTF_8),
                    finalUrl = resp.request.url.toString(),
                )
            }
        }

        private fun readBoundedBytes(stream: java.io.InputStream?, maxBytes: Int): ByteArray {
            if (stream == null) return ByteArray(0)
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw IOException("QuickJS response exceeded limit of ${maxBytes / (1024 * 1024)} MB")
                }
                out.write(buf, 0, read)
            }
            return out.toByteArray()
        }
    }
}
