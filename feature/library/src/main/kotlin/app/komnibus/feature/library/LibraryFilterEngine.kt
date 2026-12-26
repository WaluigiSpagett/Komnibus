package app.komnibus.feature.library

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.ReadingStatus
import app.komnibus.core.model.Work

data class LibraryMultiFilter(
    val format: ComicFormat? = null,
    val shelf: String? = null,
    val readingStatus: ReadingStatus? = null,
    val unreadOnly: Boolean = false,
    val downloadedOnly: Boolean = false,
    val publisher: String? = null,
    val genre: String? = null,
    val creator: String? = null,
    val character: String? = null,
) {
    val activeFacetCount: Int
        get() = listOfNotNull(
            readingStatus,
            publisher,
            genre,
            creator,
            character,
        ).size + (if (unreadOnly) 1 else 0) + (if (downloadedOnly) 1 else 0)

    fun clearFacets(): LibraryMultiFilter = LibraryMultiFilter(format = format, shelf = shelf)
}

data class LibraryMetadataFacets(
    val publishers: List<Pair<String, Int>> = emptyList(),
    val writers: List<Pair<String, Int>> = emptyList(),
    val artists: List<Pair<String, Int>> = emptyList(),
    val characters: List<Pair<String, Int>> = emptyList(),
    val genres: List<Pair<String, Int>> = emptyList(),
)

object LibraryFilterEngine {

    fun isHiddenByLockedShelf(
        workId: String,
        workShelves: Map<String, Set<String>>,
        lockedShelves: Set<String>,
        hiddenShelvesUnlocked: Boolean,
    ): Boolean {
        if (hiddenShelvesUnlocked || lockedShelves.isEmpty()) return false
        val assigned = workShelves[workId] ?: return false
        return assigned.any { it in lockedShelves }
    }

    fun filterWorks(
        works: List<Work>,
        filter: LibraryMultiFilter,
        workShelves: Map<String, Set<String>>,
        lockedShelves: Set<String>,
        hiddenShelvesUnlocked: Boolean,
        workReadingStatuses: Map<String, ReadingStatus>,
        unreadByWorkId: Map<String, Int>,
        offlineAvailableWorkIds: Set<String>,
        forceDownloadedOnly: Boolean,
    ): List<Work> {
        val requireDownloaded = filter.downloadedOnly || forceDownloadedOnly
        return works.filter { work ->
            if (isHiddenByLockedShelf(work.id, workShelves, lockedShelves, hiddenShelvesUnlocked)) {
                return@filter false
            }
            if (filter.format != null && work.format != filter.format) return@filter false
            if (filter.shelf != null && filter.shelf !in (workShelves[work.id] ?: emptySet())) return@filter false
            if (filter.readingStatus != null &&
                (workReadingStatuses[work.id] ?: ReadingStatus.NONE) != filter.readingStatus
            ) return@filter false
            if (filter.unreadOnly && (unreadByWorkId[work.id] ?: 0) <= 0) return@filter false
            if (requireDownloaded && work.id !in offlineAvailableWorkIds) return@filter false
            if (filter.publisher != null && !work.publisher.equals(filter.publisher, ignoreCase = true)) return@filter false
            if (filter.genre != null && work.genres.none { it.equals(filter.genre, ignoreCase = true) }) return@filter false
            if (filter.creator != null &&
                work.authors.none { it.equals(filter.creator, ignoreCase = true) } &&
                work.artists.none { it.equals(filter.creator, ignoreCase = true) }
            ) return@filter false
            if (filter.character != null && work.characters.none { it.equals(filter.character, ignoreCase = true) }) return@filter false
            true
        }
    }

    fun extractMetadataFacets(works: List<Work>): LibraryMetadataFacets {
        fun count(values: Sequence<String>): List<Pair<String, Int>> {
            val map = linkedMapOf<String, Int>()
            values.map { it.trim() }.filter { it.isNotEmpty() }.forEach { v ->
                map[v] = (map[v] ?: 0) + 1
            }
            return map.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
                .map { it.key to it.value }
        }

        return LibraryMetadataFacets(
            publishers = count(works.asSequence().mapNotNull { it.publisher }),
            writers = count(works.asSequence().flatMap { it.authors.asSequence() }),
            artists = count(works.asSequence().flatMap { it.artists.asSequence() }),
            characters = count(works.asSequence().flatMap { it.characters.asSequence() }),
            genres = count(works.asSequence().flatMap { it.genres.asSequence() }),
        )
    }
}
