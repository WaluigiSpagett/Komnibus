package app.komnibus.core.model

/**
 * Deterministic multi-signal classifier for Western Comics vs Manga vs Webtoons/Manhwa.
 * Combines explicit source reading mode, source name/host hints, publisher, genres,
 * summary text, and title formatting patterns so Western comic sites (e.g. BatCave,
 * ReadComicOnline, GetComics) and Webtoon/Manhwa sources (e.g. Webtoons, Asura Scans)
 * are never misclassified as Manga.
 */
object ComicFormatClassifier {

    private val westernSourceKeywords = listOf(
        "batcave", "readcomiconline", "readallcomics", "readcomicsonline", "readcomicfree",
        "getcomics", "xoxocomics", "comicextra", "viewcomics", "comicpunch", "zipcomic",
        "allcomic", "comicbookplus", "2000ad", "zip-comic", "comiccastle", "azcomics",
        "comiconlinefree", "comicscodes", "marvel", "dc comics", "image comics", "xkcd",
    )

    private val webtoonSourceKeywords = listOf(
        "webtoons", "webtoon", "asura", "reaper scans", "reaperscans", "flame scans",
        "flamecomics", "toomics", "tapas", "lezhin", "tappytoon", "manhwa", "manhua",
        "toonily", "void scans", "hivetoons", "luminous", "manta", "pocket comics",
        "voyce", "bato", "vortex scans", "rizz", "demonic scans",
    )

    private val mangaSourceKeywords = listOf(
        "mangadex", "manga plus", "mangaplus", "mangakakalot", "mangasee", "mangalife",
        "manganelo", "manganato", "shonen jump", "viz", "mangapark", "mangabuddy",
        "mangafire", "weebcentral", "mangabat", "tcb scans", "mangahere", "mangafox",
        "mangareader", "mangapill", "nhentai",
    )

    private val westernPublishersAndTags = listOf(
        "dc comics", "marvel comics", "marvel", "image comics", "dark horse", "boom! studios",
        "boom studios", "idw publishing", "idw", "valiant", "dynamite", "skybound",
        "vertigo", "wildstorm", "archie comics", "titan comics", "oni press", "aftershock",
        "vault comics", "zenescope", "top cow", "superhero", "western", "comic book",
        "comics", "graphic novel", "franco-belgian", "bande dessinée", "bd", "american",
    )

    private val webtoonTags = listOf(
        "webtoon", "long strip", "long-strip", "manhwa", "manhua", "vertical scroll",
        "full-color webtoon", "web comic", "webcomic",
    )

    private val mangaTags = listOf(
        "manga", "shonen", "shounen", "seinen", "shojo", "shoujo", "josei",
        "isekai", "kodomomuke", "doujinshi", "4-koma",
    )

    private val westernTitleYearRegex = Regex("\\((?:19|20)\\d{2}(?:-\\d{0,4})?\\)")
    private val westernIssuePatternRegex = Regex("(?:^|\\s)(?:#\\d+|tpb|omnibus|annual|one-shot)(?:\\s|$)", RegexOption.IGNORE_CASE)

    fun classify(
        sourceName: String? = null,
        sourceUrl: String? = null,
        title: String? = null,
        publisher: String? = null,
        genres: List<String> = emptyList(),
        summary: String? = null,
        explicitHint: ComicFormat? = null,
    ): ComicFormat {
        // 1. Honor explicit source reading mode if set
        if (explicitHint != null) return explicitHint

        val src = listOfNotNull(sourceName, sourceUrl).joinToString(" ").lowercase()
        val pub = publisher.orEmpty().lowercase()
        val genreBlob = genres.joinToString(" ").lowercase()
        val descHead = summary.orEmpty().take(360).lowercase()
        val rawTitle = title.orEmpty()

        // 2. Strong source-level classification (crucial for WorkStubs before details load!)
        val isWesternSource = westernSourceKeywords.any { src.contains(it) }
        val isWebtoonSource = webtoonSourceKeywords.any { src.contains(it) }
        val isMangaSource = mangaSourceKeywords.any { src.contains(it) }

        if (isWesternSource && !genreBlob.contains("manga") && !genreBlob.contains("webtoon")) {
            return ComicFormat.WESTERN_COMIC
        }
        if (isWebtoonSource && !westernPublishersAndTags.any { pub.contains(it) || genreBlob.contains(it) }) {
            return ComicFormat.WEBTOON
        }

        // 3. Explicit metadata / publisher / genre signals
        if (webtoonTags.any { genreBlob.contains(it) || pub.contains(it) }) {
            // Avoid classifying Marvel/DC full-color superhero books as Webtoon
            if (!westernPublishersAndTags.any { pub.contains(it) || genreBlob.contains(it) }) {
                return ComicFormat.WEBTOON
            }
        }
        if (westernPublishersAndTags.any { kw ->
                pub.contains(kw) ||
                    genres.any { g -> g.equals(kw, ignoreCase = true) || g.lowercase().contains(kw) } ||
                    descHead.contains("$kw ") ||
                    descHead.startsWith(kw)
            }
        ) {
            return ComicFormat.WESTERN_COMIC
        }

        // 4. Manga-specific tags or manga-dedicated source
        if (mangaTags.any { genreBlob.contains(it) }) {
            return ComicFormat.MANGA
        }
        if (isMangaSource) {
            return ComicFormat.MANGA
        }

        // 5. Western title conventions ("Absolute Batman (2024-)", "Invincible (2003)", "Spider-Man #1")
        if (westernTitleYearRegex.containsMatchIn(rawTitle) || westernIssuePatternRegex.containsMatchIn(rawTitle)) {
            return ComicFormat.WESTERN_COMIC
        }

        return ComicFormat.MANGA
    }
}
