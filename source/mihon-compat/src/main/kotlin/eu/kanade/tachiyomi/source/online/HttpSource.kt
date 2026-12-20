package eu.kanade.tachiyomi.source.online

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.asObservableSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import eu.kanade.tachiyomi.util.asJsoup
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import rx.Observable
import uy.kohesive.injekt.injectLazy
import java.security.MessageDigest

abstract class HttpSource : CatalogueSource {

    protected val network: NetworkHelper by injectLazy()

    abstract val baseUrl: String
    open val versionId: Int = 1
    open val supportsRelatedMangas: Boolean = false

    override val id: Long by lazy {
        val key = "${name.lowercase()}/$lang/$versionId"
        val bytes = MessageDigest.getInstance("MD5").digest(key.toByteArray())
        (0..7).map { bytes[it].toLong() and 0xff shl 8 * (7 - it) }.reduce(Long::or) and Long.MAX_VALUE
    }

    val headers: Headers by lazy { headersBuilder().build() }
    open val client: OkHttpClient get() = network.client

    protected open fun headersBuilder(): Headers.Builder = Headers.Builder()
        .add("User-Agent", network.defaultUserAgentProvider())

    override fun toString(): String = "$name (${lang.uppercase()})"

    override fun fetchPopularManga(page: Int): Observable<MangasPage> =
        client.newCall(popularMangaRequest(page)).asObservableSuccess().map { it.use { resp -> popularMangaParse(resp) } }

    protected open fun popularMangaRequest(page: Int): Request = throw UnsupportedOperationException("popularMangaRequest not implemented")
    protected open fun popularMangaParse(response: Response): MangasPage = throw UnsupportedOperationException("popularMangaParse not implemented")

    override fun fetchSearchManga(page: Int, query: String, filters: FilterList): Observable<MangasPage> =
        client.newCall(searchMangaRequest(page, query, filters)).asObservableSuccess().map { it.use { resp -> searchMangaParse(resp) } }

    protected open fun searchMangaRequest(page: Int, query: String, filters: FilterList): Request = throw UnsupportedOperationException("searchMangaRequest not implemented")
    protected open fun searchMangaParse(response: Response): MangasPage = throw UnsupportedOperationException("searchMangaParse not implemented")

    override fun fetchLatestUpdates(page: Int): Observable<MangasPage> =
        client.newCall(latestUpdatesRequest(page)).asObservableSuccess().map { it.use { resp -> latestUpdatesParse(resp) } }

    protected open fun latestUpdatesRequest(page: Int): Request = throw UnsupportedOperationException("latestUpdatesRequest not implemented")
    protected open fun latestUpdatesParse(response: Response): MangasPage = throw UnsupportedOperationException("latestUpdatesParse not implemented")

    override fun fetchMangaDetails(manga: SManga): Observable<SManga> =
        client.newCall(mangaDetailsRequest(manga)).asObservableSuccess().map { response ->
            response.use { resp -> mangaDetailsParse(resp).also { it.initialized = true } }
        }

    open fun getMangaUrl(manga: SManga): String = mangaDetailsRequest(manga).url.toString()
    protected open fun mangaDetailsRequest(manga: SManga): Request = GET(baseUrl + manga.url, headers)
    protected open fun mangaDetailsParse(response: Response): SManga = throw UnsupportedOperationException("mangaDetailsParse not implemented")

    override fun fetchChapterList(manga: SManga): Observable<List<SChapter>> =
        client.newCall(chapterListRequest(manga)).asObservableSuccess().map { it.use { resp -> chapterListParse(resp) } }

    open fun getChapterUrl(chapter: SChapter): String = pageListRequest(chapter).url.toString()
    protected open fun chapterListRequest(manga: SManga): Request = GET(baseUrl + manga.url, headers)
    protected open fun chapterListParse(response: Response): List<SChapter> = throw UnsupportedOperationException("chapterListParse not implemented")

    open fun prepareNewChapter(chapter: SChapter, manga: SManga) {}

    /**
     * Extensions-lib 1.6 unified details + chapters fetch entry point.
     * Classic 1.4/1.5 extensions inherit this default implementation which delegates to `getMangaDetails` / `getChapterList`.
     */
    open suspend fun getMangaUpdate(
        manga: SManga,
        chapters: List<SChapter> = emptyList(),
        fetchDetails: Boolean = true,
        fetchChapters: Boolean = true,
    ): SMangaUpdate = SMangaUpdate(
        manga = if (fetchDetails) getMangaDetails(manga) else null,
        chapters = if (fetchChapters) getChapterList(manga) else null,
    )

    open suspend fun fetchRelatedMangaList(manga: SManga): List<SManga> = emptyList()

    override fun fetchPageList(chapter: SChapter): Observable<List<Page>> =
        client.newCall(pageListRequest(chapter)).asObservableSuccess().map { it.use { resp -> pageListParse(resp) } }

    protected open fun pageListRequest(chapter: SChapter): Request = GET(baseUrl + chapter.url, headers)
    protected open fun pageListParse(response: Response): List<Page> = throw UnsupportedOperationException("pageListParse not implemented")

    open fun fetchImageUrl(page: Page): Observable<String> =
        client.newCall(imageUrlRequest(page)).asObservableSuccess().map { it.use { resp -> imageUrlParse(resp) } }

    open suspend fun getImageUrl(page: Page): String = fetchImageUrl(page).toBlocking().first()

    protected open fun imageUrlRequest(page: Page): Request = GET(page.url, headers)
    protected open fun imageUrlParse(response: Response): String = throw UnsupportedOperationException("imageUrlParse not implemented")

    open fun fetchImage(page: Page): Observable<Response> =
        client.newCall(imageRequest(page)).asObservableSuccess()

    open suspend fun getImage(page: Page): Response = fetchImage(page).toBlocking().first()

    open fun imageRequest(page: Page): Request = GET(page.imageUrl!!, headers)

    open suspend fun musicRequest(page: Page): Request = GET(page.musicKey.orEmpty(), headers)
}

abstract class ParsedHttpSource : HttpSource() {

    override fun popularMangaParse(response: Response): MangasPage {
        val document = response.asJsoup()
        val mangas = document.select(popularMangaSelector()).map { popularMangaFromElement(it) }
        val hasNextPage = popularMangaNextPageSelector()?.let { document.select(it).first() != null } ?: false
        return MangasPage(mangas, hasNextPage)
    }

    protected abstract fun popularMangaSelector(): String
    protected abstract fun popularMangaFromElement(element: Element): SManga
    protected abstract fun popularMangaNextPageSelector(): String?

    override fun searchMangaParse(response: Response): MangasPage {
        val document = response.asJsoup()
        val mangas = document.select(searchMangaSelector()).map { searchMangaFromElement(it) }
        val hasNextPage = searchMangaNextPageSelector()?.let { document.select(it).first() != null } ?: false
        return MangasPage(mangas, hasNextPage)
    }

    protected abstract fun searchMangaSelector(): String
    protected abstract fun searchMangaFromElement(element: Element): SManga
    protected abstract fun searchMangaNextPageSelector(): String?

    override fun latestUpdatesParse(response: Response): MangasPage {
        val document = response.asJsoup()
        val mangas = document.select(latestUpdatesSelector()).map { latestUpdatesFromElement(it) }
        val hasNextPage = latestUpdatesNextPageSelector()?.let { document.select(it).first() != null } ?: false
        return MangasPage(mangas, hasNextPage)
    }

    protected abstract fun latestUpdatesSelector(): String
    protected abstract fun latestUpdatesFromElement(element: Element): SManga
    protected abstract fun latestUpdatesNextPageSelector(): String?

    override fun mangaDetailsParse(response: Response): SManga = mangaDetailsParse(response.asJsoup())
    protected abstract fun mangaDetailsParse(document: Document): SManga

    override fun chapterListParse(response: Response): List<SChapter> {
        val document = response.asJsoup()
        return document.select(chapterListSelector()).map { chapterFromElement(it) }
    }

    protected abstract fun chapterListSelector(): String
    protected abstract fun chapterFromElement(element: Element): SChapter

    override fun pageListParse(response: Response): List<Page> = pageListParse(response.asJsoup())
    protected abstract fun pageListParse(document: Document): List<Page>

    override fun imageUrlParse(response: Response): String = imageUrlParse(response.asJsoup())
    protected abstract fun imageUrlParse(document: Document): String
}
