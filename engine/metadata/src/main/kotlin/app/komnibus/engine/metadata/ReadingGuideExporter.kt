package app.komnibus.engine.metadata

import app.komnibus.core.model.ReadingGuide
import app.komnibus.core.model.ReadingGuideItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class ExportedGuideJson(
    val schemaVersion: Int = 1,
    val title: String,
    val subtitle: String? = null,
    val tags: List<String> = emptyList(),
    val items: List<ExportedGuideItemJson>,
)

@Serializable
private data class ExportedGuideItemJson(
    val orderIndex: Int,
    val seriesTitle: String,
    val issueNumber: String,
    val year: Int? = null,
    val publisher: String? = null,
    val tier: String,
    val note: String? = null,
    val isCompleted: Boolean = false,
)

/**
 * Exports any Reading Guide into standard ComicRack `.cbl` XML or portable Komnibus JSON.
 */
object ReadingGuideExporter {

    private val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    fun exportToCblXml(
        guide: ReadingGuide,
        items: List<ReadingGuideItem>,
    ): String = buildString {
        appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
        appendLine("""<ReadingList xmlns:xsd="http://www.w3.org/2001/XMLSchema" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""")
        appendLine("  <Name>${escapeXml(guide.title)}</Name>")
        if (!guide.subtitle.isNullOrBlank()) {
            appendLine("  <Description>${escapeXml(guide.subtitle!!)}</Description>")
        }
        appendLine("  <Books>")
        items.sortedBy { it.orderIndex }.forEach { item ->
            val ref = item.canonical
            val attrs = buildList {
                add("""Series="${escapeXml(ref.seriesTitle)}"""")
                add("""Number="${escapeXml(ref.issueNumber)}"""")
                ref.startYear?.let { add("""Volume="$it"""") }
                ref.startYear?.let { add("""Year="$it"""") }
            }.joinToString(" ")
            appendLine("    <Book $attrs />")
        }
        appendLine("  </Books>")
        appendLine("</ReadingList>")
    }

    fun exportToJson(
        guide: ReadingGuide,
        items: List<ReadingGuideItem>,
    ): String {
        val dto = ExportedGuideJson(
            title = guide.title,
            subtitle = guide.subtitle,
            tags = guide.tags,
            items = items.sortedBy { it.orderIndex }.map { item ->
                ExportedGuideItemJson(
                    orderIndex = item.orderIndex,
                    seriesTitle = item.canonical.seriesTitle,
                    issueNumber = item.canonical.issueNumber,
                    year = item.canonical.startYear,
                    publisher = item.canonical.publisher,
                    tier = item.tier.name,
                    note = item.note,
                    isCompleted = item.isCompleted,
                )
            },
        )
        return prettyJson.encodeToString(dto)
    }

    private fun escapeXml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
