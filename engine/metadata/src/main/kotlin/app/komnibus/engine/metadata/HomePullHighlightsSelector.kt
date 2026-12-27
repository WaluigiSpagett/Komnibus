package app.komnibus.engine.metadata

import app.komnibus.core.model.PullReleaseItem
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Pure-Kotlin selector for the Home screen's "This Week on Your Pull List" carousel.
 * Defaults to relevant mainstream Western single-issue comics from this week's NCBD slate
 * (Marvel, DC, Image, Dark Horse, BOOM!, IDW, Skybound, Dynamite, Titan), excluding AniList
 * manga, reprints, facsimiles, and collected editions unless explicitly matched by a pull rule.
 */
object HomePullHighlightsSelector {

    private val MAINSTREAM_FRANCHISE_KEYWORDS = listOf(
        "batman", "superman", "wonder woman", "spider-man", "spiderman", "x-men", "avengers",
        "absolute batman", "absolute superman", "absolute wonder woman", "absolute catwoman",
        "absolute flash", "absolute green lantern", "absolute martian manhunter",
        "ultimate spider-man", "ultimate x-men", "ultimate black panther", "ultimate wolverine",
        "ultimates", "daredevil", "wolverine", "fantastic four", "justice league",
        "flash", "green lantern", "nightwing", "venom", "deadpool", "captain america", "iron man",
        "thor", "hulk", "supergirl", "titans", "world's finest", "detective comics", "action comics",
        "catwoman", "batgirl", "batwoman", "robin", "joker", "harley quinn", "ghost rider", "punisher",
        "moon knight", "doctor strange", "scarlet witch", "miles morales", "invincible", "spawn",
        "teenage mutant ninja turtles", "tmnt", "transformers", "g.i. joe", "star wars",
        "power rangers", "godzilla", "hellboy", "saga", "radiant black", "void rivals",
        "jessica jones", "black panther", "green arrow", "aquaman", "poison ivy",
        "cyclops", "storm", "magik", "rogue",
    )

    private val REPRINT_OR_COLLECTED_TERMS = listOf(
        "facsimile", "2nd printing", "3rd printing", "4th printing", "5th printing",
        "reprint", "omnibus", "compendium", "tpb", "vol.", "dc finest", "epic collection",
        "art of the movie", "box set", "slipcase", "hardcover", "trade paperback",
        "previews", "coloring book", "deluxe edition", "absolute edition",
    )

    fun publisherTier(publisher: String?): Int {
        val pub = publisher.orEmpty().lowercase()
        return when {
            pub.contains("marvel") || pub == "dc" || pub.contains("dc comics") -> 400
            pub.contains("image") ||
                pub.contains("dark horse") ||
                pub.contains("boom") ||
                pub.contains("idw") ||
                pub.contains("skybound") ||
                pub.contains("dynamite") ||
                pub.contains("titan") -> 240
            else -> 0
        }
    }

    fun matchesMainstreamKeyword(titleLower: String): Boolean =
        MAINSTREAM_FRANCHISE_KEYWORDS.any { kw -> titleLower.contains(kw) }

    fun isReprintOrCollectedTitle(titleLower: String): Boolean =
        REPRINT_OR_COLLECTED_TERMS.any { term -> titleLower.contains(term) }

    fun isAniListManga(rel: PullReleaseItem): Boolean =
        rel.id.startsWith("anilist-")

    fun select(
        releases: List<PullReleaseItem>,
        today: LocalDate = LocalDate.now(),
        limit: Int = 12,
    ): List<PullReleaseItem> {
        if (releases.isEmpty() || limit <= 0) return emptyList()
        val thisWed = BuiltInCalendarFetcher.computeCurrentNcbdWednesday(today)

        fun parseDate(iso: String): LocalDate? = runCatching { LocalDate.parse(iso.take(10)) }.getOrNull()

        val pulledInWindow = releases.filter { rel ->
            if (rel.matchedRuleId == null) return@filter false
            val d = parseDate(rel.releaseDateIso) ?: return@filter true
            ChronoUnit.DAYS.between(today, d) in -7L..28L
        }

        val westernSingles = releases.filter { rel ->
            rel.matchedRuleId == null &&
                !isAniListManga(rel) &&
                !isReprintOrCollectedTitle(rel.title.lowercase())
        }

        val thisWeekWestern = westernSingles.filter { rel ->
            val d = parseDate(rel.releaseDateIso) ?: return@filter false
            ChronoUnit.DAYS.between(thisWed, d) in -3L..4L
        }
        val windowWestern = if (thisWeekWestern.size >= 4) {
            thisWeekWestern
        } else {
            westernSingles.filter { rel ->
                val d = parseDate(rel.releaseDateIso) ?: return@filter false
                ChronoUnit.DAYS.between(today, d) in -7L..21L
            }
        }

        val mainstreamInWindow = windowWestern.filter { publisherTier(it.canonical.publisher) >= 240 }
        val unpulledCandidates = if (mainstreamInWindow.size >= 6) mainstreamInWindow else windowWestern

        val combined = (pulledInWindow + unpulledCandidates)
            .distinctBy { rel ->
                "${rel.canonical.seriesTitle.lowercase().trim()}#${rel.canonical.issueNumber.lowercase().trim()}"
            }

        return combined
            .sortedByDescending { rel ->
                var score = 0
                if (rel.matchedRuleId != null) score += 1000
                if (!rel.coverUrl.isNullOrBlank()) score += 250
                score += publisherTier(rel.canonical.publisher)

                val titleLower = rel.title.lowercase()
                if (matchesMainstreamKeyword(titleLower)) {
                    score += 180
                }
                if (rel.canonical.issueNumber.trim() == "1") {
                    score += 35
                }

                val d = parseDate(rel.releaseDateIso)
                if (d != null) {
                    val dist = abs(ChronoUnit.DAYS.between(thisWed, d)).coerceAtMost(60L).toInt()
                    score += (60 - dist)
                }
                score
            }
            .take(limit)
    }
}
