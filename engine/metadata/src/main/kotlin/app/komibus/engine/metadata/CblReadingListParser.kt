package app.komibus.engine.metadata

import app.komibus.core.model.CanonicalIssueRef
import app.komibus.core.model.GuideItemTier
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
            add("CBL")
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

    internal fun cleanDisplayTitle(raw: String): String {
        return raw
            .removeSuffix(".cbl")
            .removeSuffix(".CBL")
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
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
