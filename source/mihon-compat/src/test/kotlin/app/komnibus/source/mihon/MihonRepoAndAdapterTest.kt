package app.komnibus.source.mihon

import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.interceptor.rateLimit
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import rx.Observable
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.get

class MihonRepoAndAdapterTest {

    @Test
    fun `normalizes index_pb, blob, and bare Mihon repo URLs into json candidates`() {
        assertEquals(
            listOf(
                "https://github.com/example/ext/raw/repo/index.json",
                "https://github.com/example/ext/raw/repo/index.min.json",
            ),
            MihonRepoIndexParser.candidateJsonIndexUrls("https://github.com/example/ext/raw/repo/index.pb"),
        )
        assertEquals(
            listOf(
                "https://github.com/example/ext/raw/repo/index.min.json",
                "https://github.com/example/ext/raw/repo/index.json",
            ),
            MihonRepoIndexParser.candidateJsonIndexUrls("https://github.com/example/ext/blob/repo/index.min.json"),
        )
        assertEquals(
            listOf(
                "https://repo.example.org/extensions/index.json",
                "https://repo.example.org/extensions/index.min.json",
            ),
            MihonRepoIndexParser.candidateJsonIndexUrls("https://repo.example.org/extensions/"),
        )
    }

    @Test
    fun `parses Mihon v2 index_json wrapper object manifest`() {
        val rawV2 = """
            {
              "name": "Example Repo",
              "signingKey": "abc123",
              "extensionList": {
                "extensions": [
                  {
                    "name": "AchyManga",
                    "packageName": "eu.kanade.tachiyomi.extension.all.achymanga",
                    "resources": {
                      "apkUrl": "https://cdn.example.org/apk/achymanga-v1.6.1.apk",
                      "iconUrl": "https://cdn.example.org/icon/achymanga.png"
                    },
                    "versionCode": "106001",
                    "versionName": "1.6.1",
                    "sources": [
                      { "id": "1", "name": "AchyManga", "language": "es", "homeUrl": "https://example.org" },
                      { "id": "2", "name": "AchyManga", "language": "en", "homeUrl": "https://example.org" }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val list = MihonRepoIndexParser.parse(rawV2, "https://github.com/example/ext/raw/repo/index.json")
        assertEquals(1, list.size)
        val ext = list.first()
        assertEquals("eu.kanade.tachiyomi.extension.all.achymanga", ext.id)
        assertEquals("AchyManga", ext.name)
        assertEquals("1.6.1", ext.versionName)
        assertEquals(106001L, ext.versionCode)
        assertEquals(listOf("es", "en"), ext.languages)
        assertEquals("https://cdn.example.org/apk/achymanga-v1.6.1.apk", ext.downloadUrl)
        assertEquals("https://cdn.example.org/icon/achymanga.png", ext.iconUrl)
    }

    @Test
    fun `parses keiyoushi-style index_min_json repository manifest`() {
        val raw = """
            [
              {
                "name": "Tachiyomi: Open Archive Comics",
                "pkg": "eu.kanade.tachiyomi.extension.en.openarchive",
                "apk": "tachiyomi-en.openarchive-v1.4.2.apk",
                "lang": "en",
                "code": 42,
                "version": "1.4.2",
                "nsfw": 0,
                "sources": [
                  { "name": "Open Archive Comics", "lang": "en", "id": "12345", "baseUrl": "https://example.org" }
                ]
              }
            ]
        """.trimIndent()

        val list = MihonRepoIndexParser.parse(raw, "https://repo.example.org/index.min.json")
        assertEquals(1, list.size)
        val ext = list.first()
        assertEquals("Open Archive Comics", ext.name)
        assertEquals("https://repo.example.org/apk/tachiyomi-en.openarchive-v1.4.2.apk", ext.downloadUrl)
        assertEquals("https://repo.example.org/icon/eu.kanade.tachiyomi.extension.en.openarchive.png", ext.iconUrl)
        assertEquals(42L, ext.versionCode)
    }

    @Test
    fun `adapter bridges Mihon CatalogueSource into Komnibus ComicSource`() = runTest {
        val fakeMihon = object : CatalogueSource {
            override val id: Long = 999L
            override val name: String = "Demo Mihon Source"
            override val lang: String = "en"
            override val supportsLatest: Boolean = true

            override fun fetchPopularManga(page: Int) = Observable.just(
                MangasPage(
                    mangas = listOf(
                        SManga.create().apply {
                            url = "/series/saga"
                            title = "Saga"
                            genre = "Comic, Sci-Fi"
                        },
                    ),
                    hasNextPage = true,
                ),
            )

            override fun fetchSearchManga(page: Int, query: String, filters: FilterList) = fetchPopularManga(page)
            override fun fetchLatestUpdates(page: Int) = fetchPopularManga(page)
            override fun fetchMangaDetails(manga: SManga) = Observable.just(
                manga.copy().apply {
                    title = "Saga"
                    author = "Brian K. Vaughan"
                    artist = "Fiona Staples"
                    status = SManga.ONGOING
                },
            )

            override fun fetchChapterList(manga: SManga) = Observable.just(
                listOf(
                    SChapter.create().apply {
                        url = "/series/saga/1"
                        name = "Issue #1"
                        chapter_number = 1f
                    },
                ),
            )

            override fun fetchPageList(chapter: SChapter) = Observable.just(
                listOf(Page(index = 0, imageUrl = "https://cdn.example.org/saga/1/p1.jpg")),
            )
        }

        val adapter = MihonComicSourceAdapter(fakeMihon, OkHttpClient())
        val popular = adapter.getPopular(1)
        assertTrue(popular.hasNextPage)
        assertEquals("Saga", popular.items.first().title)

        val details = adapter.getWorkDetails("/series/saga")
        assertEquals(listOf("Brian K. Vaughan"), details.authors)
        assertEquals(listOf("Fiona Staples"), details.artists)

        val entries = adapter.getEntries("/series/saga")
        assertEquals(1, entries.size)
        assertEquals("Issue #1", entries.first().title)

        val pages = adapter.getPageList("/series/saga/1")
        assertEquals("https://cdn.example.org/saga/1/p1.jpg", pages.first().imageUrl)
    }

    @Test
    fun `clean-room Mihon ABI provides Injekt, RequestsKt, rateLimit, setUrlWithoutDomain, and 4-arg Page`() {
        val helper = NetworkHelper(OkHttpClient())
        Injekt.register(NetworkHelper::class.java, helper)
        val resolved: NetworkHelper = Injekt.get()
        assertNotNull(resolved.client)

        val limitedClient = OkHttpClient.Builder().rateLimit(5).build()
        assertTrue(limitedClient.interceptors.isNotEmpty())

        val req = GET("https://example.org/comics/1")
        assertEquals("GET", req.method)
        assertEquals("https://example.org/comics/1", req.url.toString())

        val manga = SManga.create().apply {
            setUrlWithoutDomain("https://example.org/series/watchmen?ref=1#top")
            genre = "Superhero, Mystery"
        }
        assertEquals("/series/watchmen?ref=1#top", manga.url)
        assertEquals(listOf("Superhero", "Mystery"), manga.getGenres())

        val chapter = SChapter.create().apply {
            setUrlWithoutDomain("https://example.org/series/watchmen/ch-1")
        }
        assertEquals("/series/watchmen/ch-1", chapter.url)

        val page = Page(0, "https://example.org/p/0", "https://cdn.example.org/0.jpg", null)
        assertEquals("https://cdn.example.org/0.jpg", page.imageUrl)

        // Extensions-lib 1.6 ABI verification
        manga.contentRating = SManga.ContentRating.valueOf("Everyone")
        manga.readingMode = SManga.ReadingMode.valueOf("LeftToRight")
        manga.setGenres(listOf("Sci-Fi", "Comic"))
        assertEquals(listOf("Sci-Fi", "Comic"), manga.getGenres())

        val update = eu.kanade.tachiyomi.source.model.SMangaUpdate(manga, listOf(chapter))
        assertNotNull(update.mangaProvider)
        assertNotNull(update.chaptersProvider)

        val compInterceptor = okhttp3.CompressionInterceptor(
            okhttp3.Gzip,
            okhttp3.brotli.Brotli,
            okhttp3.zstd.Zstd,
        )
        assertNotNull(compInterceptor)
    }
}
