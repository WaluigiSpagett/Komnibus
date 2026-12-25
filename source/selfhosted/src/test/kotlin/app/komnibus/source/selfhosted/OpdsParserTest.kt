package app.komnibus.source.selfhosted

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayInputStream

class OpdsParserTest {

    @Test
    fun `parses opds 1_2 catalog with opds-pse page streaming attributes`() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom"
                  xmlns:pse="http://vaemendis.net/opds-pse/ns">
              <title>Kavita Comics</title>
              <link rel="next" href="/opds/catalog?page=2"/>
              <entry>
                <id>urn:book:42</id>
                <title>Saga #1</title>
                <author><name>Brian K. Vaughan</name></author>
                <link rel="http://opds-spec.org/image/thumbnail" href="/covers/42.jpg"/>
                <link rel="http://vaemendis.net/opds-pse/stream"
                      href="/api/stream/42/page/{pageNumber}?width={maxWidth}"
                      pse:count="44"/>
              </entry>
            </feed>
        """.trimIndent()

        val feed = OpdsParser.parse(ByteArrayInputStream(xml.toByteArray()), "https://comics.local/opds/catalog")
        assertEquals("Kavita Comics", feed.title)
        assertEquals("https://comics.local/opds/catalog?page=2", feed.nextPageUrl)
        assertEquals(1, feed.entries.size)

        val entry = feed.entries.first()
        assertEquals("Saga #1", entry.title)
        assertEquals(listOf("Brian K. Vaughan"), entry.authors)
        assertEquals("https://comics.local/covers/42.jpg", entry.thumbnailUrl)
        assertEquals("https://comics.local/api/stream/42/page/{pageNumber}?width={maxWidth}", entry.pageStreamTemplateUrl)
        assertEquals(44, entry.pageStreamCount)
    }
}
