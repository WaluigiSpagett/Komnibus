package app.komnibus.source.selfhosted

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.PublicationStatus
import app.komnibus.source.api.ComicSource
import app.komnibus.source.api.EntryStub
import app.komnibus.source.api.FilterList
import app.komnibus.source.api.ImageStream
import app.komnibus.source.api.PageSource
import app.komnibus.source.api.PagedResult
import app.komnibus.source.api.ProgressSyncSource
import app.komnibus.source.api.SourceCapability
import app.komnibus.source.api.WorkDetails
import app.komnibus.source.api.WorkStub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.ZoneOffset

@Serializable
internal data class KomgaPageResponse<T>(
    val content: List<T> = emptyList(),
    val last: Boolean = true,
)

@Serializable
internal data class KomgaSeriesDto(
    val id: String,
    val name: String = "",
    val deleted: Boolean = false,
    val metadata: KomgaSeriesMetadataDto = KomgaSeriesMetadataDto(),
    val booksMetadata: KomgaBooksMetadataDto = KomgaBooksMetadataDto(),
)

@Serializable
internal data class KomgaSeriesMetadataDto(
    val title: String = "",
    val summary: String = "",
    val publisher: String = "",
    val status: String = "",
    val readingDirection: String = "",
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
)

@Serializable
internal data class KomgaBooksMetadataDto(
    val authors: List<KomgaAuthorDto> = emptyList(),
    val tags: List<String> = emptyList(),
    val releaseDate: String? = null,
    val summary: String = "",
)

@Serializable
internal data class KomgaBookDto(
    val id: String,
    val name: String = "",
    val number: Int = 0,
    val deleted: Boolean = false,
    val metadata: KomgaBookMetadataDto = KomgaBookMetadataDto(),
)

@Serializable
internal data class KomgaBookMetadataDto(
    val title: String = "",
    val number: String = "",
    val numberSort: Float? = null,
    val releaseDate: String? = null,
    val authors: List<KomgaAuthorDto> = emptyList(),
)

@Serializable
internal data class KomgaAuthorDto(
    val name: String = "",
    val role: String = "",
)

@Serializable
internal data class KomgaPageDto(
    val number: Int,
    val mediaType: String = "image/jpeg",
)

@Serializable
internal data class KomgaReadProgressUpdateDto(
    val page: Int,
    val completed: Boolean,
)

/**
 * Native Komga REST v1 source supporting Basic Auth or `X-API-Key` authentication,
 * full multi-page book pagination, `booksMetadata` creator/year extraction, and automatic
 * server-side `?convert=png` transcoding for non-Android image formats (TIFF, JXL, JP2, BMP).
 */
class KomgaComicSource(
    private val config: SelfHostedServerConfig,
    private val okHttpClient: OkHttpClient,
) : ComicSource, ProgressSyncSource {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }
    private val base = normalizeBaseUrl(config.baseUrl)

    override val id: String = "${SelfHostedSourceDriver.DRIVER_ID}:komga:${config.id}"
    override val driverId: String = SelfHostedSourceDriver.DRIVER_ID
    override val name: String = config.name
    override val language: String = "all"
    override val formatHints: Set<ComicFormat> = setOf(
        ComicFormat.WESTERN_COMIC,
        ComicFormat.MANGA,
        ComicFormat.WEBTOON,
    )
    override val capabilities: Set<SourceCapability> = setOf(
        SourceCapability.SEARCH,
        SourceCapability.POPULAR,
        SourceCapability.LATEST,
        SourceCapability.AUTH,
        SourceCapability.SERIES_METADATA,
    )

    override suspend fun getPopular(page: Int): PagedResult<WorkStub> =
        fetchSeriesPage(page = page, sort = "metadata.titleSort,asc", search = null)

    override suspend fun getLatest(page: Int): PagedResult<WorkStub> =
        fetchSeriesPage(page = page, sort = "lastModified,desc", search = null)

    override suspend fun search(query: String, filters: FilterList, page: Int): PagedResult<WorkStub> =
        fetchSeriesPage(page = page, sort = "metadata.titleSort,asc", search = query)

    private suspend fun fetchSeriesPage(
        page: Int,
        sort: String,
        search: String?,
    ): PagedResult<WorkStub> = withContext(Dispatchers.IO) {
        val urlBuilder = "$base/api/v1/series".toHttpUrl().newBuilder()
            .addQueryParameter("page", (page - 1).coerceAtLeast(0).toString())
            .addQueryParameter("size", "24")
            .addQueryParameter("sort", sort)
            .addQueryParameter("deleted", "false")
        if (!search.isNullOrBlank()) {
            urlBuilder.addQueryParameter("search", search)
        }
        val body = executeString(urlBuilder.build().toString())
        val dto = json.decodeFromString<KomgaPageResponse<KomgaSeriesDto>>(body)
        PagedResult(
            items = dto.content
                .filterNot { it.deleted }
                .map { series ->
                    WorkStub(
                        sourceId = id,
                        sourceKey = series.id,
                        title = series.metadata.title.ifBlank { series.name },
                        coverUrl = seriesThumbnailUrl(series.id),
                        formatHint = series.metadata.readingDirection.toKomnibusFormat(),
                    )
                },
            hasNextPage = !dto.last,
        )
    }

    override suspend fun getWorkDetails(workKey: String): WorkDetails = withContext(Dispatchers.IO) {
        val url = "$base/api/v1/series".toHttpUrl().newBuilder()
            .addPathSegment(workKey)
            .build()
            .toString()
        val body = executeString(url)
        val series = json.decodeFromString<KomgaSeriesDto>(body)

        val writers = series.booksMetadata.authors
            .filter { it.name.isNotBlank() && it.role.lowercase() in WRITER_ROLES }
            .map { it.name.trim() }
            .distinct()
        val artists = series.booksMetadata.authors
            .filter { it.name.isNotBlank() && it.role.lowercase() in ARTIST_ROLES }
            .map { it.name.trim() }
            .distinct()
        val fallbackAuthors = if (writers.isEmpty() && artists.isEmpty()) {
            series.booksMetadata.authors.mapNotNull { it.name.trim().takeIf { n -> n.isNotEmpty() } }.distinct()
        } else {
            writers
        }
        val startYear = series.booksMetadata.releaseDate
            ?.trim()
            ?.take(4)
            ?.toIntOrNull()
            ?.takeIf { it in 1900..2100 }
        val mergedGenres = (series.metadata.genres + series.metadata.tags + series.booksMetadata.tags)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()

        WorkDetails(
            sourceId = id,
            sourceKey = series.id,
            title = series.metadata.title.ifBlank { series.name },
            coverUrl = seriesThumbnailUrl(series.id),
            summary = series.metadata.summary.ifBlank { series.booksMetadata.summary }.ifBlank { null },
            publisher = series.metadata.publisher.ifBlank { null },
            startYear = startYear,
            authors = fallbackAuthors,
            artists = artists,
            genres = mergedGenres,
            status = when (series.metadata.status.uppercase()) {
                "ONGOING" -> PublicationStatus.ONGOING
                "ENDED" -> PublicationStatus.COMPLETED
                "HIATUS" -> PublicationStatus.HIATUS
                "ABANDONED" -> PublicationStatus.CANCELLED
                else -> PublicationStatus.UNKNOWN
            },
            formatHint = series.metadata.readingDirection.toKomnibusFormat(),
        )
    }

    override suspend fun getEntries(workKey: String): List<EntryStub> = withContext(Dispatchers.IO) {
        val allEntries = mutableListOf<EntryStub>()
        var page = 0
        while (page < MAX_BOOK_PAGES) {
            val url = "$base/api/v1/series".toHttpUrl().newBuilder()
                .addPathSegment(workKey)
                .addPathSegment("books")
                .addQueryParameter("page", page.toString())
                .addQueryParameter("size", BOOKS_PAGE_SIZE.toString())
                .addQueryParameter("sort", "metadata.numberSort,asc")
                .addQueryParameter("deleted", "false")
                .build()
                .toString()
            val body = executeString(url)
            val dto = json.decodeFromString<KomgaPageResponse<KomgaBookDto>>(body)
            dto.content
                .filterNot { it.deleted }
                .forEach { book ->
                    allEntries += EntryStub(
                        sourceKey = book.id,
                        title = book.metadata.title.ifBlank { book.name },
                        number = book.metadata.numberSort ?: book.metadata.number.toFloatOrNull() ?: book.number.toFloat(),
                        type = EntryType.ISSUE,
                        publishedAtEpochMs = parseIsoDateToEpochMs(book.metadata.releaseDate),
                    )
                }
            if (dto.last || dto.content.isEmpty()) break
            page++
        }
        allEntries
    }

    override suspend fun getPageList(entryKey: String): List<PageSource> = withContext(Dispatchers.IO) {
        val pagesUrl = "$base/api/v1/books".toHttpUrl().newBuilder()
            .addPathSegment(entryKey)
            .addPathSegment("pages")
            .build()
        val body = executeString(pagesUrl.toString())
        val pages = json.decodeFromString<List<KomgaPageDto>>(body)
        pages.mapIndexed { idx, p ->
            val imgBuilder = pagesUrl.newBuilder()
                .addPathSegment(p.number.toString())
            if (needsPngConversion(p.mediaType)) {
                imgBuilder.addQueryParameter("convert", "png")
            }
            PageSource(
                index = idx,
                imageUrl = imgBuilder.build().toString(),
                headers = authHeaders(),
            )
        }
    }

    override suspend fun fetchPageStream(page: PageSource): ImageStream = withContext(Dispatchers.IO) {
        val url = page.imageUrl ?: throw IllegalArgumentException("Komga page missing imageUrl")
        val req = buildRequest(url, acceptJson = false)
        okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "Komga HTTP ${resp.code} for $url" }
            val bytes = resp.body?.bytes() ?: ByteArray(0)
            ImageStream(
                stream = ByteArrayInputStream(bytes),
                mimeType = resp.header("Content-Type"),
                contentLength = bytes.size.toLong(),
            )
        }
    }

    override suspend fun syncReadProgress(
        entryKey: String,
        pageIndex: Int,
        totalPages: Int,
        isCompleted: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val oneBasedPage = (pageIndex + 1).coerceIn(1, maxOf(1, totalPages))
            val url = "$base/api/v1/books".toHttpUrl().newBuilder()
                .addPathSegment(entryKey)
                .addPathSegment("read-progress")
                .build()
                .toString()
            val payload = json.encodeToString(
                KomgaReadProgressUpdateDto.serializer(),
                KomgaReadProgressUpdateDto(page = oneBasedPage, completed = isCompleted),
            )
            val body = payload.toRequestBody("application/json; charset=utf-8".toMediaType())
            val reqBuilder = Request.Builder().url(url).patch(body)
            if (isSameOrigin(url)) {
                authHeaders().forEach { (k, v) -> reqBuilder.header(k, v) }
            }
            okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                check(resp.isSuccessful) { "Komga progress sync HTTP ${resp.code}" }
            }
        }
    }

    private fun seriesThumbnailUrl(seriesId: String): String =
        "$base/api/v1/series".toHttpUrl().newBuilder()
            .addPathSegment(seriesId)
            .addPathSegment("thumbnail")
            .build()
            .toString()

    private fun executeString(url: String): String {
        okHttpClient.newCall(buildRequest(url, acceptJson = true)).execute().use { resp ->
            check(resp.isSuccessful) { "Komga HTTP ${resp.code} for $url" }
            return resp.body?.string().orEmpty()
        }
    }

    private fun isSameOrigin(targetUrl: String): Boolean {
        val baseUrl = base.toHttpUrlOrNull() ?: return false
        val target = targetUrl.toHttpUrlOrNull() ?: return false
        return baseUrl.scheme.equals(target.scheme, ignoreCase = true) &&
            baseUrl.host.equals(target.host, ignoreCase = true) &&
            baseUrl.port == target.port
    }

    private fun authHeaders(): Map<String, String> = buildMap {
        val secret = config.passwordOrApiKey?.takeIf { it.isNotBlank() } ?: return@buildMap
        val user = config.username?.takeIf { it.isNotBlank() }
        if (user != null) {
            put("Authorization", Credentials.basic(user, secret))
        } else {
            put("X-API-Key", secret)
        }
    }

    private fun buildRequest(url: String, acceptJson: Boolean = true): Request {
        val builder = Request.Builder().url(url)
        if (acceptJson) builder.header("Accept", "application/json")
        if (isSameOrigin(url)) {
            authHeaders().forEach { (k, v) -> builder.header(k, v) }
        }
        return builder.build()
    }

    companion object {
        private const val BOOKS_PAGE_SIZE = 500
        private const val MAX_BOOK_PAGES = 50

        private val NATIVE_ANDROID_IMAGE_TYPES = setOf(
            "image/jpeg",
            "image/jpg",
            "image/png",
            "image/webp",
            "image/gif",
        )

        private val WRITER_ROLES = setOf("writer", "author", "story", "script")
        private val ARTIST_ROLES = setOf("penciller", "penciler", "inker", "colorist", "cover", "letterer", "artist", "illustrator")

        internal fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            return if (trimmed.endsWith("/api/v1", ignoreCase = true)) {
                trimmed.dropLast("/api/v1".length).trimEnd('/')
            } else {
                trimmed
            }
        }

        internal fun needsPngConversion(mediaType: String): Boolean {
            val normalized = mediaType.substringBefore(';').trim().lowercase()
            if (normalized.isEmpty()) return false
            return normalized !in NATIVE_ANDROID_IMAGE_TYPES
        }

        private fun parseIsoDateToEpochMs(raw: String?): Long? {
            val text = raw?.trim()?.take(10) ?: return null
            return runCatching {
                LocalDate.parse(text).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrNull()
        }
    }
}

private fun String.toKomnibusFormat(): ComicFormat = when (uppercase()) {
    "RIGHT_TO_LEFT" -> ComicFormat.MANGA
    "WEBTOON", "VERTICAL" -> ComicFormat.WEBTOON
    else -> ComicFormat.WESTERN_COMIC
}
