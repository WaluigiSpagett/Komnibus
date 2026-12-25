package app.komnibus.source.selfhosted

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Generic OPDS 1.2 + OPDS-PSE (Page Streaming Extension) source supporting Kavita, Ubooquity, Calibre-Web, etc.
 */
class OpdsComicSource(
    private val config: SelfHostedServerConfig,
    private val okHttpClient: OkHttpClient,
) : ComicSource {

    override val id: String = "${SelfHostedSourceDriver.DRIVER_ID}:opds:${config.id}"
    override val driverId: String = SelfHostedSourceDriver.DRIVER_ID
    override val name: String = config.name
    override val language: String = "all"
    override val formatHints: Set<ComicFormat> = setOf(
        ComicFormat.WESTERN_COMIC,
        ComicFormat.MANGA,
        ComicFormat.WEBTOON,
    )
    override val capabilities: Set<SourceCapability> = setOf(
        SourceCapability.POPULAR,
        SourceCapability.LATEST,
        SourceCapability.SEARCH,
        SourceCapability.AUTH,
    )

    private val leafEntriesByKey = ConcurrentHashMap<String, OpdsEntry>()
    private val pageUrlsByFeed = ConcurrentHashMap<String, ConcurrentHashMap<Int, String>>()

    override suspend fun getPopular(page: Int): PagedResult<WorkStub> = fetchCatalogPage("popular", page)
    override suspend fun getLatest(page: Int): PagedResult<WorkStub> = fetchCatalogPage("latest", page)
    override suspend fun search(query: String, filters: FilterList, page: Int): PagedResult<WorkStub> {
        if (page > 1) return PagedResult(emptyList(), hasNextPage = false)
        val catalog = fetchCatalogPage("search", 1)
        val needle = query.trim().lowercase()
        return catalog.copy(
            items = catalog.items.filter { it.title.lowercase().contains(needle) },
            hasNextPage = false,
        )
    }

    private suspend fun fetchCatalogPage(feedKey: String, page: Int): PagedResult<WorkStub> = withContext(Dispatchers.IO) {
        val pageMap = pageUrlsByFeed.computeIfAbsent(feedKey) { ConcurrentHashMap() }
        val url = if (page <= 1) {
            pageMap.clear()
            pageMap[1] = config.baseUrl
            config.baseUrl
        } else {
            pageMap[page] ?: return@withContext PagedResult(emptyList(), hasNextPage = false)
        }
        val feed = fetchFeed(url)
        val works = feed.entries.mapNotNull { entry ->
            val workKey = when {
                entry.navigationUrl != null -> entry.navigationUrl
                entry.pageStreamTemplateUrl != null -> {
                    val count = (entry.pageStreamCount ?: 0).coerceIn(0, 5000)
                    val key = "$LEAF_PSE_PREFIX$count::${entry.pageStreamTemplateUrl}"
                    leafEntriesByKey[key] = entry
                    key
                }
                entry.acquisitionUrl != null -> entry.acquisitionUrl
                else -> return@mapNotNull null
            }
            WorkStub(
                sourceId = id,
                sourceKey = workKey,
                title = entry.title,
                coverUrl = entry.thumbnailUrl,
            )
        }
        val nextUrl = feed.nextPageUrl?.takeIf { it.isNotBlank() && it != url }
        if (nextUrl != null) {
            pageMap[page + 1] = nextUrl
        }
        PagedResult(items = works, hasNextPage = nextUrl != null)
    }

    override suspend fun getWorkDetails(workKey: String): WorkDetails = withContext(Dispatchers.IO) {
        if (workKey.startsWith(LEAF_PSE_PREFIX)) {
            val cached = leafEntriesByKey[workKey]
            return@withContext WorkDetails(
                sourceId = id,
                sourceKey = workKey,
                title = cached?.title ?: config.name,
                coverUrl = cached?.thumbnailUrl,
                summary = cached?.summary,
                authors = cached?.authors ?: emptyList(),
            )
        }
        val feed = fetchFeed(workKey)
        WorkDetails(
            sourceId = id,
            sourceKey = workKey,
            title = feed.title,
            coverUrl = feed.entries.firstOrNull()?.thumbnailUrl,
            summary = feed.entries.firstOrNull()?.summary,
            authors = feed.entries.firstOrNull()?.authors ?: emptyList(),
        )
    }

    override suspend fun getEntries(workKey: String): List<EntryStub> = withContext(Dispatchers.IO) {
        if (workKey.startsWith(LEAF_PSE_PREFIX)) {
            val cached = leafEntriesByKey[workKey]
            val entryKey = workKey.removePrefix(LEAF_PSE_PREFIX)
            return@withContext listOf(
                EntryStub(
                    sourceKey = entryKey,
                    title = cached?.title ?: "Issue #1",
                    number = 1f,
                    type = EntryType.ISSUE,
                ),
            )
        }
        val feed = fetchFeed(workKey)
        feed.entries.mapIndexedNotNull { idx, entry ->
            val pse = entry.pageStreamTemplateUrl ?: return@mapIndexedNotNull null
            val count = entry.pageStreamCount ?: 0
            EntryStub(
                sourceKey = "$count::$pse",
                title = entry.title,
                number = (idx + 1).toFloat(),
                type = EntryType.ISSUE,
            )
        }
    }

    override suspend fun getPageList(entryKey: String): List<PageSource> {
        val sep = entryKey.indexOf("::")
        if (sep <= 0) return emptyList()
        val count = (entryKey.substring(0, sep).toIntOrNull() ?: return emptyList()).coerceIn(0, 5000)
        val template = entryKey.substring(sep + 2)
        return (0 until count).map { idx ->
            val url = template
                .replace("{pageNumber}", idx.toString())
                .replace("{maxWidth}", "2048")
            PageSource(index = idx, imageUrl = url, headers = if (isSameOrigin(url)) authHeaders() else emptyMap())
        }
    }

    override suspend fun fetchPageStream(page: PageSource): ImageStream = withContext(Dispatchers.IO) {
        val url = page.imageUrl ?: throw IllegalArgumentException("OPDS page missing imageUrl")
        okHttpClient.newCall(buildRequest(url)).execute().use { resp ->
            check(resp.isSuccessful) { "OPDS HTTP ${resp.code} for $url" }
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            ImageStream(
                stream = ByteArrayInputStream(bytes),
                mimeType = resp.header("Content-Type"),
                contentLength = bytes.size.toLong(),
            )
        }
    }

    private fun fetchFeed(url: String): OpdsFeed {
        okHttpClient.newCall(buildRequest(url)).execute().use { resp ->
            check(resp.isSuccessful) { "OPDS HTTP ${resp.code} for $url" }
            val bodyStream = resp.body?.byteStream() ?: ByteArrayInputStream(ByteArray(0))
            return OpdsParser.parse(bodyStream, url)
        }
    }

    internal fun authHeaders(): Map<String, String> = buildMap {
        val secret = config.passwordOrApiKey?.takeIf { it.isNotBlank() } ?: return@buildMap
        val user = config.username?.takeIf { it.isNotBlank() }
        if (user != null) {
            put("Authorization", Credentials.basic(user, secret))
        } else {
            put("X-API-Key", secret)
        }
    }

    private fun isSameOrigin(targetUrl: String): Boolean {
        val base = config.baseUrl.toHttpUrlOrNull() ?: return false
        val target = targetUrl.toHttpUrlOrNull() ?: return false
        return base.scheme.equals(target.scheme, ignoreCase = true) &&
            base.host.equals(target.host, ignoreCase = true) &&
            base.port == target.port
    }

    private fun buildRequest(url: String): Request {
        val builder = Request.Builder().url(url)
        if (isSameOrigin(url)) {
            authHeaders().forEach { (k, v) -> builder.header(k, v) }
        }
        return builder.build()
    }

    companion object {
        private const val LEAF_PSE_PREFIX = "pse-entry::"
    }
}
