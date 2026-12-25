package app.komnibus.source.api

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.EntryType
import app.komnibus.core.model.PublicationStatus
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream

enum class SourceCapability {
    SEARCH,
    POPULAR,
    LATEST,
    FILTERS,
    AUTH,
    SERIES_METADATA,
    OFFLINE_LOCAL,
}

data class PagedResult<T>(
    val items: List<T>,
    val hasNextPage: Boolean,
)

data class WorkStub(
    val sourceId: String,
    val sourceKey: String,
    val title: String,
    val coverUrl: String? = null,
    val formatHint: ComicFormat = ComicFormat.WESTERN_COMIC,
)

data class WorkDetails(
    val sourceId: String,
    val sourceKey: String,
    val title: String,
    val coverUrl: String? = null,
    val summary: String? = null,
    val publisher: String? = null,
    val startYear: Int? = null,
    val authors: List<String> = emptyList(),
    val artists: List<String> = emptyList(),
    val characters: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val status: PublicationStatus = PublicationStatus.UNKNOWN,
    val formatHint: ComicFormat = ComicFormat.WESTERN_COMIC,
)

data class EntryStub(
    val sourceKey: String,
    val title: String,
    val number: Float? = null,
    val type: EntryType = EntryType.ISSUE,
    val scanlatorOrImprint: String? = null,
    val publishedAtEpochMs: Long? = null,
)

data class PageSource(
    val index: Int,
    val imageUrl: String? = null,
    val archiveEntryPath: String? = null,
    val headers: Map<String, String> = emptyMap(),
)

data class ImageStream(
    val stream: InputStream,
    val mimeType: String? = null,
    val contentLength: Long? = null,
) : AutoCloseable {
    override fun close() = stream.close()
}

sealed interface SourceFilter {
    val name: String

    data class Text(override val name: String, val value: String = "") : SourceFilter
    data class CheckBox(override val name: String, val checked: Boolean = false) : SourceFilter
    data class Select(override val name: String, val options: List<String>, val selectedIndex: Int = 0) : SourceFilter
}

data class FilterList(val filters: List<SourceFilter> = emptyList()) {
    companion object {
        val EMPTY = FilterList()
    }
}

data class ExtensionPackage(
    val id: String,
    val driverId: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val languages: List<String>,
    val downloadUrl: String,
    val iconUrl: String? = null,
    val signatureHash: String? = null,
    val isTrusted: Boolean = false,
    val isNsfw: Boolean = false,
)

/**
 * A single comic/manga/webtoon source exposed by any [SourceDriver].
 */
interface ComicSource {
    /** Globally unique namespaced identifier: "<driverId>:<sourceKey>" */
    val id: String
    val driverId: String
    val name: String
    val language: String
    val formatHints: Set<ComicFormat>
    val capabilities: Set<SourceCapability>

    suspend fun getPopular(page: Int = 1): PagedResult<WorkStub>
    suspend fun getLatest(page: Int = 1): PagedResult<WorkStub>
    suspend fun search(query: String, filters: FilterList = FilterList.EMPTY, page: Int = 1): PagedResult<WorkStub>
    suspend fun getWorkDetails(workKey: String): WorkDetails
    suspend fun getEntries(workKey: String): List<EntryStub>
    suspend fun getPageList(entryKey: String): List<PageSource>
    suspend fun fetchPageStream(page: PageSource): ImageStream
}

/**
 * Optional capability for self-hosted sources (e.g., Komga) that support
 * pushing read progress back to the remote server.
 */
interface ProgressSyncSource {
    suspend fun syncReadProgress(
        entryKey: String,
        pageIndex: Int,
        totalPages: Int,
        isCompleted: Boolean,
    ): Result<Unit>
}

/**
 * A pluggable runtime adapter (Local FS, OPDS/Komga/Kavita, Mihon APK, QuickJS).
 */
interface SourceDriver {
    val driverId: String
    val displayName: String
    val installedSources: StateFlow<List<ComicSource>>
    val availableExtensions: StateFlow<List<ExtensionPackage>>

    suspend fun refreshRepos()
    suspend fun installExtension(pkg: ExtensionPackage): Result<Unit>
    suspend fun uninstallExtension(extensionId: String): Result<Unit>
}
