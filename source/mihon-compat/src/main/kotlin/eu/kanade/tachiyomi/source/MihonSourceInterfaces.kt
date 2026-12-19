package eu.kanade.tachiyomi.source

import androidx.preference.PreferenceScreen
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import rx.Observable

interface Source {
    val id: Long
    val name: String
    val lang: String get() = ""

    fun fetchMangaDetails(manga: SManga): Observable<SManga> =
        Observable.error(UnsupportedOperationException("Use getMangaDetails"))

    fun fetchChapterList(manga: SManga): Observable<List<SChapter>> =
        Observable.error(UnsupportedOperationException("Use getChapterList"))

    fun fetchPageList(chapter: SChapter): Observable<List<Page>> =
        Observable.error(UnsupportedOperationException("Use getPageList"))

    suspend fun getMangaDetails(manga: SManga): SManga = fetchMangaDetails(manga).toBlocking().first()
    suspend fun getChapterList(manga: SManga): List<SChapter> = fetchChapterList(manga).toBlocking().first()
    suspend fun getPageList(chapter: SChapter): List<Page> = fetchPageList(chapter).toBlocking().first()
}

interface CatalogueSource : Source {
    override val lang: String
    val supportsLatest: Boolean

    fun fetchPopularManga(page: Int): Observable<MangasPage> =
        Observable.error(UnsupportedOperationException("Use getPopularManga"))

    fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> =
        Observable.error(UnsupportedOperationException("Use getSearchManga"))

    fun fetchLatestUpdates(page: Int): Observable<MangasPage> =
        Observable.error(UnsupportedOperationException("Use getLatestUpdates"))

    suspend fun getPopularManga(page: Int): MangasPage = fetchPopularManga(page).toBlocking().first()
    suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
        fetchSearchManga(page, query, filters).toBlocking().first()
    suspend fun getLatestUpdates(page: Int): MangasPage = fetchLatestUpdates(page).toBlocking().first()

    fun getFilterList(): FilterList = FilterList()
}

interface ConfigurableSource : Source {
    fun setupPreferenceScreen(screen: PreferenceScreen)
}

interface UnmeteredSource

interface SourceFactory {
    fun createSources(): List<Source>
}
