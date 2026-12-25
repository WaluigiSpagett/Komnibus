package app.komnibus.source.selfhosted

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.net.URI
import javax.xml.parsers.DocumentBuilderFactory

data class OpdsFeed(
    val title: String,
    val nextPageUrl: String? = null,
    val searchTemplateUrl: String? = null,
    val entries: List<OpdsEntry> = emptyList(),
)

data class OpdsEntry(
    val id: String,
    val title: String,
    val summary: String? = null,
    val authors: List<String> = emptyList(),
    val thumbnailUrl: String? = null,
    val navigationUrl: String? = null,
    val acquisitionUrl: String? = null,
    val pageStreamTemplateUrl: String? = null,
    val pageStreamCount: Int? = null,
)

/**
 * Parses Atom/OPDS 1.2 catalogs and OPDS-PSE (Page Streaming Extension) links
 * supported by Komga, Kavita, Ubooquity, Calibre-Web, and Codex.
 */
object OpdsParser {
    private const val PSE_NAMESPACE = "http://vaemendis.net/opds-pse/ns"

    fun parse(inputStream: InputStream, baseUrl: String): OpdsFeed {
        val rawBytes = inputStream.readBytes()
        val xmlText = rawBytes.toString(Charsets.UTF_8)
        require(!xmlText.contains("<!DOCTYPE", ignoreCase = true) && !xmlText.contains("<!ENTITY", ignoreCase = true)) {
            "Rejected OPDS XML containing DOCTYPE/ENTITY declaration"
        }
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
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
        val root = doc.documentElement ?: return OpdsFeed(title = "OPDS Catalog")

        val feedTitle = root.directChildText("title") ?: "OPDS Catalog"
        var nextPageUrl: String? = null
        var searchUrl: String? = null

        val topLinks = root.directChildren("link")
        for (link in topLinks) {
            val rel = link.getAttribute("rel")
            val href = link.getAttribute("href").takeIf { it.isNotBlank() }?.let { resolveUrl(baseUrl, it) }
            if (rel == "next" && href != null) nextPageUrl = href
            if (rel == "search" && href != null) searchUrl = href
        }

        val entries = root.directChildren("entry").map { entryEl ->
            val id = entryEl.directChildText("id") ?: entryEl.directChildText("title").orEmpty()
            val title = entryEl.directChildText("title") ?: "Untitled"
            val summary = entryEl.directChildText("summary") ?: entryEl.directChildText("content")
            val authors = entryEl.directChildren("author")
                .mapNotNull { it.directChildText("name") }

            var thumbUrl: String? = null
            var navUrl: String? = null
            var acqUrl: String? = null
            var pseUrl: String? = null
            var pseCount: Int? = null

            for (link in entryEl.directChildren("link")) {
                val rel = link.getAttribute("rel")
                val type = link.getAttribute("type")
                val rawHref = link.getAttribute("href")
                if (rawHref.isBlank()) continue
                val resolved = resolveUrl(baseUrl, rawHref)

                when {
                    rel.contains("opds-spec.org/image/thumbnail") || rel.contains("opds-spec.org/image") -> {
                        if (thumbUrl == null || rel.contains("thumbnail")) thumbUrl = resolved
                    }
                    rel == "http://vaemendis.net/opds-pse/stream" -> {
                        pseUrl = resolved
                        val countAttr = link.getAttributeNS(PSE_NAMESPACE, "count")
                            .ifBlank { link.getAttribute("pse:count") }
                        pseCount = countAttr.toIntOrNull()
                    }
                    rel.contains("acquisition") -> {
                        if (acqUrl == null) acqUrl = resolved
                    }
                    type.contains("application/atom+xml") || rel == "subsection" -> {
                        if (navUrl == null) navUrl = resolved
                    }
                }
            }

            OpdsEntry(
                id = id,
                title = title,
                summary = summary,
                authors = authors,
                thumbnailUrl = thumbUrl,
                navigationUrl = navUrl,
                acquisitionUrl = acqUrl,
                pageStreamTemplateUrl = pseUrl,
                pageStreamCount = pseCount,
            )
        }

        return OpdsFeed(
            title = feedTitle,
            nextPageUrl = nextPageUrl,
            searchTemplateUrl = searchUrl,
            entries = entries,
        )
    }

    internal fun resolveUrl(baseUrl: String, href: String): String {
        val trimmed = href.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        // Temporarily encode URI template braces like {pageNumber} so java.net.URI can resolve cleanly
        val safeHref = trimmed.replace("{", "%7B").replace("}", "%7D")
        return runCatching {
            URI(baseUrl).resolve(safeHref).toString()
                .replace("%7B", "{")
                .replace("%7D", "}")
        }.getOrDefault(trimmed)
    }

    private fun Element.directChildren(localName: String): List<Element> {
        val result = mutableListOf<Element>()
        val nodes = childNodes
        for (i in 0 until nodes.length) {
            val node = nodes.item(i)
            if (node is Element && (node.localName == localName || node.tagName == localName)) {
                result += node
            }
        }
        return result
    }

    private fun Element.directChildText(localName: String): String? =
        directChildren(localName).firstOrNull()?.textContent?.trim()?.takeIf { it.isNotEmpty() }
}
