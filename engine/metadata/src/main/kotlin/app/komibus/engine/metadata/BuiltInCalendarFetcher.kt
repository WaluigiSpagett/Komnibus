package app.komibus.engine.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class AniListGraphQlResponse(
    val data: AniListDataDto? = null,
)

@Serializable
private data class AniListDataDto(
    val Page: AniListPageDto? = null,
)

@Serializable
private data class AniListPageDto(
    val media: List<AniListMediaDto> = emptyList(),
)

@Serializable
private data class AniListMediaDto(
    val id: Long = 0L,
    val title: AniListTitleDto? = null,
    val coverImage: AniListCoverDto? = null,
    val countryOfOrigin: String? = null,
    val chapters: Int? = null,
    val updatedAt: Long? = null,
)

@Serializable
private data class AniListTitleDto(
    val english: String? = null,
    val romaji: String? = null,
)

@Serializable
private data class AniListCoverDto(
    val large: String? = null,
)

/**
 * Built-in, zero-API-key live release calendar fetcher combining:
 * 1. Weekly New Comic Book Day (NCBD) Western comic drops from League of Comic Geeks
 *    (This Week's Wednesday + Next Week's Wednesday, excluding variant covers).
 * 2. Trending currently-releasing Manga & Manhwa from AniList's public GraphQL API.
 */
@Singleton
class BuiltInCalendarFetcher @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun fetchLiveReleases(today: LocalDate = LocalDate.now()): List<WeeklyReleaseDto> =
        withContext(Dispatchers.IO) {
            coroutineScope {
                val thisWednesday = computeCurrentNcbdWednesday(today)
                val nextWednesday = thisWednesday.plusWeeks(1)

                val thisWeekDeferred = async {
                    runCatching { fetchNcbdWeek(thisWednesday) }.getOrDefault(emptyList())
                }
                val nextWeekDeferred = async {
                    runCatching { fetchNcbdWeek(nextWednesday) }.getOrDefault(emptyList())
                }
                val mangaDeferred = async {
                    runCatching { fetchAniListReleasing(today) }.getOrDefault(emptyList())
                }

                (thisWeekDeferred.await() + nextWeekDeferred.await() + mangaDeferred.await())
                    .distinctBy { it.id }
            }
        }

    private fun fetchNcbdWeek(wednesday: LocalDate): List<WeeklyReleaseDto> {
        val pathDate = wednesday.format(URL_DATE_FMT)
        val isoDate = wednesday.format(ISO_DATE_FMT)
        val url = "https://leagueofcomicgeeks.com/comics/new-comics/$pathDate"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()

        val html = okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "League of Comic Geeks returned HTTP ${resp.code}" }
            resp.body?.string().orEmpty()
        }
        return parseLeagueOfComicGeeksHtml(html, releaseDateIso = isoDate)
    }

    private fun fetchAniListReleasing(today: LocalDate): List<WeeklyReleaseDto> {
        val payload = """
            {"query":"query { Page(page: 1, perPage: 35) { media(type: MANGA, status: RELEASING, sort: TRENDING_DESC, isAdult: false) { id title { english romaji } coverImage { large } countryOfOrigin chapters updatedAt } } }"}
        """.trimIndent()
        val req = Request.Builder()
            .url(ANILIST_GRAPHQL_URL)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", "Komibus/1.0")
            .header("Accept", "application/json")
            .build()

        val rawJson = okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "AniList returned HTTP ${resp.code}" }
            resp.body?.string().orEmpty()
        }
        return parseAniListResponseJson(rawJson, fallbackDateIso = today.format(ISO_DATE_FMT))
    }

    companion object {
        private const val ANILIST_GRAPHQL_URL = "https://graphql.anilist.co"
        private const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val URL_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")
        private val ISO_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
        private val ISSUE_SUFFIX_REGEX = Regex("^(.+?)\\s+#(\\d+(?:\\.\\d+)?(?:[A-Za-z])?)\\b.*$")
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * On Mon/Tue, "This Week" is the upcoming Wednesday; on Wed..Sun, it's the Wednesday that just dropped.
         */
        fun computeCurrentNcbdWednesday(today: LocalDate): LocalDate =
            when (today.dayOfWeek) {
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY ->
                    today.with(TemporalAdjusters.nextOrSame(DayOfWeek.WEDNESDAY))
                else ->
                    today.with(TemporalAdjusters.previousOrSame(DayOfWeek.WEDNESDAY))
            }

        internal fun splitSeriesAndIssue(rawTitle: String): Pair<String, String> {
            val cleaned = rawTitle.trim()
            val match = ISSUE_SUFFIX_REGEX.matchEntire(cleaned)
            return if (match != null) {
                match.groupValues[1].trim() to match.groupValues[2].trim()
            } else {
                cleaned to "1"
            }
        }

        internal fun parseLeagueOfComicGeeksHtml(
            html: String,
            releaseDateIso: String,
            maxItems: Int = 80,
        ): List<WeeklyReleaseDto> {
            if (html.isBlank()) return emptyList()
            val doc = Jsoup.parse(html)
            val rows = doc.select("ul#comic-list-issues > li.issue")
            if (rows.isEmpty()) return emptyList()

            data class ScoredRelease(val pulls: Int, val dto: WeeklyReleaseDto)

            val parsed = mutableListOf<ScoredRelease>()
            for (li in rows) {
                // Skip variant covers (data-parent != 0 or variant-collapsed class)
                val parentAttr = li.attr("data-parent").trim()
                if (parentAttr.isNotEmpty() && parentAttr != "0") continue
                if (li.hasClass("variant-collapsed")) continue

                val title = li.selectFirst(".title a")?.text()?.trim().orEmpty()
                if (title.isBlank()) continue

                val publisher = li.selectFirst(".publisher")?.text()?.trim()?.takeIf { it.isNotBlank() }
                val comicId = li.attr("data-comic").trim().ifBlank {
                    title.lowercase().replace(Regex("[^a-z0-9]+"), "-")
                }
                val pulls = li.attr("data-pulls").trim().toIntOrNull() ?: 0
                val coverUrl = li.selectFirst("img")?.let { img ->
                    img.attr("data-src").trim().takeIf { it.startsWith("http") }
                        ?: img.attr("src").trim().takeIf { it.startsWith("http") }
                }

                val (seriesTitle, issueNumber) = splitSeriesAndIssue(title)
                parsed += ScoredRelease(
                    pulls = pulls,
                    dto = WeeklyReleaseDto(
                        id = "locg-$releaseDateIso-$comicId",
                        title = title,
                        seriesTitle = seriesTitle,
                        publisher = publisher,
                        issueNumber = issueNumber,
                        releaseDateIso = releaseDateIso,
                        coverUrl = coverUrl,
                    ),
                )
            }

            return parsed
                .sortedWith(compareByDescending<ScoredRelease> { it.pulls }.thenBy { it.dto.title.lowercase() })
                .take(maxItems)
                .map { it.dto }
        }

        internal fun parseAniListResponseJson(
            rawJson: String,
            fallbackDateIso: String,
        ): List<WeeklyReleaseDto> {
            if (rawJson.isBlank()) return emptyList()
            val response = json.decodeFromString<AniListGraphQlResponse>(rawJson)
            val items = response.data?.Page?.media.orEmpty()
            return items.mapNotNull { media ->
                val english = media.title?.english?.trim()?.takeIf { it.isNotEmpty() }
                val romaji = media.title?.romaji?.trim()?.takeIf { it.isNotEmpty() }
                val displayTitle = english ?: romaji ?: return@mapNotNull null
                val aliases = listOfNotNull(romaji?.takeIf { it != displayTitle })
                val originLabel = when (media.countryOfOrigin?.uppercase()) {
                    "KR" -> "Manhwa (KR)"
                    "CN" -> "Manhua (CN)"
                    else -> "Manga (JP)"
                }
                val dateIso = media.updatedAt?.takeIf { it > 0L }?.let { epochSec ->
                    runCatching {
                        Instant.ofEpochSecond(epochSec).atZone(ZoneOffset.UTC).toLocalDate().format(ISO_DATE_FMT)
                    }.getOrNull()
                } ?: fallbackDateIso

                WeeklyReleaseDto(
                    id = "anilist-${media.id}",
                    title = displayTitle,
                    seriesTitle = displayTitle,
                    publisher = originLabel,
                    issueNumber = media.chapters?.takeIf { it > 0 }?.toString() ?: "Latest",
                    releaseDateIso = dateIso,
                    coverUrl = media.coverImage?.large?.takeIf { it.startsWith("http") },
                    aliases = aliases,
                )
            }
        }
    }
}
