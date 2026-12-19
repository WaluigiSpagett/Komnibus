package app.komibus.source.quickjs

import app.komibus.core.model.ComicFormat
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickJsPluginRuntimeTest {

    private val samplePluginScript = """
        globalThis.komibusPlugin = {
          manifest: {
            id: "public-domain-demo",
            name: "Public Domain Comics",
            language: "en",
            formats: ["WESTERN_COMIC"],
            supportsLatest: true
          },
          getPopular(page) {
            const resp = JSON.parse(hostHttpGet("https://comics.example.org/catalog?p=" + page, "{}"));
            const cards = JSON.parse(hostHtmlSelect(resp.body, ".comic-card a"));
            return {
              items: cards.map(c => ({
                sourceKey: c.attrs.href,
                title: c.text,
                coverUrl: c.attrs["data-cover"] || null,
                format: "WESTERN_COMIC"
              })),
              hasNextPage: page < 2
            };
          },
          getLatest(page) { return this.getPopular(page); },
          search(query, page) {
            const all = this.getPopular(page);
            return {
              items: all.items.filter(i => i.title.toLowerCase().includes(query.toLowerCase())),
              hasNextPage: false
            };
          },
          getWorkDetails(workKey) {
            return {
              sourceKey: workKey,
              title: "Captain Flash",
              publisher: "Golden Age Open",
              startYear: 1954,
              authors: ["Mike Sekowsky"],
              genres: ["Sci-Fi", "Golden Age"],
              format: "WESTERN_COMIC"
            };
          },
          getEntries(workKey) {
            return [
              { sourceKey: workKey + "/issue-1", title: "Issue #1", number: 1, type: "ISSUE" }
            ];
          },
          getPageList(entryKey) {
            return [
              { index: 0, imageUrl: "https://cdn.example.org" + entryKey + "/p01.jpg" },
              { index: 1, imageUrl: "https://cdn.example.org" + entryKey + "/p02.jpg" }
            ];
          }
        };
    """.trimIndent()

    @Test
    fun `executes sandboxed QuickJS plugin with native Jsoup DOM and HTTP host bridges`() = runTest {
        val manifest = QuickJsComicSource.inspectManifest(samplePluginScript)
        assertEquals("public-domain-demo", manifest.id)
        assertEquals("Public Domain Comics", manifest.name)

        val fakeHtml = """
            <div class="comic-card">
              <a href="/captain-flash" data-cover="https://cdn.example.org/cf.jpg">Captain Flash</a>
            </div>
            <div class="comic-card">
              <a href="/planet-comics" data-cover="https://cdn.example.org/pc.jpg">Planet Comics</a>
            </div>
        """.trimIndent()

        val source = QuickJsComicSource(
            manifest = manifest,
            scriptSource = samplePluginScript,
            okHttpClient = OkHttpClient(),
            httpFetcher = { url, _ -> JsHttpResponseDto(status = 200, body = fakeHtml, finalUrl = url) },
        )

        val popular = source.getPopular(1)
        assertTrue(popular.hasNextPage)
        assertEquals(2, popular.items.size)
        assertEquals("Captain Flash", popular.items[0].title)
        assertEquals(ComicFormat.WESTERN_COMIC, popular.items[0].formatHint)

        val search = source.search("planet", page = 1)
        assertEquals(1, search.items.size)
        assertEquals("/planet-comics", search.items.first().sourceKey)

        val details = source.getWorkDetails("/captain-flash")
        assertEquals(1954, details.startYear)
        assertEquals("Golden Age Open", details.publisher)

        val entries = source.getEntries("/captain-flash")
        assertEquals(1, entries.size)
        assertEquals("/captain-flash/issue-1", entries.first().sourceKey)

        val pages = source.getPageList("/captain-flash/issue-1")
        assertEquals(2, pages.size)
        assertEquals("https://cdn.example.org/captain-flash/issue-1/p02.jpg", pages[1].imageUrl)
    }
}
