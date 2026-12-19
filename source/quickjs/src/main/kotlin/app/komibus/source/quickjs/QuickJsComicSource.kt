package app.komibus.source.quickjs

import app.komibus.core.model.ComicFormat
import app.komibus.core.model.EntryType
import app.komibus.source.api.ComicSource
import app.komibus.source.api.EntryStub
import app.komibus.source.api.FilterList
import app.komibus.source.api.ImageStream
import app.komibus.source.api.PageSource
import app.komibus.source.api.PagedResult
import app.komibus.source.api.SourceCapability
import app.komibus.source.api.WorkDetails
import app.komibus.source.api.WorkStub
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.function
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Capability-sandboxed QuickJS execution wrapper for a single JS comic plugin.
 * Plugins have zero OS/filesystem access and communicate solely through host bridges
 * (`hostHttpGet`, `hostHtmlSelect`, `hostStorageGet`, `hostStorageSet`).
 */
class QuickJsComicSource(
    val manifest: QuickJsManifestDto,
    private val scriptSource: String,
    private val okHttpClient: OkHttpClient,
    private val httpFetcher: (url: String, headers: Map<String, String>) -> JsHttpResponseDto = { url, headers ->
        defaultHttpGet(okHttpClient, url, headers)
    },
) : ComicSource {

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
        val req = Request.Builder().url(url).apply {
            page.headers.forEach { (k, v) -> header(k, v) }
        }.build()
        okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "QuickJS page HTTP ${resp.code} for $url" }
            val bytes = resp.body?.bytes() ?: ByteArray(0)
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
                QuickJs.create(Dispatchers.IO).use { qjs ->
                    qjs.memoryLimit = 32L * 1024L * 1024L
                    qjs.maxStackSize = 512L * 1024L
                    installHostBridge(qjs)

                    qjs.evaluate<Any?>(scriptSource, "${manifest.id}.js")
                    val callExpr = """
                        (function() {
                            const plugin = globalThis.komibusPlugin;
                            const fn = plugin && plugin.$methodName;
                            if (typeof fn !== "function") {
                                throw new Error("Plugin '${manifest.id}' does not implement $methodName()");
                            }
                            const res = fn.call(plugin${if (jsArgLiterals.isEmpty()) "" else ", " + jsArgLiterals.joinToString(",")});
                            return typeof res === "string" ? res : JSON.stringify(res);
                        })();
                    """.trimIndent()
                    qjs.evaluate<String>(callExpr, "${manifest.id}_call_$methodName.js")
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
            val key = args.getOrNull(0)?.toString().orEmpty()
            val value = args.getOrNull(1)?.toString().orEmpty()
            pluginStorage[key] = value
            true
        }
    }

    companion object {
        suspend fun inspectManifest(scriptSource: String): QuickJsManifestDto = withContext(Dispatchers.IO) {
            val json = Json { ignoreUnknownKeys = true }
            QuickJs.create(Dispatchers.IO).use { qjs ->
                qjs.memoryLimit = 16L * 1024L * 1024L
                qjs.maxStackSize = 256L * 1024L
                qjs.evaluate<Any?>(scriptSource, "inspect_manifest.js")
                val raw = qjs.evaluate<String>(
                    "JSON.stringify(globalThis.komibusPlugin.manifest)",
                    "read_manifest.js",
                )
                json.decodeFromString<QuickJsManifestDto>(raw)
            }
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
                return JsHttpResponseDto(
                    status = resp.code,
                    body = resp.body?.string().orEmpty(),
                    finalUrl = resp.request.url.toString(),
                )
            }
        }
    }
}
