package app.komibus.source.mihon

import app.komibus.core.model.ComicFormat
import app.komibus.core.model.EntryType
import app.komibus.core.model.PublicationStatus
import app.komibus.source.api.ComicSource
import app.komibus.source.api.EntryStub
import app.komibus.source.api.FilterList
import app.komibus.source.api.ImageStream
import app.komibus.source.api.PageSource
import app.komibus.source.api.PagedResult
import app.komibus.source.api.SourceCapability
import app.komibus.source.api.WorkDetails
import app.komibus.source.api.WorkStub
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import eu.kanade.tachiyomi.source.model.FilterList as MihonFilterList

/**
 * Bridges any loaded Mihon/Tachiyomi [CatalogueSource] into Komibus's unified [ComicSource].
 */
class MihonComicSourceAdapter(
    private val delegate: CatalogueSource,
    private val okHttpClient: OkHttpClient,
) : ComicSource {

    override val id: String = "${MihonSourceDriver.DRIVER_ID}:${delegate.id}"
    override val driverId: String = MihonSourceDriver.DRIVER_ID
    override val name: String = delegate.name
    override val language: String = delegate.lang
    override val formatHints: Set<ComicFormat> = setOf(
        ComicFormat.MANGA,
        ComicFormat.WESTERN_COMIC,
        ComicFormat.WEBTOON,
    )
    override val capabilities: Set<SourceCapability> = buildSet {
        add(SourceCapability.SEARCH)
        add(SourceCapability.POPULAR)
        if (delegate.supportsLatest) add(SourceCapability.LATEST)
        add(SourceCapability.SERIES_METADATA)
    }

    override suspend fun getPopular(page: Int): PagedResult<WorkStub> = withContext(Dispatchers.IO) {
        val result = delegate.fetchPopularManga(page).toBlocking().first()
        PagedResult(
            items = result.mangas.map { it.toWorkStub(id) },
            hasNextPage = result.hasNextPage,
        )
    }

    override suspend fun getLatest(page: Int): PagedResult<WorkStub> = withContext(Dispatchers.IO) {
        val result = if (delegate.supportsLatest) {
            delegate.fetchLatestUpdates(page).toBlocking().first()
        } else {
            delegate.fetchPopularManga(page).toBlocking().first()
        }
        PagedResult(
            items = result.mangas.map { it.toWorkStub(id) },
            hasNextPage = result.hasNextPage,
        )
    }

    override suspend fun search(query: String, filters: FilterList, page: Int): PagedResult<WorkStub> =
        withContext(Dispatchers.IO) {
            val result = delegate.fetchSearchManga(page, query, MihonFilterList()).toBlocking().first()
            PagedResult(
                items = result.mangas.map { it.toWorkStub(id) },
                hasNextPage = result.hasNextPage,
            )
        }

    override suspend fun getWorkDetails(workKey: String): WorkDetails = withContext(Dispatchers.IO) {
        val stub = SManga.create().apply { url = workKey }
        val details = delegate.fetchMangaDetails(stub).toBlocking().first()
        WorkDetails(
            sourceId = id,
            sourceKey = details.url.ifBlank { workKey },
            title = details.title,
            coverUrl = details.thumbnail_url,
            summary = details.description,
            authors = details.author.splitCsv(),
            artists = details.artist.splitCsv(),
            genres = details.genre.splitCsv(),
            status = when (details.status) {
                SManga.ONGOING -> PublicationStatus.ONGOING
                SManga.COMPLETED, SManga.PUBLISHING_FINISHED -> PublicationStatus.COMPLETED
                SManga.ON_HIATUS -> PublicationStatus.HIATUS
                SManga.CANCELLED -> PublicationStatus.CANCELLED
                else -> PublicationStatus.UNKNOWN
            },
            formatHint = inferFormat(details.genre.splitCsv()),
        )
    }

    override suspend fun getEntries(workKey: String): List<EntryStub> = withContext(Dispatchers.IO) {
        val stub = SManga.create().apply { url = workKey }
        val chapters = delegate.fetchChapterList(stub).toBlocking().first()
        chapters.map { ch ->
            EntryStub(
                sourceKey = ch.url,
                title = ch.name,
                number = ch.chapter_number.takeIf { it >= 0f },
                type = EntryType.CHAPTER,
                scanlatorOrImprint = ch.scanlator?.takeIf { it.isNotBlank() },
                publishedAtEpochMs = ch.date_upload.takeIf { it > 0L },
            )
        }
    }

    override suspend fun getPageList(entryKey: String): List<PageSource> = withContext(Dispatchers.IO) {
        val chapter = SChapter.create().apply { url = entryKey }
        val pages = delegate.fetchPageList(chapter).toBlocking().first()
        val httpSource = delegate as? HttpSource
        val defaultHeaders = httpSource?.headers?.toMultimap()?.mapValues { it.value.joinToString(", ") }.orEmpty()

        pages.map { page ->
            val resolvedUrl = page.imageUrl
                ?: httpSource?.let { src -> runCatching { src.fetchImageUrl(page).toBlocking().first() }.getOrNull() }
                ?: page.url
            PageSource(
                index = page.index,
                imageUrl = resolvedUrl,
                headers = defaultHeaders,
            )
        }
    }

    override suspend fun fetchPageStream(page: PageSource): ImageStream = withContext(Dispatchers.IO) {
        val httpSource = delegate as? HttpSource
        val request = if (httpSource != null && !page.imageUrl.isNullOrBlank()) {
            httpSource.imageRequest(Page(page.index, imageUrl = page.imageUrl))
        } else {
            val url = page.imageUrl ?: throw IllegalArgumentException("Mihon page missing imageUrl")
            Request.Builder().url(url).apply {
                page.headers.forEach { (k, v) -> header(k, v) }
            }.build()
        }
        val client = httpSource?.client ?: okHttpClient
        client.newCall(request).execute().use { resp ->
            check(resp.isSuccessful) { "Mihon source HTTP ${resp.code} for ${request.url}" }
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            ImageStream(
                stream = ByteArrayInputStream(bytes),
                mimeType = resp.header("Content-Type"),
                contentLength = bytes.size.toLong(),
            )
        }
    }

    private fun SManga.toWorkStub(sourceId: String): WorkStub = WorkStub(
        sourceId = sourceId,
        sourceKey = url,
        title = title,
        coverUrl = thumbnail_url,
        formatHint = inferFormat(genre.splitCsv()),
    )

    private fun String?.splitCsv(): List<String> =
        this?.split(',', ';')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    private fun inferFormat(genres: List<String>): ComicFormat {
        val lower = genres.map { it.lowercase() }
        return when {
            lower.any { it.contains("webtoon") || it.contains("long strip") || it.contains("manhwa") } -> ComicFormat.WEBTOON
            lower.any { it.contains("comic") || it.contains("superhero") || it.contains("marvel") || it.contains("dc") } -> ComicFormat.WESTERN_COMIC
            else -> ComicFormat.MANGA
        }
    }
}
