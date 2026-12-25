package app.komnibus.source.mihon

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.ComicFormatClassifier
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.PublicationStatus
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.EntryStub
import app.komnibus.source.api.FilterList
import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
import app.komnibus.source.api.PagedResult
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.WorkDetails
import app.komnibus.source.api.WorkStub
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import eu.kanade.tachiyomi.source.model.FilterList as MihonFilterList

/**
 * Bridges any loaded Mihon/Tachiyomi [CatalogueSource] into Komnibus's unified [ComicSource].
 */
class MihonComicSourceAdapter(
    private val delegate: CatalogueSource,
    private val okHttpClient: OkHttpClient,
) : ComicSource {

    private data class CachedMangaUpdate(
        val fetchedAtMs: Long,
        val details: SManga,
        val chapters: List<SChapter>,
    )

    private val workMutexes = ConcurrentHashMap<String, Mutex>()
    private val updateCache = ConcurrentHashMap<String, CachedMangaUpdate>()
    private val mangaByUrl = ConcurrentHashMap<String, SManga>()
    private val chapterByUrl = ConcurrentHashMap<String, SChapter>()
    private val pageByKey = ConcurrentHashMap<String, Page>()

    override val id: String = "${MihonSourceDriver.DRIVER_ID}:${delegate.id}"
    override val driverId: String = MihonSourceDriver.DRIVER_ID
    override val name: String = if (delegate.lang.isNotBlank() && !delegate.lang.equals("all", ignoreCase = true)) {
        "${delegate.name} (${delegate.lang.uppercase()})"
    } else {
        delegate.name
    }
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
        val result = delegate.getPopularManga(page)
        result.mangas.forEach { if (it.url.isNotBlank()) mangaByUrl[it.url] = it }
        PagedResult(
            items = result.mangas.map { it.toWorkStub(id) },
            hasNextPage = result.hasNextPage,
        )
    }

    override suspend fun getLatest(page: Int): PagedResult<WorkStub> = withContext(Dispatchers.IO) {
        val result = if (delegate.supportsLatest) {
            delegate.getLatestUpdates(page)
        } else {
            delegate.getPopularManga(page)
        }
        result.mangas.forEach { if (it.url.isNotBlank()) mangaByUrl[it.url] = it }
        PagedResult(
            items = result.mangas.map { it.toWorkStub(id) },
            hasNextPage = result.hasNextPage,
        )
    }

    override suspend fun search(query: String, filters: FilterList, page: Int): PagedResult<WorkStub> =
        withContext(Dispatchers.IO) {
            val result = delegate.getSearchManga(page, query, MihonFilterList())
            result.mangas.forEach { if (it.url.isNotBlank()) mangaByUrl[it.url] = it }
            PagedResult(
                items = result.mangas.map { it.toWorkStub(id) },
                hasNextPage = result.hasNextPage,
            )
        }

    private suspend fun fetchSerializedMangaUpdate(workKey: String): CachedMangaUpdate {
        val mutex = workMutexes.computeIfAbsent(workKey) { Mutex() }
        return mutex.withLock {
            val now = System.currentTimeMillis()
            val cached = updateCache[workKey]
            if (cached != null && now - cached.fetchedAtMs < 4_000L) {
                return@withLock cached
            }
            val stub = mangaByUrl[workKey]?.copy() ?: SManga.create().apply { url = workKey }
            val result = if (delegate is HttpSource) {
                val update = delegate.getMangaUpdate(
                    manga = stub,
                    chapters = emptyList(),
                    fetchDetails = true,
                    fetchChapters = true,
                )
                val details = update.mangaProvider?.invoke() ?: stub
                val chapters = update.chaptersProvider?.invoke() ?: emptyList()
                if (details.url.isNotBlank()) mangaByUrl[details.url] = details
                chapters.forEach { if (it.url.isNotBlank()) chapterByUrl[it.url] = it }
                CachedMangaUpdate(System.currentTimeMillis(), details, chapters)
            } else {
                val details = delegate.getMangaDetails(stub)
                val chapters = delegate.getChapterList(stub)
                if (details.url.isNotBlank()) mangaByUrl[details.url] = details
                chapters.forEach { if (it.url.isNotBlank()) chapterByUrl[it.url] = it }
                CachedMangaUpdate(
                    fetchedAtMs = System.currentTimeMillis(),
                    details = details,
                    chapters = chapters,
                )
            }
            updateCache[workKey] = result
            result
        }
    }

    override suspend fun getWorkDetails(workKey: String): WorkDetails = withContext(Dispatchers.IO) {
        val details = fetchSerializedMangaUpdate(workKey).details
        val genres = details.getGenres().ifEmpty { details.genre.splitCsv() }
        WorkDetails(
            sourceId = id,
            sourceKey = details.url.ifBlank { workKey },
            title = details.title,
            coverUrl = details.thumbnail_url,
            summary = details.description,
            authors = details.author.splitCsv(),
            artists = details.artist.splitCsv(),
            genres = genres,
            status = when (details.status) {
                SManga.ONGOING -> PublicationStatus.ONGOING
                SManga.COMPLETED, SManga.PUBLISHING_FINISHED -> PublicationStatus.COMPLETED
                SManga.ON_HIATUS -> PublicationStatus.HIATUS
                SManga.CANCELLED -> PublicationStatus.CANCELLED
                else -> PublicationStatus.UNKNOWN
            },
            formatHint = inferFormat(
                title = details.title,
                genres = genres,
                summary = details.description,
                readingMode = details.readingMode,
            ),
        )
    }

    override suspend fun getEntries(workKey: String): List<EntryStub> = withContext(Dispatchers.IO) {
        val chapters = fetchSerializedMangaUpdate(workKey).chapters
        chapters.map { ch ->
            EntryStub(
                sourceKey = ch.url,
                title = ch.name,
                number = ch.chapter_number.takeIf { it >= 0f },
                type = EntryType.CHAPTER,
                scanlatorOrImprint = ch.getScanlators().joinToString(", ").takeIf { it.isNotBlank() }
                    ?: ch.scanlator?.takeIf { it.isNotBlank() },
                publishedAtEpochMs = ch.date_upload.takeIf { it > 0L },
            )
        }
    }

    override suspend fun getPageList(entryKey: String): List<PageSource> = withContext(Dispatchers.IO) {
        val chapter = chapterByUrl[entryKey] ?: SChapter.create().apply { url = entryKey }
        val pages = delegate.getPageList(chapter)
        val httpSource = delegate as? HttpSource
        val defaultHeaders = httpSource?.headers?.toMultimap()?.mapValues { it.value.joinToString(", ") }.orEmpty()

        // Bound page cache so long reading sessions never accumulate unbounded Page instances
        if (pageByKey.size > 1_500) pageByKey.clear()

        // Always key archiveEntryPath by cacheKey so lazy imageUrl resolutions stay cached in pageByKey
        pages.map { page ->
            val cacheKey = "$entryKey#${page.index}"
            pageByKey[cacheKey] = page
            PageSource(
                index = page.index,
                imageUrl = page.imageUrl,
                archiveEntryPath = cacheKey,
                headers = defaultHeaders,
            )
        }
    }

    override suspend fun fetchPageStream(page: PageSource): ImageStream = withContext(Dispatchers.IO) {
        val httpSource = delegate as? HttpSource
        val cachedPage = page.archiveEntryPath?.let { pageByKey[it] }
        val resolvedImageUrl = page.imageUrl?.takeIf { it.isNotBlank() }
            ?: cachedPage?.imageUrl?.takeIf { it.isNotBlank() }
            ?: httpSource?.let { src ->
                val targetPage = cachedPage ?: Page(page.index, url = page.archiveEntryPath.orEmpty())
                if (targetPage.url.isNotBlank()) src.getImageUrl(targetPage) else null
            }
            ?: page.archiveEntryPath?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: throw IllegalArgumentException("Mihon page missing imageUrl")

        val request = if (httpSource != null) {
            val reqPage = cachedPage?.also { if (it.imageUrl.isNullOrBlank()) it.imageUrl = resolvedImageUrl }
                ?: Page(page.index, url = page.archiveEntryPath.orEmpty(), imageUrl = resolvedImageUrl)
            httpSource.imageRequest(reqPage)
        } else {
            Request.Builder().url(resolvedImageUrl).apply {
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
        formatHint = inferFormat(
            title = title,
            genres = getGenres().ifEmpty { genre.splitCsv() },
            summary = description,
            readingMode = readingMode,
        ),
    )

    private fun String?.splitCsv(): List<String> =
        this?.split(',', ';')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

    private fun inferFormat(
        title: String?,
        genres: List<String>,
        summary: String? = null,
        readingMode: SManga.ReadingMode? = null,
    ): ComicFormat {
        val explicit = when (readingMode) {
            SManga.ReadingMode.LongStrip -> ComicFormat.WEBTOON
            SManga.ReadingMode.LeftToRight -> ComicFormat.WESTERN_COMIC
            SManga.ReadingMode.RightToLeft -> ComicFormat.MANGA
            null -> null
        }
        val baseUrl = (delegate as? HttpSource)?.baseUrl
        return ComicFormatClassifier.classify(
            sourceName = delegate.name,
            sourceUrl = baseUrl,
            title = title,
            genres = genres,
            summary = summary,
            explicitHint = explicit,
        )
    }
}
