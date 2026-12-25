package app.komnibus.source.selfhosted

import app.komnibus.core.model.ComicFormat
import app.komnibus.core.model.PublicationStatus
import app.komnibus.core.network.HostAuthRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class KomgaComicSourceTest {

    private val baseUrl = "http://komga.local:25600"

    private fun buildMockClient(
        recorded: CopyOnWriteArrayList<Request>,
        hostAuthRegistry: HostAuthRegistry? = null,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
        if (hostAuthRegistry != null) {
            builder.addInterceptor { chain ->
                val req = chain.request()
                val originAuth = hostAuthRegistry.headersFor(req.url)
                val missing = originAuth.filterKeys { req.header(it) == null }
                val next = if (missing.isEmpty()) req else req.newBuilder().apply {
                    missing.forEach { (k, v) -> header(k, v) }
                }.build()
                chain.proceed(next)
            }
        }
        builder.addInterceptor(
            Interceptor { chain ->
                val req = chain.request()
                recorded += req
                val path = req.url.encodedPath
                val query = req.url.encodedQuery.orEmpty()

                val (contentType, bodyBytes) = when {
                    path == "/api/v1/series/s1/books" && query.contains("page=0") -> "application/json" to """
                        {
                          "content": [
                            {
                              "id": "b1",
                              "name": "Issue 01",
                              "number": 1,
                              "deleted": false,
                              "metadata": {
                                "title": "House of X #1",
                                "number": "1",
                                "numberSort": 1.0,
                                "releaseDate": "2019-07-24"
                              }
                            },
                            {
                              "id": "b-deleted",
                              "name": "Deleted Issue",
                              "number": 2,
                              "deleted": true,
                              "metadata": { "title": "Should Skip", "number": "2", "numberSort": 2.0 }
                            }
                          ],
                          "last": false
                        }
                    """.trimIndent().toByteArray()

                    path == "/api/v1/series/s1/books" && query.contains("page=1") -> "application/json" to """
                        {
                          "content": [
                            {
                              "id": "b2",
                              "name": "Issue 02",
                              "number": 2,
                              "deleted": false,
                              "metadata": {
                                "title": "House of X #2",
                                "number": "2",
                                "numberSort": 2.0,
                                "releaseDate": "2019-08-07"
                              }
                            }
                          ],
                          "last": true
                        }
                    """.trimIndent().toByteArray()

                    path == "/api/v1/series/s1" -> "application/json" to """
                        {
                          "id": "s1",
                          "name": "House of X",
                          "deleted": false,
                          "metadata": {
                            "title": "House of X",
                            "summary": null,
                            "publisher": "Marvel Comics",
                            "status": "ENDED",
                            "readingDirection": "LEFT_TO_RIGHT",
                            "genres": ["Sci-Fi", "Superhero"],
                            "tags": ["Krakoa"]
                          },
                          "booksMetadata": {
                            "authors": [
                              { "name": "Jonathan Hickman", "role": "writer" },
                              { "name": "Pepe Larraz", "role": "penciller" },
                              { "name": "Marte Gracia", "role": "colorist" }
                            ],
                            "tags": ["X-Men"],
                            "releaseDate": "2019-07-24",
                            "summary": "Mutantkind rises on Krakoa."
                          }
                        }
                    """.trimIndent().toByteArray()

                    path == "/api/v1/series/s1/thumbnail" -> "image/png" to byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)

                    path == "/api/v1/series" -> "application/json" to """
                        {
                          "content": [
                            {
                              "id": "s1",
                              "name": "House of X",
                              "deleted": false,
                              "metadata": {
                                "title": "House of X",
                                "publisher": null,
                                "readingDirection": null
                              }
                            },
                            {
                              "id": "s2",
                              "name": "One Piece",
                              "deleted": false,
                              "metadata": {
                                "title": "One Piece",
                                "readingDirection": "RIGHT_TO_LEFT"
                              }
                            },
                            {
                              "id": "s3",
                              "name": "Removed Series",
                              "deleted": true,
                              "metadata": { "title": "Removed Series" }
                            }
                          ],
                          "last": false
                        }
                    """.trimIndent().toByteArray()

                    path == "/api/v1/books/b1/pages" -> "application/json" to """
                        [
                          { "number": 1, "mediaType": "image/jpeg" },
                          { "number": 2, "mediaType": "image/jxl" },
                          { "number": 3, "mediaType": "image/tiff" }
                        ]
                    """.trimIndent().toByteArray()

                    path.startsWith("/api/v1/books/b1/pages/") -> "image/png" to byteArrayOf(1, 2, 3, 4)

                    else -> "text/plain" to "ok".toByteArray()
                }

                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .header("Content-Type", contentType)
                    .body(bodyBytes.toResponseBody(contentType.toMediaType()))
                    .build()
            },
        )
        return builder.build()
    }

    @Test
    fun `handles api v1 suffix, null JSON fields, X-API-Key auth, and reading directions`() = runBlocking {
        val recorded = CopyOnWriteArrayList<Request>()
        val source = KomgaComicSource(
            config = SelfHostedServerConfig(
                id = "srv1",
                name = "Home Komga",
                kind = SelfHostedKind.KOMGA,
                baseUrl = "$baseUrl/api/v1/",
                username = null,
                passwordOrApiKey = "secret-api-key-123",
            ),
            okHttpClient = buildMockClient(recorded),
        )

        val popular = source.getPopular(page = 1)
        assertTrue(popular.hasNextPage)
        assertEquals(2, popular.items.size)
        assertEquals("House of X", popular.items[0].title)
        assertEquals(ComicFormat.WESTERN_COMIC, popular.items[0].formatHint)
        assertEquals("$baseUrl/api/v1/series/s1/thumbnail", popular.items[0].coverUrl)
        assertEquals(ComicFormat.MANGA, popular.items[1].formatHint)

        val req = recorded.first()
        assertEquals("0", req.url.queryParameter("page"))
        assertEquals("false", req.url.queryParameter("deleted"))
        assertEquals("secret-api-key-123", req.header("X-API-Key"))
    }

    @Test
    fun `extracts booksMetadata authors, artists, startYear, and summary fallback`() = runBlocking {
        val recorded = CopyOnWriteArrayList<Request>()
        val source = KomgaComicSource(
            config = SelfHostedServerConfig(
                id = "srv2",
                name = "Home Komga",
                kind = SelfHostedKind.KOMGA,
                baseUrl = baseUrl,
                username = "will",
                passwordOrApiKey = "pass123",
            ),
            okHttpClient = buildMockClient(recorded),
        )

        val details = source.getWorkDetails("s1")
        assertEquals("House of X", details.title)
        assertEquals("Marvel Comics", details.publisher)
        assertEquals(2019, details.startYear)
        assertEquals("Mutantkind rises on Krakoa.", details.summary)
        assertEquals(listOf("Jonathan Hickman"), details.authors)
        assertEquals(listOf("Pepe Larraz", "Marte Gracia"), details.artists)
        assertEquals(PublicationStatus.COMPLETED, details.status)
        assertTrue(details.genres.containsAll(listOf("Sci-Fi", "Superhero", "Krakoa", "X-Men")))

        assertEquals(Credentials.basic("will", "pass123"), recorded.first().header("Authorization"))
    }

    @Test
    fun `paginates all books across multiple pages and skips deleted books`() = runBlocking {
        val recorded = CopyOnWriteArrayList<Request>()
        val source = KomgaComicSource(
            config = SelfHostedServerConfig(
                id = "srv3",
                name = "Home Komga",
                kind = SelfHostedKind.KOMGA,
                baseUrl = baseUrl,
                passwordOrApiKey = "k",
            ),
            okHttpClient = buildMockClient(recorded),
        )

        val entries = source.getEntries("s1")
        assertEquals(2, entries.size)
        assertEquals("House of X #1", entries[0].title)
        assertEquals(1.0f, entries[0].number)
        assertTrue((entries[0].publishedAtEpochMs ?: 0L) > 0L)
        assertEquals("House of X #2", entries[1].title)
        assertEquals(2.0f, entries[1].number)
        assertEquals(2, recorded.size)
    }

    @Test
    fun `adds convert=png for non-native Android formats and streams pages with auth`() = runBlocking {
        val recorded = CopyOnWriteArrayList<Request>()
        val source = KomgaComicSource(
            config = SelfHostedServerConfig(
                id = "srv4",
                name = "Home Komga",
                kind = SelfHostedKind.KOMGA,
                baseUrl = baseUrl,
                passwordOrApiKey = "api-token",
            ),
            okHttpClient = buildMockClient(recorded),
        )

        val pages = source.getPageList("b1")
        assertEquals(3, pages.size)
        assertFalse(pages[0].imageUrl!!.contains("convert=png"))
        assertTrue(pages[1].imageUrl!!.endsWith("/pages/2?convert=png"))
        assertTrue(pages[2].imageUrl!!.endsWith("/pages/3?convert=png"))

        val stream = source.fetchPageStream(pages[1])
        val bytes = stream.use { it.stream.readBytes() }
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), bytes)
        assertEquals("api-token", recorded.last().header("X-API-Key"))
    }

    @Test
    fun `HostAuthRegistry authenticates Komga thumbnails on exact origin only`() {
        val registry = HostAuthRegistry()
        registry.replaceAll(listOf(baseUrl to mapOf("X-API-Key" to "komga-secret")))

        val recorded = CopyOnWriteArrayList<Request>()
        val client = buildMockClient(recorded, registry)

        // Matching origin thumbnail request (simulates Coil 3 fetching coverUrl)
        client.newCall(Request.Builder().url("$baseUrl/api/v1/series/s1/thumbnail").build()).execute().use {}
        assertEquals("komga-secret", recorded.last().header("X-API-Key"))

        // Different host must NOT receive credentials
        client.newCall(Request.Builder().url("https://example.com/api/v1/series/s1/thumbnail").build()).execute().use {}
        assertNull(recorded.last().header("X-API-Key"))

        // Different port must NOT receive credentials
        client.newCall(Request.Builder().url("http://komga.local:9999/api/v1/series/s1/thumbnail").build()).execute().use {}
        assertNull(recorded.last().header("X-API-Key"))

        // Direct unit check
        assertEquals(mapOf("X-API-Key" to "komga-secret"), registry.headersFor("$baseUrl/api/v1/series/s1/thumbnail".toHttpUrl()))
    }

    @Test
    fun `syncReadProgress sends PATCH with 1-based page and completed flag`() = runBlocking {
        val recorded = CopyOnWriteArrayList<Request>()
        val source = KomgaComicSource(
            config = SelfHostedServerConfig(
                id = "srv5",
                name = "Home Komga",
                kind = SelfHostedKind.KOMGA,
                baseUrl = baseUrl,
                passwordOrApiKey = "sync-key",
            ),
            okHttpClient = buildMockClient(recorded),
        )

        val res = source.syncReadProgress(entryKey = "b1", pageIndex = 4, totalPages = 22, isCompleted = false)
        assertTrue(res.isSuccess)
        val req = recorded.last()
        assertEquals("PATCH", req.method)
        assertEquals("$baseUrl/api/v1/books/b1/read-progress", req.url.toString())
        assertEquals("sync-key", req.header("X-API-Key"))
        val sink = okio.Buffer()
        req.body!!.writeTo(sink)
        val bodyStr = sink.readUtf8()
        assertTrue("Expected 1-based page 5 in $bodyStr", bodyStr.contains("\"page\":5"))
        assertTrue("Expected completed=false in $bodyStr", bodyStr.contains("\"completed\":false"))
    }

    @Test
    fun `OpdsComicSource supports Kavita X-API-Key auth when username is omitted`() {
        val recorded = CopyOnWriteArrayList<Request>()
        val opds = OpdsComicSource(
            config = SelfHostedServerConfig(
                id = "kav1",
                name = "Kavita",
                kind = SelfHostedKind.OPDS,
                baseUrl = "http://kavita.local:5000/api/opds",
                username = null,
                passwordOrApiKey = "kavita-api-key-999",
            ),
            okHttpClient = buildMockClient(recorded),
        )
        assertEquals(mapOf("X-API-Key" to "kavita-api-key-999"), opds.authHeaders())
    }
}
