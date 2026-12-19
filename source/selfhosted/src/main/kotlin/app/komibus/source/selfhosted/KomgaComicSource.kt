package app.komibus.source.selfhosted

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream

@Serializable
internal data class KomgaPageResponse<T>(
    val content: List<T> = emptyList(),
    val last: Boolean = true,
)

@Serializable
internal data class KomgaSeriesDto(
    val id: String,
    val name: String,
    val metadata: KomgaSeriesMetadataDto = KomgaSeriesMetadataDto(),
)

@Serializable
internal data class KomgaSeriesMetadataDto(
    val title: String = "",
    val summary: String = "",
    val publisher: String = "",
    val status: String = "",
    val readingDirection: String = "",
    val genres: List<String> = emptyList(),
)

@Serializable
internal data class KomgaBookDto(
    val id: String,
    val name: String,
    val number: Int = 0,
    val metadata: KomgaBookMetadataDto = KomgaBookMetadataDto(),
)

@Serializable
internal data class KomgaBookMetadataDto(
    val title: String = "",
    val number: String = "",
    val numberSort: Float? = null,
    val authors: List<KomgaAuthorDto> = emptyList(),
)

@Serializable
internal data class KomgaAuthorDto(
    val name: String,
    val role: String = "",
)

@Serializable
internal data class KomgaPageDto(
    val number: Int,
    val mediaType: String = "image/jpeg",
)

/**
 * Native Komga REST v1 source supporting Basic Auth or X-API-Key authentication.
 */
class KomgaComicSource(
    private val config: SelfHostedServerConfig,
    private val okHttpClient: OkHttpClient,
) : ComicSource {

    private val json = Json { ignoreUnknownKeys = true }
    private val base = config.baseUrl.trimEnd('/')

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
        if (!search.isNullOrBlank()) {
            urlBuilder.addQueryParameter("search", search)
        }
        val body = executeString(urlBuilder.build().toString())
        val dto = json.decodeFromString<KomgaPageResponse<KomgaSeriesDto>>(body)
        PagedResult(
            items = dto.content.map { series ->
                WorkStub(
                    sourceId = id,
                    sourceKey = series.id,
                    title = series.metadata.title.ifBlank { series.name },
                    coverUrl = "$base/api/v1/series/${series.id}/thumbnail",
                    formatHint = series.metadata.readingDirection.toKomibusFormat(),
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
        val thumbUrl = "$base/api/v1/series".toHttpUrl().newBuilder()
            .addPathSegment(series.id)
            .addPathSegment("thumbnail")
            .build()
            .toString()
        WorkDetails(
            sourceId = id,
            sourceKey = series.id,
            title = series.metadata.title.ifBlank { series.name },
            coverUrl = thumbUrl,
            summary = series.metadata.summary.ifBlank { null },
            publisher = series.metadata.publisher.ifBlank { null },
            genres = series.metadata.genres,
            status = when (series.metadata.status.uppercase()) {
                "ONGOING" -> PublicationStatus.ONGOING
                "ENDED" -> PublicationStatus.COMPLETED
                "HIATUS" -> PublicationStatus.HIATUS
                "ABANDONED" -> PublicationStatus.CANCELLED
                else -> PublicationStatus.UNKNOWN
            },
            formatHint = series.metadata.readingDirection.toKomibusFormat(),
        )
    }

    override suspend fun getEntries(workKey: String): List<EntryStub> = withContext(Dispatchers.IO) {
        val url = "$base/api/v1/series".toHttpUrl().newBuilder()
            .addPathSegment(workKey)
            .addPathSegment("books")
            .addQueryParameter("size", "500")
            .addQueryParameter("sort", "metadata.numberSort,asc")
            .build()
            .toString()
        val body = executeString(url)
        val dto = json.decodeFromString<KomgaPageResponse<KomgaBookDto>>(body)
        dto.content.map { book ->
            EntryStub(
                sourceKey = book.id,
                title = book.metadata.title.ifBlank { book.name },
                number = book.metadata.numberSort ?: book.metadata.number.toFloatOrNull() ?: book.number.toFloat(),
                type = EntryType.ISSUE,
            )
        }
    }

    override suspend fun getPageList(entryKey: String): List<PageSource> = withContext(Dispatchers.IO) {
        val pagesUrl = "$base/api/v1/books".toHttpUrl().newBuilder()
            .addPathSegment(entryKey)
            .addPathSegment("pages")
            .build()
        val body = executeString(pagesUrl.toString())
        val pages = json.decodeFromString<List<KomgaPageDto>>(body)
        pages.mapIndexed { idx, p ->
            val pageImgUrl = pagesUrl.newBuilder()
                .addPathSegment(p.number.toString())
                .build()
                .toString()
            PageSource(
                index = idx,
                imageUrl = pageImgUrl,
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
}

private fun String.toKomibusFormat(): ComicFormat = when (uppercase()) {
    "RIGHT_TO_LEFT" -> ComicFormat.MANGA
    "WEBTOON", "VERTICAL" -> ComicFormat.WEBTOON
    else -> ComicFormat.WESTERN_COMIC
}
