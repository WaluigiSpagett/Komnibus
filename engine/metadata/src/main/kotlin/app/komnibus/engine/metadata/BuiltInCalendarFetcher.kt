package app.komnibus.engine.metadata

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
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
    val startDate: AniListFuzzyDateDto? = null,
)

@Serializable
private data class AniListFuzzyDateDto(
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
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
 * 1. Solicited New Comic Book Day (NCBD) Western comic releases from FreshComics
 *    (with League of Comic Geeks fallback) across the upcoming 12 weeks, deduplicating
 *    variant covers and skipping reprints.
 * 2. Trending currently-releasing AND upcoming (`NOT_YET_RELEASED`) Manga & Manhwa from AniList GraphQL.
 */
@Singleton
class BuiltInCalendarFetcher @Inject constructor(
    private val okHttpClient: OkHttpClient,
) {
    suspend fun fetchLiveReleases(
        today: LocalDate = LocalDate.now(),
        weeksAhead: Int = 12,
    ): List<WeeklyReleaseDto> = withContext(Dispatchers.IO) {
        coroutineScope {
            val baseWednesday = computeCurrentNcbdWednesday(today)
            val semaphore = Semaphore(6)

            val comicDeferreds = (0 until weeksAhead).map { weekOffset ->
                val targetWed = baseWednesday.plusWeeks(weekOffset.toLong())
                val maxForWeek = when {
                    weekOffset < 4 -> 55
                    weekOffset < 16 -> 32
                    else -> 20
                }
                async {
                    semaphore.withPermit {
                        runCatching { fetchNcbdWeek(targetWed, maxItems = maxForWeek) }
                            .getOrDefault(emptyList())
                    }
                }
            }

            val ongoingMangaDeferred = async {
                runCatching { fetchAniListReleasing(today) }.getOrDefault(emptyList())
            }
            val upcomingMangaDeferred = async {
                runCatching { fetchAniListUpcoming(today) }.getOrDefault(emptyList())
            }

            val allComics = comicDeferreds.awaitAll().flatten()
            (allComics + ongoingMangaDeferred.await() + upcomingMangaDeferred.await())
                .distinctBy { it.id }
        }
    }

    private fun fetchNcbdWeek(wednesday: LocalDate, maxItems: Int): List<WeeklyReleaseDto> {
        val fresh = runCatching { fetchFreshComicsWeek(wednesday, maxItems) }.getOrDefault(emptyList())
        if (fresh.isNotEmpty()) return fresh
        return fetchLeagueOfComicGeeksWeek(wednesday, maxItems)
    }

    private fun fetchFreshComicsWeek(wednesday: LocalDate, maxItems: Int): List<WeeklyReleaseDto> {
        val isoDate = wednesday.format(ISO_DATE_FMT)
        val url = "https://freshcomics.us/issues/$isoDate"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()

        val html = okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        return parseFreshComicsHtml(html, releaseDateIso = isoDate, maxItems = maxItems)
    }

    private fun fetchLeagueOfComicGeeksWeek(wednesday: LocalDate, maxItems: Int): List<WeeklyReleaseDto> {
        val pathDate = wednesday.format(URL_DATE_FMT)
        val isoDate = wednesday.format(ISO_DATE_FMT)
        val url = "https://leagueofcomicgeeks.com/comics/new-comics/$pathDate"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Accept", "text/html,application/xhtml+xml")
            .build()

        val html = okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        return parseLeagueOfComicGeeksHtml(html, releaseDateIso = isoDate, maxItems = maxItems)
    }

    private fun fetchAniListReleasing(today: LocalDate): List<WeeklyReleaseDto> {
        val payload = """
            {"query":"query { Page(page: 1, perPage: 35) { media(type: MANGA, status: RELEASING, sort: TRENDING_DESC, isAdult: false) { id title { english romaji } coverImage { large } countryOfOrigin chapters updatedAt } } }"}
        """.trimIndent()
        return executeAniListQuery(payload, fallbackDateIso = today.format(ISO_DATE_FMT), preferStartDate = false)
    }

    private fun fetchAniListUpcoming(today: LocalDate): List<WeeklyReleaseDto> {
        val payload = """
            {"query":"query { Page(page: 1, perPage: 30) { media(type: MANGA, status: NOT_YET_RELEASED, sort: POPULARITY_DESC, isAdult: false) { id title { english romaji } coverImage { large } countryOfOrigin chapters startDate { year month day } } } }"}
        """.trimIndent()
        return executeAniListQuery(payload, fallbackDateIso = today.plusMonths(1).format(ISO_DATE_FMT), preferStartDate = true)
    }

    private fun executeAniListQuery(
        payload: String,
        fallbackDateIso: String,
        preferStartDate: Boolean,
    ): List<WeeklyReleaseDto> {
        val req = Request.Builder()
            .url(ANILIST_GRAPHQL_URL)
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .header("User-Agent", "Komnibus/1.0")
            .header("Accept", "application/json")
            .build()

        val rawJson = okHttpClient.newCall(req).execute().use { resp ->
            check(resp.isSuccessful) { "AniList returned HTTP ${resp.code}" }
            resp.body?.string().orEmpty()
        }
        return parseAniListResponseJson(
            rawJson = rawJson,
            fallbackDateIso = fallbackDateIso,
            preferStartDate = preferStartDate,
        )
    }

    companion object {
        private const val ANILIST_GRAPHQL_URL = "https://graphql.anilist.co"
        private const val BROWSER_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val URL_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd")
        private val ISO_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
        private val ISSUE_SUFFIX_REGEX = Regex("^(.+?)\\s+#(\\d+(?:\\.\\d+)?(?:[A-Za-z])?)\\b.*$")
        private val TRAILING_PAREN_REGEX = Regex("\\s*\\(([^()]+)\\)\\s*$")
        private val VARIANT_TAG_REGEX = Regex(
            "(cover|variant|printing|incentive|foil|virgin|sketch|homage|ratio|card\\s*stock|connecting|blank|b&w|raw\\s*art|1:\\d+)",
            RegexOption.IGNORE_CASE,
        )
        private val REPRINT_PRINTING_REGEX = Regex(
            "\\b(2nd|3rd|4th|5th|second|third|fourth)\\s+printing\\b|\\breprint\\b",
            RegexOption.IGNORE_CASE,
        )
        private val json = Json { ignoreUnknownKeys = true }

        internal fun stripVariantSuffix(rawTitle: String): String {
            var current = rawTitle.trim()
            while (true) {
                val match = TRAILING_PAREN_REGEX.find(current) ?: break
                val inner = match.groupValues[1]
                if (!VARIANT_TAG_REGEX.containsMatchIn(inner)) break
                current = current.removeRange(match.range).trim()
            }
            return current
        }

        internal fun isVariantOrReprintTitle(rawTitle: String): Boolean {
            val lower = rawTitle.lowercase()
            return Regex("\\b1:\\d+\\b").containsMatchIn(lower) ||
                lower.contains("variant") ||
                lower.contains("b&w") ||
                lower.contains("blank") ||
                lower.contains("raw art") ||
                lower.contains("incentive") ||
                lower.contains("foil") ||
                lower.contains("homage") ||
                lower.contains("card stock") ||
                lower.contains("connecting cover") ||
                REPRINT_PRINTING_REGEX.containsMatchIn(lower)
        }

        internal fun parseFreshComicsHtml(
            html: String,
            releaseDateIso: String,
            maxItems: Int = 80,
        ): List<WeeklyReleaseDto> {
            if (html.isBlank()) return emptyList()
            val doc = Jsoup.parse(html)
            val publisherBlocks = doc.select("div.col-12.bg-white")
            if (publisherBlocks.isEmpty()) return emptyList()

            data class Candidate(
                val isVariant: Boolean,
                val hasCover: Boolean,
                val rankScore: Int,
                val dto: WeeklyReleaseDto,
            )

            val deduped = linkedMapOf<String, Candidate>()
            for (block in publisherBlocks) {
                val publisher = block.selectFirst("h2")?.text()?.trim().orEmpty()
                if (publisher.isBlank()) continue
                val pubTier = HomePullHighlightsSelector.publisherTier(publisher)

                for (card in block.select("div.card")) {
                    val isReprintBadge = card.select("p").any { p ->
                        p.text().trim().equals("Reprint", ignoreCase = true)
                    }
                    if (isReprintBadge) continue

                    val rawTitle = card.selectFirst("small")?.text()?.trim()?.takeIf { it.isNotBlank() }
                        ?: card.selectFirst("img")?.attr("alt")?.trim()?.takeIf { it.isNotBlank() }
                        ?: continue

                    if (REPRINT_PRINTING_REGEX.containsMatchIn(rawTitle)) continue

                    val cleanTitle = stripVariantSuffix(rawTitle)
                    if (cleanTitle.isBlank()) continue

                    val isVariant = isVariantOrReprintTitle(rawTitle)
                    val href = card.selectFirst("a[href]")?.attr("href").orEmpty()
                    val coverUrl = card.selectFirst("img")?.attr("src")?.trim()?.takeIf { it.startsWith("http") }

                    val dedupeKey = "${publisher.lowercase()}|${cleanTitle.lowercase()}"
                    val existing = deduped[dedupeKey]
                    val shouldReplace = existing == null ||
                        (existing.isVariant && !isVariant) ||
                        (existing.isVariant == isVariant && !existing.hasCover && coverUrl != null)
                    if (!shouldReplace) continue

                    val (seriesTitle, issueNumber) = splitSeriesAndIssue(cleanTitle)
                    val slug = href.substringAfterLast('/').ifBlank {
                        cleanTitle.lowercase().replace(Regex("[^a-z0-9]+"), "-")
                    }.trim('-')
                    val titleLower = cleanTitle.lowercase()
                    val rankScore = pubTier +
                        (if (coverUrl != null) 200 else 0) +
                        (if (!isVariant) 50 else 0) +
                        (if (HomePullHighlightsSelector.matchesMainstreamKeyword(titleLower)) 180 else 0) +
                        (if (issueNumber == "1") 35 else 0) +
                        (if (HomePullHighlightsSelector.isReprintOrCollectedTitle(titleLower)) -250 else 0)

                    deduped[dedupeKey] = Candidate(
                        isVariant = isVariant,
                        hasCover = coverUrl != null,
                        rankScore = rankScore,
                        dto = WeeklyReleaseDto(
                            id = "fc-$releaseDateIso-$slug",
                            title = cleanTitle,
                            seriesTitle = seriesTitle,
                            publisher = publisher,
                            issueNumber = issueNumber,
                            releaseDateIso = releaseDateIso,
                            coverUrl = coverUrl,
                        ),
                    )
                }
            }

            return deduped.values
                .sortedWith(compareByDescending<Candidate> { it.rankScore }.thenBy { it.dto.title.lowercase() })
                .take(maxItems)
                .map { it.dto }
        }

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
            preferStartDate: Boolean = false,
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

                val fuzzyStartIso = media.startDate?.let { sd ->
                    val y = sd.year ?: return@let null
                    val m = (sd.month ?: 1).coerceIn(1, 12)
                    val maxDay = runCatching { java.time.YearMonth.of(y, m).lengthOfMonth() }.getOrDefault(28)
                    val d = (sd.day ?: 1).coerceIn(1, maxDay)
                    runCatching { LocalDate.of(y, m, d).format(ISO_DATE_FMT) }.getOrNull()
                }
                if (preferStartDate && (fuzzyStartIso == null || fuzzyStartIso < LocalDate.now().year.toString() + "-01-01")) {
                    return@mapNotNull null
                }

                val dateIso = if (preferStartDate) {
                    fuzzyStartIso ?: fallbackDateIso
                } else {
                    val updated = media.updatedAt?.takeIf { it > 0L }?.let { epochSec ->
                        runCatching {
                            Instant.ofEpochSecond(epochSec).atZone(ZoneOffset.UTC).toLocalDate().format(ISO_DATE_FMT)
                        }.getOrNull()
                    }
                    // Keep ongoing manga dated cleanly within current release window (not stale past years)
                    if (updated != null && updated >= fallbackDateIso.take(7) + "-01") updated else fallbackDateIso
                }

                WeeklyReleaseDto(
                    id = "anilist-${media.id}",
                    title = if (preferStartDate) "$displayTitle (Debut)" else displayTitle,
                    seriesTitle = displayTitle,
                    publisher = originLabel,
                    issueNumber = media.chapters?.takeIf { it > 0 }?.toString() ?: if (preferStartDate) "1" else "Latest",
                    releaseDateIso = dateIso,
                    coverUrl = media.coverImage?.large?.takeIf { it.startsWith("http") },
                    aliases = aliases,
                )
            }
        }
    }
}
