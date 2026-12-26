package app.komnibus.core.database

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class KomnibusDatabaseMigrationTest {

    @Test
    fun schemaV2_preservesAllV1Tables_andAddsAllSixNotesTablesAndIndices() {
        val baseDir = listOf(
            File("schemas/app.komnibus.core.database.KomnibusDatabase"),
            File("core/database/schemas/app.komnibus.core.database.KomnibusDatabase"),
        ).firstOrNull { it.exists() } ?: error("Room schema directory not found")

        val v1File = File(baseDir, "1.json")
        val v2File = File(baseDir, "2.json")
        assertTrue("1.json must exist", v1File.exists())
        assertTrue("2.json must exist", v2File.exists())

        val v1 = Json.parseToJsonElement(v1File.readText()).jsonObject["database"]!!.jsonObject
        val v2 = Json.parseToJsonElement(v2File.readText()).jsonObject["database"]!!.jsonObject

        assertEquals(1, v1["version"]!!.jsonPrimitive.int)
        assertEquals(2, v2["version"]!!.jsonPrimitive.int)

        val v1Tables = v1["entities"]!!.jsonArray.map { it.jsonObject["tableName"]!!.jsonPrimitive.content }.toSet()
        val v2Tables = v2["entities"]!!.jsonArray.map { it.jsonObject["tableName"]!!.jsonPrimitive.content }.toSet()

        // Every v1 table must survive untouched in v2 (zero destructive data loss)
        assertTrue("v2 missing v1 tables: ${v1Tables - v2Tables}", v2Tables.containsAll(v1Tables))

        val expectedNewTables = setOf(
            "notes_parties",
            "page_notes",
            "note_replies",
            "note_reactions",
            "note_page_offsets",
            "note_remote_file_shas",
        )
        assertTrue("v2 missing notes tables: ${expectedNewTables - v2Tables}", v2Tables.containsAll(expectedNewTables))

        // Verify all indices on new notes tables exist in 2.json
        val v2Indices = v2["entities"]!!.jsonArray
            .filter { it.jsonObject["tableName"]!!.jsonPrimitive.content in expectedNewTables }
            .flatMap { entity ->
                entity.jsonObject["indices"]?.jsonArray.orEmpty().map { it.jsonObject["name"]!!.jsonPrimitive.content }
            }.toSet()

        val expectedIndices = setOf(
            "index_page_notes_partyId",
            "index_page_notes_canonicalIssueKey",
            "index_page_notes_fileFingerprint",
            "index_page_notes_comicSlug",
            "index_page_notes_comicSlug_pageIndex",
            "index_note_replies_noteId",
            "index_note_replies_comicSlug",
            "index_note_reactions_noteId",
            "index_note_reactions_comicSlug",
            "index_note_remote_file_shas_partyId",
        )
        assertEquals(expectedIndices, v2Indices)
    }
}
