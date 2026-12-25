package app.komnibus.engine.metadata

import app.komnibus.core.model.CanonicalIssueRef
import app.komnibus.core.model.GuideItemTier
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.security.MessageDigest
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Clean-room, XXE-hardened parser for standard ComicRack `.cbl` XML reading list files.
 *
 * Example `.cbl` structure:
 * ```xml
 * <ReadingList>
 *   <Name>[Spider-Man] 34 - Civil War</Name>
 *   <Books>
 *     <Book Series="Friendly Neighborhood Spider-Man" Number="5" Volume="2005" Year="2006" />
 *   </Books>
 * </ReadingList>
 * ```
 */
object CblReadingListParser {

    fun parse(
        rawXml: String,
        fallbackTitle: String,
        publisherHint: String? = null,
        categoryHint: String? = null,
        stableIdSeed: String? = null,
    ): ReadingGuidePackDto {
        val cleaned = rawXml.trimStart('\uFEFF').trim()
        require(cleaned.isNotEmpty()) { "Reading list file is empty." }

        // Block DOCTYPE declarations upfront (works identically on Android ART and JVM)
        require(!cleaned.contains("<!DOCTYPE", ignoreCase = true) && !cleaned.contains("<!ENTITY", ignoreCase = true)) {
            "Reading list XML must not contain DOCTYPE or external entity declarations."
        }

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }

        val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(cleaned)))
        val root = doc.documentElement
        require(root != null && root.tagName.equals("ReadingList", ignoreCase = true)) {
            "Not a valid ComicRack .cbl ReadingList XML file."
        }

        val rawName = firstChildText(root, "Name")?.trim().orEmpty()
        val title = cleanDisplayTitle(rawName.ifBlank { fallbackTitle })
        val notes = firstChildText(root, "Summary")?.trim()
            ?: firstChildText(root, "Notes")?.trim()

        val bookNodes = root.getElementsByTagName("Book")
        val items = mutableListOf<ReadingGuideItemDto>()
        for (i in 0 until bookNodes.length) {
            val el = bookNodes.item(i) as? Element ?: continue
            val series = el.getAttribute("Series").trim()
            if (series.isEmpty()) continue
            val number = el.getAttribute("Number").trim().ifBlank { "1" }
            val volumeYear = el.getAttribute("Volume").trim().toIntOrNull()?.takeIf { it in 1930..2100 }
            val issueYear = el.getAttribute("Year").trim().toIntOrNull()?.takeIf { it in 1930..2100 }
            val startYear = volumeYear ?: issueYear
            val bookNote = firstChildText(el, "Note")?.trim()?.takeIf { it.isNotEmpty() }

            items += ReadingGuideItemDto(
                order = items.size + 1,
                tier = GuideItemTier.CORE,
                canonical = CanonicalIssueRef(
                    seriesTitle = series,
                    publisher = publisherHint?.takeIf { it.isNotBlank() },
                    startYear = startYear,
                    issueNumber = number,
                ),
                note = bookNote,
            )
        }

        require(items.isNotEmpty()) { "No comic issues (<Book>) found in reading list '$title'." }

        val tags = buildList {
            publisherHint?.takeIf { it.isNotBlank() }?.let { add(it) }
            categoryHint?.takeIf { it.isNotBlank() && !it.equals(publisherHint, ignoreCase = true) }?.let { add(it) }
            add("Reading Order")
        }.distinct()

        val subtitle = notes?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(
                publisherHint?.takeIf { it.isNotBlank() },
                categoryHint?.takeIf { it.isNotBlank() },
                "${items.size} issues",
            ).joinToString(" • ")

        val idSource = stableIdSeed?.takeIf { it.isNotBlank() } ?: "$publisherHint::$title"
        return ReadingGuidePackDto(
            schemaVersion = 1,
            id = "cbl-${sha1Short(idSource)}",
            title = title,
            subtitle = subtitle,
            tags = tags,
            items = items,
        )
    }

    private val PUBLISHER_OR_SOURCE_BRACKET_NOISE = setOf(
        "marvel", "dc", "image", "idw", "boom", "boom!", "vertigo", "valiant", "dark horse", "archie", "dynamite",
        "marvel comics", "dc comics", "image comics", "boom! studios", "archie comics",
        "cmro", "cbro", "uxro", "dcro", "swro", "cogu", "f4ro", "mro", "xro", "sro",
        "mg", "cbh", "cbt", "cbr", "locg", "htlc", "tkp", "kcv", "web", "cbl",
        "web-cbro", "web-locg", "web-kcv", "cbro-web", "comicbookherald", "comic book herald",
    )

    private val STANDALONE_ACRONYM_REGEX = Regex(
        "(?:^|\\s)(?:CMRO|CBRO|UXRO|DCRO|SWRO|COGU|F4RO|MRO|CBH|CBT|LoCG|LOCG|HTLC|TKP|KCV|WEB-CBRO|WEB-LOCG|WEB-KCV)(?=\\s|[-–:]|$)",
        RegexOption.IGNORE_CASE,
    )

    private val BRACKETED_SOURCE_TAG_REGEX = Regex(
        "\\s*[(\\[](?:(?:WEB[-\\s]*)?(?:LoCG|LOCG|CBRO|CMRO|UXRO|DCRO|SWRO|COGU|F4RO|MRO|CBR|CBH|CBT|MG|HTLC|KCV|CBL|TPB|OMNI|OGN|HC|SC|WEB)(?:\\s*[-–:]\\s*(?:With Events|No Events|Core|Full|Simplified))?|ComicBookHerald|Comic Book Herald|Comic Book Reading Orders|Travis Starnes|Complete Reading Order|Master Reading Order|Chronological Reading Order|Reading Order|Main Event|Core|Complete|Marvel Comics|DC Comics|Image Comics|Marvel|DC|v\\d+(?:\\.\\d+)?)[)\\]]",
        RegexOption.IGNORE_CASE,
    )

    private val TKP_VARIANT_REGEX = Regex(
        "\\s*\\(TKP\\s+([^)]+)\\)",
        RegexOption.IGNORE_CASE,
    )

    private val YEAR_BRACKET_REGEX = Regex("^\\[(\\d{4}(?:\\s*[-–]\\s*(?:\\d{4}|Present))?)\\]\\s*", RegexOption.IGNORE_CASE)
    private val LEADING_BRACKET_REGEX = Regex("^\\[([^\\]]+)\\]\\s*")

    /**
     * Converts raw community folder/subgroup names into plain, readable English labels with zero cryptic acronyms.
     */
    internal fun cleanFolderLabel(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val lower = trimmed.lowercase()
        return when {
            lower == "cmro" -> "Complete Universe Order"
            lower == "cbro" -> "Chronological Orders"
            lower == "web-cbro" -> "Essential Orders"
            lower == "cbro - with events" -> "With Tie-In Events"
            lower == "cbh" -> "Featured Orders"
            lower == "cbt" -> "Curated Orders"
            lower == "locg" -> "Community Orders"
            lower == "uxro" -> "X-Men Chronology"
            lower == "dcro" -> "DC Chronology"
            lower == "swro" -> "Star Wars Timeline"
            lower == "cogu" -> "Universe Guide"
            lower == "mg" -> "Era Guides"
            lower == "htlc" -> "Beginner Guides"
            else -> {
                var s = trimmed
                    .replace(Regex("\\bANAD\\b"), "All-New, All-Different")
                    .replace(STANDALONE_ACRONYM_REGEX, " ")
                s = BRACKETED_SOURCE_TAG_REGEX.replace(s, "")
                s = s.replace(Regex("\\s{2,}"), " ")
                    .trim(' ', '-', '–', ':')
                s
            }
        }
    }

    internal fun cleanDisplayTitle(raw: String): String {
        var s = raw
            .removeSuffix(".cbl")
            .removeSuffix(".CBL")
            .replace('_', ' ')
            .trim()

        var trailingYear: String? = null
        var charPrefix: String? = null

        // Peel off any leading brackets in order, e.g. "[DC Comics] [2024-2026] Title" or "[Spider-Man] 34 - Civil War"
        var guard = 0
        while (guard++ < 4) {
            val yearMatch = YEAR_BRACKET_REGEX.find(s)
            if (yearMatch != null) {
                if (trailingYear == null) {
                    trailingYear = yearMatch.groupValues[1]
                        .replace("-", "–")
                        .replace(Regex("\\s+"), "")
                }
                s = s.removeRange(yearMatch.range).trim()
                continue
            }
            val bracketMatch = LEADING_BRACKET_REGEX.find(s)
            if (bracketMatch != null) {
                val content = bracketMatch.groupValues[1].trim()
                val rest = s.removeRange(bracketMatch.range).trim()
                if (rest.isEmpty()) break
                if (content.lowercase() in PUBLISHER_OR_SOURCE_BRACKET_NOISE) {
                    s = rest
                    continue
                }
                if (charPrefix == null) {
                    charPrefix = content
                    s = rest.replace(Regex("^\\d+[a-zA-Z]?\\s*[-–:.]\\s*"), "").trim()
                    continue
                }
            }
            break
        }

        // Also handle inline year brackets like "Green Lantern [2023-2024] Dawn of DC"
        val inlineYearMatch = Regex("\\s*\\[(\\d{4}(?:\\s*[-–]\\s*(?:\\d{4}|Present))?)\\]\\s*", RegexOption.IGNORE_CASE).find(s)
        if (inlineYearMatch != null) {
            if (trailingYear == null) {
                trailingYear = inlineYearMatch.groupValues[1].replace("-", "–").replace(Regex("\\s+"), "")
            }
            s = s.replaceRange(inlineYearMatch.range, " ").trim()
        }

        // Strip leading publisher/year prefixes like "DC - 2011 - Flashpoint" or "1939-1956 Part 1.1 ..."
        val pubYearPrefix = Regex("^(?:Marvel|DC|Image|Dark Horse|IDW|Valiant)\\s*[-–:]\\s*(\\d{4}(?:[-–]\\d{4})?)\\s*[-–:]\\s*", RegexOption.IGNORE_CASE).find(s)
        if (pubYearPrefix != null) {
            if (trailingYear == null) {
                trailingYear = pubYearPrefix.groupValues[1].replace("-", "–")
            }
            s = s.removeRange(pubYearPrefix.range).trim()
        }
        val bareYearPrefix = Regex("^(\\d{4}[-–]\\d{4})\\s+").find(s)
        if (bareYearPrefix != null) {
            if (trailingYear == null) {
                trailingYear = bareYearPrefix.groupValues[1].replace("-", "–")
            }
            s = s.removeRange(bareYearPrefix.range).trim()
        }
        s = s.replace(Regex("^\\d{1,3}\\s*[.\\-–:]\\s*"), "")

        // Clean "(TKP Full)" -> "(Full)", "(TKP No-Optionals)" -> "(Core Only)"
        s = TKP_VARIANT_REGEX.replace(s) { m ->
            val inner = m.groupValues[1].trim()
            if (inner.equals("No-Optionals", ignoreCase = true)) " (Core Only)" else " ($inner)"
        }

        // Strip bracketed/parenthesized source tags & acronyms like (LoCG), (WEB-CBRO), (CMRO), (UXRO), (MG), (CBH), (CBT), (HTLC)
        var prev: String
        do {
            prev = s
            s = BRACKETED_SOURCE_TAG_REGEX.replace(s, "").trim()
        } while (s != prev)

        // Expand ANAD and strip standalone source acronyms like "CMRO Core Reading Order-Part 01"
        s = s.replace(Regex("\\bANAD\\b"), "All-New, All-Different")
        s = STANDALONE_ACRONYM_REGEX.replace(s, " ")
        s = s.replace(Regex("(?i)\\s*no events\\b"), " (No Events)")
        s = s.replace(Regex("(?i)\\s*with events\\b"), " (With Events)")
        s = s.replace(Regex("-Part\\s*", RegexOption.IGNORE_CASE), " — Part ")
        s = s.replace(Regex("\\(\\s*\\)|\\[\\s*\\]"), "")

        s = s.replace(Regex("\\s{2,}"), " ")
            .trim(' ', '-', '–', ':')

        if (charPrefix != null && !s.startsWith(charPrefix, ignoreCase = true)) {
            s = "$charPrefix: $s"
        }

        if (trailingYear != null && !s.contains(trailingYear.take(4))) {
            s = "$s ($trailingYear)"
        }
        return s.ifBlank { raw.removeSuffix(".cbl").trim() }
    }

    private fun firstChildText(parent: Element, tagName: String): String? {
        val list = parent.getElementsByTagName(tagName)
        if (list.length == 0) return null
        return list.item(0)?.textContent
    }

    private fun sha1Short(input: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest(input.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(16)
}
