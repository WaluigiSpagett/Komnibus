package app.komnibus.source.local

import app.komnibus.core.model.ComicFormat
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ComicInfoMetadata(
    val title: String? = null,
    val series: String? = null,
    val number: Float? = null,
    val volume: Int? = null,
    val year: Int? = null,
    val summary: String? = null,
    val publisher: String? = null,
    val writers: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val characters: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val formatHint: ComicFormat? = null,
)

/**
 * Parses standard ComicRack / Kavita / Komga `ComicInfo.xml` metadata embedded in CBZ archives.
 */
object ComicInfoParser {
    fun parse(inputStream: InputStream): ComicInfoMetadata? = runCatching {
        val rawBytes = inputStream.readBytes()
        val header = rawBytes.toString(Charsets.UTF_8)
        if (header.contains("<!DOCTYPE", ignoreCase = true) || header.contains("<!ENTITY", ignoreCase = true)) {
            return null
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalDTD", "") }
            runCatching { setAttribute("http://javax.xml.XMLConstants/property/accessExternalSchema", "") }
            runCatching { isXIncludeAware = false }
            runCatching { isExpandEntityReferences = false }
        }
        val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(rawBytes))
        val root = doc.documentElement ?: return null

        fun text(tag: String): String? =
            root.getElementsByTagName(tag)
                .takeIf { it.length > 0 }
                ?.item(0)
                ?.textContent
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        fun csv(tag: String): List<String> =
            text(tag)
                ?.split(',', ';')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()

        val mangaFlag = text("Manga")?.lowercase()
        val formatTag = text("Format")?.lowercase()
        val formatHint = when {
            formatTag?.contains("webtoon") == true || formatTag?.contains("web comic") == true -> ComicFormat.WEBTOON
            mangaFlag == "yes" || mangaFlag == "yesandrighttoleft" -> ComicFormat.MANGA
            else -> ComicFormat.WESTERN_COMIC
        }

        val artists = (csv("Penciller") + csv("Inker") + csv("Colorist") + csv("CoverArtist")).distinct()

        ComicInfoMetadata(
            title = text("Title"),
            series = text("Series"),
            number = text("Number")?.toFloatOrNull(),
            volume = text("Volume")?.toIntOrNull(),
            year = text("Year")?.toIntOrNull(),
            summary = text("Summary"),
            publisher = text("Publisher"),
            writers = csv("Writer"),
            artists = artists,
            characters = csv("Characters"),
            genres = csv("Genre"),
            formatHint = formatHint,
        )
    }.getOrNull()
}
