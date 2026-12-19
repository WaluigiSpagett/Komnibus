package eu.kanade.tachiyomi.source.model

import android.net.Uri
import kotlinx.serialization.json.JsonObject
import java.net.URI

/**
 * Clean-room API-compatible Mihon/Tachiyomi extension data contracts.
 * Binary-compatible with extensions compiled against `extensions-lib` 1.4, 1.5, and 1.6 (Keiyoushi).
 */
interface SManga {
    var url: String
    var title: String
    var artist: String?
    var author: String?
    var description: String?
    var genre: String?
    var status: Int
    var thumbnail_url: String?
    var update_strategy: UpdateStrategy
    var initialized: Boolean

    // Extensions-lib 1.6 properties
    var banner: String?
    var contentRating: ContentRating?
    var readingMode: ReadingMode?
    var trackers: Map<Tracker, String>
    var memo: JsonObject

    fun setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    fun copyFrom(other: SManga) {
        if (other.author != null) author = other.author
        if (other.artist != null) artist = other.artist
        if (other.description != null) description = other.description
        if (other.genre != null) genre = other.genre
        if (other.thumbnail_url != null) thumbnail_url = other.thumbnail_url
        if (other.banner != null) banner = other.banner
        if (other.contentRating != null) contentRating = other.contentRating
        if (other.readingMode != null) readingMode = other.readingMode
        if (other.trackers.isNotEmpty()) trackers = other.trackers
        if (other.memo.isNotEmpty()) memo = other.memo
        status = other.status
        if (!initialized) initialized = other.initialized
    }

    fun getGenres(): List<String> {
        if (genre.isNullOrBlank()) return emptyList()
        return genre?.split(", ")?.map { it.trim() }?.filterNot { it.isBlank() }?.distinct().orEmpty()
    }

    fun setGenres(genres: List<String>?) {
        genre = genres?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct()?.joinToString(", ")
            ?.takeIf { it.isNotEmpty() }
    }

    fun copy(): SManga = create().also {
        it.url = url
        it.title = title
        it.artist = artist
        it.author = author
        it.description = description
        it.genre = genre
        it.status = status
        it.thumbnail_url = thumbnail_url
        it.update_strategy = update_strategy
        it.initialized = initialized
        it.banner = banner
        it.contentRating = contentRating
        it.readingMode = readingMode
        it.trackers = trackers
        it.memo = memo
    }

    enum class ContentRating {
        Everyone,
        Teen,
        Mature,
        Adults,
    }

    enum class ReadingMode {
        RightToLeft,
        LeftToRight,
        LongStrip,
    }

    enum class Tracker {
        AniList,
        AnimePlanet,
        Bangumi,
        Comick,
        Hikka,
        Kitsu,
        MangaBaka,
        MangaUpdates,
        MyAnimeList,
        NovelUpdates,
        Shikimori,
    }

    companion object {
        const val UNKNOWN = 0
        const val ONGOING = 1
        const val COMPLETED = 2
        const val LICENSED = 3
        const val PUBLISHING_FINISHED = 4
        const val CANCELLED = 5
        const val ON_HIATUS = 6

        fun create(): SManga = SMangaImpl()

        internal fun getUrlWithoutDomain(orig: String): String = runCatching {
            val uri = URI(orig.replace(" ", "%20"))
            buildString {
                append(uri.rawPath ?: "")
                if (!uri.rawQuery.isNullOrEmpty()) append("?").append(uri.rawQuery)
                if (!uri.rawFragment.isNullOrEmpty()) append("#").append(uri.rawFragment)
            }.ifEmpty { orig }
        }.getOrDefault(orig)
    }
}

class SMangaImpl : SManga {
    override var url: String = ""
    override var title: String = ""
    override var artist: String? = null
    override var author: String? = null
    override var description: String? = null
    override var genre: String? = null
    override var status: Int = SManga.UNKNOWN
    override var thumbnail_url: String? = null
    override var update_strategy: UpdateStrategy = UpdateStrategy.ALWAYS_UPDATE
    override var initialized: Boolean = false
    override var banner: String? = null
    override var contentRating: SManga.ContentRating? = null
    override var readingMode: SManga.ReadingMode? = null
    override var trackers: Map<SManga.Tracker, String> = emptyMap()
    override var memo: JsonObject = JsonObject(emptyMap())
}

enum class UpdateStrategy {
    ALWAYS_UPDATE,
    ONLY_FETCH_ONCE,
}

interface SChapter {
    var url: String
    var name: String
    var date_upload: Long
    var chapter_number: Float
    var scanlator: String?

    // Extensions-lib 1.6 properties
    var thumbnail: Thumbnail?
    var hasMusic: Boolean
    var memo: JsonObject

    fun getScanlators(): List<String> {
        if (scanlator.isNullOrBlank()) return emptyList()
        return scanlator?.split(", ")?.map { it.trim() }?.filterNot { it.isBlank() }?.distinct().orEmpty()
    }

    fun setScanlators(scanlators: List<String>?) {
        scanlator = scanlators?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct()?.joinToString(", ")
            ?.takeIf { it.isNotEmpty() }
    }

    fun setUrlWithoutDomain(url: String) {
        this.url = SManga.getUrlWithoutDomain(url)
    }

    fun copyFrom(other: SChapter) {
        name = other.name
        url = other.url
        date_upload = other.date_upload
        chapter_number = other.chapter_number
        scanlator = other.scanlator
        thumbnail = other.thumbnail
        hasMusic = other.hasMusic
        memo = other.memo
    }

    data class Thumbnail(
        val url: String,
        val aspectRatio: Double = 0.0,
    )

    companion object {
        fun create(): SChapter = SChapterImpl()
    }
}

class SChapterImpl : SChapter {
    override var url: String = ""
    override var name: String = ""
    override var date_upload: Long = 0L
    override var chapter_number: Float = -1f
    override var scanlator: String? = null
    override var thumbnail: SChapter.Thumbnail? = null
    override var hasMusic: Boolean = false
    override var memo: JsonObject = JsonObject(emptyMap())
}

/**
 * Extensions-lib 1.6 combined details + chapters update payload.
 * Supports both eager `(SManga?, List<SChapter>?)` and lazy `(suspend () -> SManga?, suspend () -> List<SChapter>?, suspend () -> List<SManga>?)` forms.
 */
class SMangaUpdate(
    val mangaProvider: (suspend () -> SManga?)? = null,
    val chaptersProvider: (suspend () -> List<SChapter>?)? = null,
    val relatedProvider: (suspend () -> List<SManga>?)? = null,
) {
    constructor(manga: SManga?, chapters: List<SChapter>?) : this(
        mangaProvider = manga?.let { m -> { m } },
        chaptersProvider = chapters?.let { c -> { c } },
        relatedProvider = null,
    )
}

data class MangasPage(
    val mangas: List<SManga>,
    val hasNextPage: Boolean,
)

open class Page @JvmOverloads constructor(
    val index: Int,
    val url: String = "",
    var imageUrl: String? = null,
    var uri: Uri? = null,
) {
    val number: Int get() = index + 1
    var musicKey: String? = null

    @Transient
    @Volatile
    var status: State = State.QUEUE

    @Transient
    @Volatile
    var progress: Int = 0

    enum class State {
        QUEUE,
        LOAD_PAGE,
        DOWNLOAD_IMAGE,
        READY,
        ERROR,
    }
}

sealed class Filter<T>(val name: String, var state: T) {
    class Header(name: String) : Filter<Any>(name, 0)
    class Separator(name: String = "") : Filter<Any>(name, 0)
    abstract class Select<V>(name: String, val values: Array<V>, state: Int = 0) : Filter<Int>(name, state)
    abstract class Text(name: String, state: String = "") : Filter<String>(name, state)
    abstract class CheckBox(name: String, state: Boolean = false) : Filter<Boolean>(name, state)
    abstract class TriState(name: String, state: Int = STATE_IGNORE) : Filter<Int>(name, state) {
        fun isIgnored(): Boolean = state == STATE_IGNORE
        fun isIncluded(): Boolean = state == STATE_INCLUDE
        fun isExcluded(): Boolean = state == STATE_EXCLUDE

        companion object {
            const val STATE_IGNORE = 0
            const val STATE_INCLUDE = 1
            const val STATE_EXCLUDE = 2
        }
    }
    abstract class Group<V>(name: String, state: List<V>) : Filter<List<V>>(name, state)
    abstract class Sort(name: String, val values: Array<String>, state: Selection? = null) : Filter<Sort.Selection?>(name, state) {
        data class Selection(val index: Int, val ascending: Boolean)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Filter<*>) return false
        return name == other.name && state == other.state
    }

    override fun hashCode(): Int = 31 * name.hashCode() + (state?.hashCode() ?: 0)
}

data class FilterList(val list: List<Filter<*>>) : List<Filter<*>> by list {
    constructor(vararg filters: Filter<*>) : this(filters.toList())
}
